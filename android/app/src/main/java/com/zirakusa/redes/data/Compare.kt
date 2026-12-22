package com.zirakusa.redes.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** One access point in «Comparar»: its signal, how far it seems, how busy its channel is and whether the phone is on it. */
data class ApRow(val ap: AccessPoint, val connected: Boolean, val metres: Double, val load: Int) {
    val level get() = SignalLevel.of(ap.dbm)
}

/**
 * «Señal › Comparar puntos de acceso»: up to [MAX] access points chosen by the person (by default every access point of
 * the phone's own network, in every band), side by side, the strongest marked. Pure.
 */
object ApCompare {
    const val MAX = 4

    /** Every access point named [ssid] (hidden ones never), strongest first. */
    fun same(aps: List<AccessPoint>, ssid: String?): List<AccessPoint> =
        if (ssid.isNullOrEmpty()) emptyList() else aps.filter { it.ssid == ssid }.sortedByDescending { it.dbm }

    /** The first choice: the phone's own network's access points, at most [MAX]. */
    fun start(aps: List<AccessPoint>, own: WifiNow?): List<String> = same(aps, own?.ssid).take(MAX).map { it.bssid.lowercase() }

    /** Adds [bssid] to the choice, or takes it out; never more than [MAX] (the oldest choice goes). */
    fun toggle(chosen: List<String>, bssid: String): List<String> {
        val b = bssid.lowercase()
        return if (b in chosen) chosen - b else (chosen + b).takeLast(MAX)
    }

    /** The rows of [chosen] still seen (the connected one with its live signal), strongest first. */
    fun rows(aps: List<AccessPoint>, chosen: List<String>, own: WifiNow?): List<ApRow> = chosen.mapNotNull { b ->
        val seen = aps.firstOrNull { it.bssid.equals(b, true) }
        val connected = own?.bssid?.equals(b, true) == true
        val ap = when {
            connected && seen != null -> seen.copy(dbm = own.dbm)
            connected -> own.asAccessPoint()
            else -> seen
        } ?: return@mapNotNull null
        val band = ap.band
        ApRow(ap, connected, Distance.metres(ap.dbm, ap.mhz), if (band == null) 0 else Channels.load(aps, band, ap.channel, ap.bssid))
    }.sortedByDescending { it.ap.dbm }

    /** The best of [rows]: the strongest, unless the connected one is within 3 dB (not worth moving). */
    fun best(rows: List<ApRow>): ApRow? {
        val top = rows.maxByOrNull { it.ap.dbm } ?: return null
        val mine = rows.firstOrNull { it.connected }
        return if (mine != null && top.ap.dbm - mine.ap.dbm <= 3) mine else top
    }
}

/** The chosen access points' signal over time (only in memory, while Redes is open), for the curves of «Comparar». */
class ApTrack(private val capacity: Int = 150) {
    private val series = HashMap<String, Ring<Sample>>()
    @Synchronized fun observe(at: Long, rows: List<ApRow>) {
        series.keys.retainAll(rows.map { it.ap.bssid.lowercase() }.toSet())
        rows.forEach { r -> series.getOrPut(r.ap.bssid.lowercase()) { Ring(capacity) }.add(Sample(at, r.ap.dbm)) }
    }
    @Synchronized fun of(bssid: String): List<Sample> = series[bssid.lowercase()]?.list().orEmpty()
}

/**
 * «Latencia › DNS»: a plain DNS question (type A, the name the app already uses) sent by UDP straight to the phone's
 * DNS server, only when that server is on the local network and Android's private DNS is off. Pure packet maths.
 */
object DnsPacket {
    const val PORT = 53
    const val NAME = "speed.cloudflare.com"

    fun query(id: Int, name: String = NAME): ByteArray = ByteArrayOutputStream().apply {
        write(id shr 8 and 0xFF); write(id and 0xFF)
        write(byteArrayOf(0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0)) // recursion desired, one question
        name.split('.').forEach { l -> write(l.length); write(l.toByteArray(Charsets.US_ASCII)) }
        write(0); write(byteArrayOf(0, 1, 0, 1))
    }.toByteArray()

    /** Whether [b] is the server's answer to the question [id] (any answer code counts: it answered). */
    fun answers(b: ByteArray, size: Int, id: Int): Boolean =
        size >= 12 && ((b[0].toInt() and 0xFF) shl 8 or (b[1].toInt() and 0xFF)) == id && (b[2].toInt() and 0x80) != 0

    /** The DNS server to measure, or null: only a local IPv4 one, and not with private DNS (encrypted) on. */
    fun server(s: Status): String? = if (s.privateDns.isNotBlank() || s.link == Link.NONE) null
        else s.dns.firstOrNull { Lan.parts(it) != null && Lan.isLocal(it) }
}

