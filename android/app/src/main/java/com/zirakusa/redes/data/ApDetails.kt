package com.zirakusa.redes.data

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** One information element of a beacon, as Android gives it: its id ([ext] for id 255) and its bytes (without id and length). */
class Ie(val id: Int, val ext: Int = 0, val bytes: ByteArray)

/**
 * What an access point says about itself in its beacon: the Wi‑Fi generation ([standard] 4, 5, 6 or 7; 0 older or
 * unknown), how many spatial streams it receives ([streams], the «3x3» of MIMO), how many devices are on it
 * ([clients]) and how busy its channel is ([utilization] %), from the BSS Load element, and its transmit power ([txDbm],
 * from the TPC report). Null when the access point does not say.
 */
data class ApInfo(val standard: Int = 0, val streams: Int? = null, val clients: Int? = null, val utilization: Int? = null, val txDbm: Int? = null) {
    /** «Wi‑Fi 6 (802.11ax)», or «Wi‑Fi 4 (802.11n)». Null when unknown. */
    val generation get() = when (standard) { 4 -> "Wi‑Fi 4 (802.11n)"; 5 -> "Wi‑Fi 5 (802.11ac)"; 6 -> "Wi‑Fi 6 (802.11ax)"; 7 -> "Wi‑Fi 7 (802.11be)"; else -> null }
    /** «2x2 MIMO», or null. */
    val mimo get() = streams?.let { "${it}x$it MIMO" }

    companion object {
        const val BSS_LOAD = 11
        const val TPC_REPORT = 35
        const val HT_CAPS = 45
        const val VHT_CAPS = 191
        const val EXTENSION = 255
        const val HE_CAPS = 35
        const val EHT_CAPS = 108

        /** Reads the elements; [androidStandard] is ScanResult.getWifiStandard() when known (4 = n, 5 = ac, 6 = ax, 8 = be). */
        fun parse(ies: List<Ie>, androidStandard: Int = 0): ApInfo {
            fun find(id: Int, ext: Int = 0) = ies.firstOrNull { it.id == id && (id != EXTENSION || it.ext == ext) }?.bytes
            val ht = find(HT_CAPS); val vht = find(VHT_CAPS); val he = find(EXTENSION, HE_CAPS); val eht = find(EXTENSION, EHT_CAPS)
            val fromIes = when { eht != null -> 7; he != null -> 6; vht != null -> 5; ht != null -> 4; else -> 0 }
            val standard = when (androidStandard) { 4 -> 4; 5 -> 5; 6 -> 6; 8 -> 7; else -> fromIes }
            val streams = he?.let { mcsMapStreams(it, 17) } ?: vht?.let { mcsMapStreams(it, 4) } ?: ht?.let(::htStreams)
            val load = find(BSS_LOAD)?.takeIf { it.size >= 3 }
            val tpc = find(TPC_REPORT)?.takeIf { it.isNotEmpty() }
            return ApInfo(standard, streams, load?.let { u8(it, 0) or (u8(it, 1) shl 8) }, load?.let { (u8(it, 2) * 100 + 127) / 255 },
                tpc?.let { it[0].toInt() }?.takeIf { it in -10..40 })
        }

        private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

        /** HT: the receive MCS bitmask starts at byte 3; each of its first four bytes on is one stream. */
        private fun htStreams(b: ByteArray): Int? = if (b.size < 7) null else (0 until 4).count { b[3 + it].toInt() != 0 }.takeIf { it > 0 }

        /** VHT and HE: a 16-bit map, two bits per stream (3 = not supported). */
        private fun mcsMapStreams(b: ByteArray, at: Int): Int? {
            if (b.size < at + 2) return null
            val map = u8(b, at) or (u8(b, at + 1) shl 8)
            return (0 until 8).count { (map shr (it * 2)) and 3 != 3 }.takeIf { it > 0 }
        }
    }
}

/** The fastest a link can go with this access point, in Mbps (top MCS, short guard), per generation and width. Pure. */
object PhyRate {
    private val perStream = mapOf(
        4 to mapOf(20 to 72.2, 40 to 150.0),
        5 to mapOf(20 to 86.7, 40 to 200.0, 80 to 433.3, 160 to 866.7),
        6 to mapOf(20 to 143.4, 40 to 286.8, 80 to 600.5, 160 to 1201.0),
        7 to mapOf(20 to 172.1, 40 to 344.1, 80 to 720.6, 160 to 1441.2, 320 to 2882.4),
    )