/** What changed in the Wi‑Fi connection. [key] is for MCP. */
enum class NoticeKind(val key: String) { CONNECTED("connected"), DISCONNECTED("disconnected"), ROAMED("access_point_changed") }

/** One connection notice: when, what, the network and, for a change of access point, the channels before and after. */
data class Notice(val at: Long, val kind: NoticeKind, val ssid: String, val fromChannel: Int = 0, val toChannel: Int = 0, val dbm: Int = 0) {
    fun json(): JSONObject = JSONObject().put("at", at).put("k", kind.name).put("ssid", ssid).put("fc", fromChannel).put("tc", toChannel).put("dbm", dbm)
    companion object {
        fun from(o: JSONObject) = Notice(o.getLong("at"), NoticeKind.valueOf(o.getString("k")), o.optString("ssid"), o.optInt("fc"), o.optInt("tc"), o.optInt("dbm"))
    }
}

/**
 * «Avisos de conexión» (off by default): compares each reading of the Wi‑Fi with the previous one. The first reading
 * only sets the start; a change of network is «connected», losing Wi‑Fi «disconnected», and another access point of
 * the same network «access point changed» (only when Android shows access points, with the location permission).
 */
class ConnWatch {
    private var started = false
    private var last: WifiNow? = null

    @Synchronized fun step(w: WifiNow?, at: Long): Notice? {
        val before = last
        last = w
        if (!started) { started = true; return null }
        return when {
            before == null && w == null -> null
            before != null && w == null -> Notice(at, NoticeKind.DISCONNECTED, before.ssid.orEmpty())
            before == null && w != null -> Notice(at, NoticeKind.CONNECTED, w.ssid.orEmpty(), toChannel = w.channel, dbm = w.dbm)
            before!!.ssid != w!!.ssid -> Notice(at, NoticeKind.CONNECTED, w.ssid.orEmpty(), toChannel = w.channel, dbm = w.dbm)
            before.bssid != null && w.bssid != null && !before.bssid.equals(w.bssid, true) ->
                Notice(at, NoticeKind.ROAMED, w.ssid.orEmpty(), before.channel, w.channel, w.dbm)
            else -> null
        }
    }
}

/** The last notices shown, newest first, at most [MAX], in the app's preferences (out of backups). */
class NoticeLog(private val kv: KeyValues) {
    fun list(): List<Notice> = runCatching {
        val a = JSONArray(kv.get(KEY) ?: "[]"); (0 until a.length()).map { Notice.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    fun add(n: Notice) = kv.put(KEY, JSONArray((listOf(n) + list()).take(MAX).map { it.json() }).toString())
    fun clear() = kv.put(KEY, null)
    companion object { const val MAX = 20; private const val KEY = "notices" }
}

/** «Salud del canal › un canal»: the networks on it and those whose width spills over it. Pure. */
data class ChannelDetail(val band: Band, val channel: Int, val on: List<AccessPoint>, val interfering: List<AccessPoint>) {
    companion object {
        /** A network's span in MHz: its (bonded) centre ± half its width; on 2.4 GHz each one spreads 22 MHz. */
        private fun span(ap: AccessPoint): Pair<Double, Double> {
            val half = if (ap.band == Band.B24) 11.0 else maxOf(ap.widthMhz, 20) / 2.0
            val c = Spectrum.center(ap).toDouble()
            return c - half to c + half
        }

        fun of(aps: List<AccessPoint>, band: Band, channel: Int): ChannelDetail {
            val mhz = Spectrum.mhz(band, channel).toDouble()
            val half = if (band == Band.B24) 11.0 else 10.0
            val inBand = aps.filter { it.band == band }
            val on = inBand.filter { it.channel == channel }.sortedByDescending { it.dbm }
            val near = inBand.filter { it.channel != channel && span(it).let { (lo, hi) -> hi > mhz - half && lo < mhz + half } }.sortedByDescending { it.dbm }
            return ChannelDetail(band, channel, on, near)
        }
    }
}

/** «Compartir»: a speed test as plain text, for the share sheet (no address, no place of the server beyond its code). */
object ShareText {
    fun of(r: Result, network: String, zone: java.time.ZoneId, es: Boolean): String {
        val at = java.time.Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime().withNano(0).toString().replace('T', ' ')
        fun n(v: Double) = SpeedMath.round(v).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.let { if (es) it.replace('.', ',') else it }
        val where = network.ifBlank { r.network }.let { if (it.isBlank()) "" else " · $it" }
        return if (es) "Redes · $at$where\n↓ ${n(r.down)} Mbps  ↑ ${n(r.up)} Mbps\nLatencia ${n(r.ping)} ms · fluctuación ${n(r.jitter)} ms"
        else "Redes · $at$where\n↓ ${n(r.down)} Mbps  ↑ ${n(r.up)} Mbps\nPing ${n(r.ping)} ms · jitter ${n(r.jitter)} ms"
    }
}