    /** Null when the generation is unknown; one stream when the access point does not say. Older than Wi‑Fi 4: 54. */
    fun max(standard: Int, widthMhz: Int, streams: Int?): Int? {
        if (standard == 0) return null
        val table = perStream[standard] ?: return 54
        val w = table.keys.filter { it <= widthMhz.coerceAtLeast(20) }.maxOrNull() ?: 20
        return (table.getValue(w) * (streams ?: 1).coerceIn(1, 8)).roundToInt()
    }
}

/**
 * How far an access point is, roughly, from its signal and frequency (free-space loss): walls make it look farther.
 * Pure; metres, at least 1.
 */
object Distance {
    fun metres(dbm: Int, mhz: Int): Double = if (mhz <= 0) 0.0 else 10.0.pow((27.55 - 20 * log10(mhz.toDouble()) + abs(dbm)) / 20).coerceAtLeast(1.0)

    /** «≈ 4 m», «≈ 35 m», «> 100 m». */
    fun label(m: Double) = when { m > 100 -> "> 100 m"; m < 10 -> "≈ ${(m * 10).roundToInt() / 10.0} m".replace('.', ','); else -> "≈ ${m.roundToInt()} m" }
}

/** How free a channel is, from its load: Excelente under 15, Bueno under 35, Regular under 60, Malo. */
enum class ChannelGrade(val key: String, val below: Int) {
    EXCELLENT("excellent", 15), GOOD("good", 35), FAIR("fair", 60), POOR("poor", Int.MAX_VALUE);
    companion object { fun of(load: Int) = entries.first { load < it.below } }
}

/** One row of «Salud del canal»: how many networks use it, its load (0–100) and grade, and whether it is yours or the advised one. */
data class ChannelHealth(val band: Band, val channel: Int, val networks: Int, val load: Int, val yours: Boolean, val advised: Boolean) {
    val grade get() = ChannelGrade.of(load)
}

/** «Salud del canal»: every usual channel of a band (and any other in use), with its load. Pure. */
object ChannelHealthList {
    /** 6 GHz preferred scanning channels (where 6 GHz routers usually are). */
    val psc6 = listOf(5, 21, 37, 53, 69, 85, 101, 117, 133, 149, 165, 181, 197, 213, 229)

    fun of(aps: List<AccessPoint>, band: Band, own: AccessPoint?): List<ChannelHealth> {
        val inBand = aps.filter { it.band == band }
        val used = inBand.map { it.channel }.filter { it > 0 }
        val base = when (band) { Band.B24 -> (1..13).toList(); Band.B5 -> Channels.common5 + listOf(165); Band.B6 -> psc6 }
        val channels = (base + used + listOfNotNull(own?.takeIf { it.band == band }?.channel)).distinct().sorted()
        val ownBssid = own?.bssid
        val loads = channels.associateWith { Channels.load(aps, band, it, ownBssid) }
        val advised = own?.takeIf { it.band == band }?.let { Channels.advice(it, aps)?.best }
            ?: (if (band == Band.B24) Channels.clean24 else channels).minByOrNull { loads.getValue(it) }
        return channels.map { ch ->
            ChannelHealth(band, ch, inBand.count { it.channel == ch }, loads.getValue(ch), own?.band == band && own.channel == ch, ch == advised)
        }
    }
}

/**
 * «Editar» in the access point's page: a name of your own for it («Router del vecino»), by its MAC, in the app's
 * preferences (out of backups). Never sent by MCP. At most [MAX]; [NAME_MAX] characters.
 */
class ApNames(private val kv: KeyValues) {
    private fun all(): JSONObject = runCatching { JSONObject(kv.get(KEY) ?: "{}") }.getOrElse { JSONObject() }

    fun of(bssid: String): String? = all().optString(bssid.lowercase()).takeIf { it.isNotBlank() }

    /** Blank removes it. */
    fun set(bssid: String, name: String) {
        if (bssid.isBlank()) return
        val o = all(); val clean = name.trim().replace(Regex("\\s+"), " ").take(NAME_MAX)
        if (clean.isEmpty()) o.remove(bssid.lowercase()) else {
            if (!o.has(bssid.lowercase()) && o.length() >= MAX) o.remove(o.keys().next())
            o.put(bssid.lowercase(), clean)
        }
        kv.put(KEY, o.toString())
    }

    companion object { const val KEY = "ap_names"; const val MAX = 100; const val NAME_MAX = 40 }
}
