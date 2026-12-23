package com.zirakusa.redes.mcp

import com.zirakusa.redes.data.ChannelHealthList
import com.zirakusa.redes.data.Band
import com.zirakusa.redes.data.AccessPoint
import com.zirakusa.redes.data.Channels
import com.zirakusa.redes.data.LatencyStats
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.Ping
import com.zirakusa.redes.data.Result
import com.zirakusa.redes.data.RoamEvent
import com.zirakusa.redes.data.Sample
import com.zirakusa.redes.data.PresenceSensor
import com.zirakusa.redes.data.Status
import com.zirakusa.redes.data.Stir
import com.zirakusa.redes.data.StirEvent
import com.zirakusa.redes.data.StirReading
import com.zirakusa.redes.data.WifiFactors
import com.zirakusa.redes.data.ApCompare
import com.zirakusa.redes.data.CommonPorts
import com.zirakusa.redes.data.Device
import com.zirakusa.redes.data.DnsPacket
import com.zirakusa.redes.data.LanMemory
import com.zirakusa.redes.data.LanResult
import com.zirakusa.redes.data.Notice
import com.zirakusa.redes.data.Role
import com.zirakusa.redes.data.Ask
import com.zirakusa.redes.data.Asked
import com.zirakusa.redes.data.Requests
import com.zirakusa.redes.data.Secrets
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

/** What the tools read and run; the app gives Android's connection and Cloudflare, tests a fake. */
interface NetData {
    fun status(): Status
    fun history(): List<Result>
    /** The Wi‑Fi networks of the last look around (empty without permission). */
    fun nearby(): List<AccessPoint>
    /** Runs a speed test and keeps it; [com.zirakusa.redes.data.Busy] when one is running. */
    suspend fun speedTest(): Result
    /** Leaves [ask] waiting for the person, who answers inside Redes. */
    fun ask(ask: Ask): Asked
    fun zone(): ZoneId = ZoneId.systemDefault()
    fun now(): Long = System.currentTimeMillis()
    /** «Señal»: the Wi‑Fi readings in memory (while Redes is open) and the access point changes of your own network. */
    fun signal(): List<Sample> = emptyList()
    fun roaming(): List<RoamEvent> = emptyList()
    /** «Latencia»: the router's and Internet's readings in memory. */
    fun gatewayPings(): List<Ping> = emptyList()
    fun internetPings(): List<Ping> = emptyList()
    /** «Latencia de red» › the hosts the person added on the phone, in their order, with their readings and addresses (only read). */
    fun hosts(): List<Triple<String, String?, List<Ping>>> = emptyList()
    /** Takes [count] latency rounds now (router and speed.cloudflare.com); [com.zirakusa.redes.data.Busy] while a speed test runs. */
    suspend fun latencyTest(count: Int): LatencyRun = LatencyRun(emptyList(), emptyList())
    /** «Descubrir › Movimiento (beta)»: only read; the person starts and stops it on the phone. */
    fun motion(): MotionNow = MotionNow(false, PresenceSensor().reading, emptyList())
    /** «Descubrir › Wi‑Fi»: the person's last search and checks (only read; MCP never starts one). */
    fun lan(): LanMemory = LanMemory()
    /** «Velocidad › Entre dispositivos»: the tests between two phones, newest first. */
    fun lanTests(): List<LanResult> = emptyList()
    /** «Latencia › DNS»: the readings of the phone's DNS server (only a local one) in memory. */
    fun dnsPings(): List<Ping> = emptyList()
    /** «Avisos de conexión»: whether they are on and the last ones shown. */
    fun notices(): Pair<Boolean, List<Notice>> = false to emptyList()
}

/** The readings of one network_latency_test: router, Internet and the local DNS (empty when it is not local). */
data class LatencyRun(val gateway: List<Ping>, val internet: List<Ping>, val dns: List<Ping> = emptyList())

/** «Movimiento (beta)» as the tools read it: whether it watches now, what it says and its moments with movement. */
data class MotionNow(val running: Boolean, val reading: StirReading, val events: List<StirEvent>)

/** An expected failure the AI can read (structuredContent.error.code), never a crash. */
class ToolFailure(val code: String, message: String) : Exception(message)

/**
 * Redes' MCP tools: the connection now, the Wi‑Fi networks nearby with channel advice, and the speed tests made; with a
 * read-and-write token the AI can also run a test on Wi‑Fi; where data costs money the person confirms it inside Redes.
 * No tool opens a port, looks for devices or checks one.
 */
object NetTools {
    class Tool(val name: String, val description: String, val write: Boolean, val schema: JSONObject)

    private fun schema(required: List<String>, vararg props: Pair<String, JSONObject>) = JSONObject()
        .put("type", "object").put("properties", JSONObject().apply { props.forEach { (k, v) -> put(k, v) } })
        .put("required", JSONArray(required)).put("additionalProperties", false)
    private fun prop(type: String, description: String) = JSONObject().put("type", type).put("description", description)

    val tools = listOf(
        Tool("network_status", "How the phone is connected now: Wi‑Fi (name, signal, band, channel, speed of the link) or mobile data, " +
            "local addresses, router and DNS; for Wi‑Fi also the channel width and speed factors (grade good/fair/bad and what limits it: " +
            "spectrum, radio, channel).", false, schema(emptyList())),
        Tool("network_wifi_nearby", "Wi‑Fi networks seen nearby (name, signal, band, channel, channel width, security) and, for the phone's Wi‑Fi, " +
            "a calmer channel to set on the router.", false, schema(emptyList(), "limit" to prop("integer", "1–50, default 20."))),
        Tool("network_channel_health", "«Salud del canal»: every usual Wi‑Fi channel of a band with how many networks use it, how busy it is " +
            "(load 0–100) and its grade (excellent/good/fair/poor), marking the phone's channel and the advised one.", false,
            schema(emptyList(), "band" to prop("string", "«2.4», «5» or «6»; default the band of the phone's Wi‑Fi, else 2.4."))),
        Tool("network_speed_history", "The speed tests made, newest first: download and upload in Mbps, ping and jitter in ms, " +
            "and what the connection is good for.", false, schema(emptyList(), "limit" to prop("integer", "1–50, default 10."))),
        Tool("network_speed_result", "One speed test by its id (from network_speed_history).", false,
            schema(listOf("id"), "id" to prop("integer", "From network_speed_history."))),
        Tool("network_speed_test", "Runs a speed test now (about 20 seconds; uses up to 120 MB, 30 MB on mobile data with data saver) and keeps it. " +
            "On mobile data or a metered Wi‑Fi it only asks: the person confirms inside Redes (needs_confirmation).",
            true, schema(emptyList(), "allow_mobile" to prop("boolean", "Ask the person to run it on mobile data (it uses their data). Default false."))),
        Tool("network_signal", "The connected Wi‑Fi's signal now (dBm, band and channel width, link speed down/up) with its readings of the last " +
            "minutes (taken every ~2 s while Redes is open) and the last access point changes (roaming) of the user's own network.", false,
            schema(emptyList(), "minutes" to prop("integer", "1–5, default 5: how far back the readings go."))),
        Tool("network_latency", "Latency recorded while «Señal» or «Latencia de red» was open: to the router (local network), to Internet " +
            "(speed.cloudflare.com) and to the hosts the user added on the phone (only the user adds them), " +
            "with average, jitter, best, worst and packet loss %.", false, schema(emptyList())),
        Tool("network_latency_test", "Measures latency now: [count] rounds to the router, to speed.cloudflare.com (a few KB of data) and to the phone's " +
            "own DNS server when it is on the local network.", true,
            schema(emptyList(), "count" to prop("integer", "3–20, default 10."))),
        Tool("network_motion", "Beta motion sensor (Redes › Descubrir › Movimiento), only while the user runs it on the phone: whether the " +
            "connected Wi‑Fi's signal strength wobbles like when someone moves between the phone and the router (still/maybe/motion, " +
            "level 0–100) and the last moments with motion. It cannot see, count or identify people or animals.", false,
            schema(emptyList(), "limit" to prop("integer", "1–20, default 5: how many moments with motion."))),
        Tool("network_devices", "Devices found on the user's own Wi‑Fi in the last search the user made on the phone (Redes › Descubrir › " +
            "Wi‑Fi › Buscar): an id, role (router/me/other), kind (phone, printer, tv…), name and how each said who it is (mDNS, SSDP/UPnP, " +
            "NetBIOS, SNMP, DNS), plus the ping and common ports the user checked. Never addresses. Only read: the AI cannot start a search.", false,
            schema(emptyList(), "limit" to prop("integer", "1–100, default 50."))),
        Tool("network_device_detail", "One device of the last search by its id (from network_devices): everything it said about itself " +
            "(services, model, workgroup, system name), and the ping (average, loss) and common open ports from the user's own checks.", false,
            schema(listOf("id"), "id" to prop("integer", "From network_devices."))),
        Tool("network_lan_speed", "Speed tests between two phones on the same local network, both running Redes (Velocidad › Entre " +
            "dispositivos), newest first: download, upload, ping and jitter. Only read: the user starts them on the phone.", false,
            schema(emptyList(), "limit" to prop("integer", "1–50, default 10."))),
        Tool("network_ap_compare", "Compares the access points of one Wi‑Fi network across bands from the last scan: band, channel, width, " +
            "signal, approximate distance, channel load, which one the phone is on and which is best. No hardware addresses.", false,
            schema(emptyList(), "name" to prop("string", "The network's name; default the phone's Wi‑Fi."))),
        Tool("network_dns", "DNS latency and loss recorded while «Señal» or «Latencia de red» was open: one tiny question at a time to the " +
            "phone's own DNS server, only when it is on the local network and private DNS is off.", false, schema(emptyList())),
        Tool("network_notices", "Connection notices (off by default; the user turns them on in Ajustes): whether they are on, and the last " +
            "ones shown (Wi‑Fi connected, disconnected, access point changed with its channels).", false,
            schema(emptyList(), "limit" to prop("integer", "1–20, default 10."))),
    )

    fun available(access: Access) = tools.filter { !it.write || access == Access.WRITE }

    suspend fun call(name: String, args: JSONObject, access: Access, data: NetData): JSONObject {
        val tool = tools.firstOrNull { it.name == name } ?: throw ToolFailure("UNKNOWN_TOOL", "No tool named $name.")
        if (tool.write && access != Access.WRITE) throw ToolFailure("READ_ONLY", "This token can only read. Ask for a read-and-write token.")
        val known = tool.schema.getJSONObject("properties").keys().asSequence().toSet()
        args.keys().forEach { if (it !in known) throw ToolFailure("BAD_ARGUMENT", "Unknown argument «$it».") }
        return when (name) {
            "network_status" -> status(data.status(), data.nearby())
            "network_wifi_nearby" -> nearby(data, limit(args, 20, 50))
            "network_channel_health" -> health(args, data)
            "network_speed_history" -> limit(args, 10, 50).let { n ->
                val all = data.history()
                JSONObject().put("total", all.size).put("tests", JSONArray(all.take(n).map { result(it, data.zone()) }))
            }
            "network_speed_result" -> {
                val id = (args.opt("id") as? Int)?.toLong() ?: (args.opt("id") as? Long) ?: throw ToolFailure("BAD_ARGUMENT", "«id» is a whole number.")
                val r = data.history().firstOrNull { it.id == id } ?: throw ToolFailure("NOT_FOUND", "No speed test with id $id.")
                JSONObject().put("test", result(r, data.zone()))
            }
            "network_speed_test" -> test(args, data)
            "network_signal" -> signal(data, range(args, "minutes", 5, 1..5))
            "network_latency" -> {
                val g = data.gatewayPings(); val i = data.internetPings()
                if (g.isEmpty() && i.isEmpty() && data.hosts().all { it.third.isEmpty() }) throw ToolFailure("NOT_FOUND", "No latency readings yet: the user can open Redes › Señal, or call network_latency_test.")
                latency(data.status(), g, i, data)
            }
            "network_latency_test" -> {
                val n = range(args, "count", 10, 3..20)
                val s = data.status()
                if (s.link == Link.NONE) throw ToolFailure("NO_CONNECTION", "The phone has no connection now.")
                val run = try { data.latencyTest(n) } catch (_: com.zirakusa.redes.data.Busy) { throw ToolFailure("BUSY", "A speed test is running on the phone.") }
                latency(s, run.gateway, run.internet, data).put("dns", DnsPacket.server(s)?.let { stats(run.dns).put("server", it) } ?: JSONObject.NULL)
            }
            "network_motion" -> motion(data, limit(args, 5, 20))
            "network_devices" -> devices(data, limit(args, 50, 100))
            "network_device_detail" -> {
                val id = (args.opt("id") as? Int) ?: (args.opt("id") as? Long)?.toInt() ?: throw ToolFailure("BAD_ARGUMENT", "«id» is a whole number.")
                val list = searched(data)
                val d = list.getOrNull(id - 1) ?: throw ToolFailure("NOT_FOUND", "No device with id $id in the last search (1–${list.size}).")
                JSONObject().put("device", device(id, d, data, detail = true))
            }
            "network_lan_speed" -> limit(args, 10, 50).let { n ->
                val all = data.lanTests()
                if (all.isEmpty()) throw ToolFailure("NOT_FOUND", "No tests between phones yet: the user opens Redes › Velocidad › Entre dispositivos on two phones of the same Wi‑Fi.")
                JSONObject().put("total", all.size).put("tests", JSONArray(all.take(n).map { r ->
                    JSONObject().put("at", time(r.at, data)).put("peer", named(r.peer)).put("address", r.address.ifBlank { JSONObject.NULL }).put("download_mbps", r.down).put("upload_mbps", r.up)
                        .put("ping_ms", r.ping).put("jitter_ms", r.jitter)
                })).put("note", "Both phones on the same access point: each byte crosses the air twice, so about half of one hop.")
            }
            "network_ap_compare" -> compare(args, data)
            "network_dns" -> {
                val s = data.status(); val p = data.dnsPings()
                val server = DnsPacket.server(s)
                if (p.isEmpty()) throw ToolFailure("NOT_FOUND", if (server == null) "Not measured: the phone's DNS server is not on the local network or private DNS is on."
                    else "No DNS readings yet: the user can open Redes › Señal › Latencia.")
                val t = LatencyStats.of(p)
                JSONObject().put("server", server ?: JSONObject.NULL).put("readings", t.count).put("average_ms", t.average ?: JSONObject.NULL)
                    .put("jitter_ms", t.jitter ?: JSONObject.NULL).put("min_ms", t.min ?: JSONObject.NULL).put("max_ms", t.max ?: JSONObject.NULL)
                    .put("loss_percent", t.lossPercent).put("at", time(data.now(), data))
            }
            "network_notices" -> limit(args, 10, 20).let { n ->
                val (on, list) = data.notices()
                JSONObject().put("enabled", on).put("notices", JSONArray(list.take(n).map { e ->
                    JSONObject().put("at", time(e.at, data)).put("kind", e.kind.key).put("network", named(e.ssid))
                        .put("from_channel", if (e.fromChannel > 0) e.fromChannel else JSONObject.NULL).put("to_channel", if (e.toChannel > 0) e.toChannel else JSONObject.NULL)
                }))
            }
            else -> throw ToolFailure("UNKNOWN_TOOL", "No tool named $name.")
        }
    }

    private fun motion(data: NetData, limit: Int): JSONObject {
        val m = data.motion()
        if (!m.running && m.events.isEmpty()) throw ToolFailure("NOT_FOUND",
            "The motion sensor is not running: the user starts it on the phone in Redes › Descubrir › Movimiento › Empezar, with the phone lying still.")
        val r = m.reading
        val learned = r.stir in setOf(Stir.STILL, Stir.MAYBE, Stir.MOTION)
        val now = data.now()
        return JSONObject().put("running", m.running).put("state", if (m.running) r.stir.key else "stopped")
            .put("motion_level", if (m.running && learned) r.score else JSONObject.NULL)
            .put("wobble_db", if (m.running && learned) Math.round(r.spreadDb * 10) / 10.0 else JSONObject.NULL)
            .put("usual_wobble_db", if (learned) Math.round(r.noiseDb * 10) / 10.0 else JSONObject.NULL)
            .put("moments", JSONArray(m.events.take(limit).map { e ->
                JSONObject().put("at", Instant.ofEpochMilli(e.start).atZone(data.zone()).toLocalDateTime().withNano(0).toString())
                    .put("seconds_ago", (now - e.start) / 1000).put("ongoing", e.end == null)
                    .put("seconds", ((e.end ?: now) - e.start) / 1000).put("peak_level", e.peak)
            }))
            .put("note", "Beta, from the Wi‑Fi signal strength only: it says something moved between the phone and the router, " +
                "not who or what. Moving the phone, a microwave or the router itself can give false alerts.")
    }

    private fun time(at: Long, data: NetData) = Instant.ofEpochMilli(at).atZone(data.zone()).toLocalDateTime().withNano(0).toString()

    private fun searched(data: NetData): List<Device> = data.lan().devices.ifEmpty {
        throw ToolFailure("NOT_FOUND", "No search yet: the user taps «Buscar» in Redes › Descubrir › Wi‑Fi (the AI cannot start one).")
    }

    private fun devices(data: NetData, limit: Int): JSONObject {
        val list = searched(data)
        return JSONObject().put("searched_at", time(data.lan().at, data)).put("total", list.size)
            .put("devices", JSONArray(list.take(limit).mapIndexed { i, d -> device(i + 1, d, data, detail = false) }))
    }

    /** A device without its address or hardware address: id, role, kind, name, sources and the user's checks. */
    private fun device(id: Int, d: Device, data: NetData, detail: Boolean): JSONObject {
        val o = JSONObject().put("id", id).put("role", d.role.key).put("kind", d.kind.key)
            .put("name", if (d.name.isNotBlank()) named(d.name) else if (d.role == Role.ME) "this phone" else JSONObject.NULL)
            .put("sources", JSONArray(d.sources.map { it.key })).put("runs_redes", d.redes)
        if (detail) o.put("said", JSONArray(d.hints.map { h ->
            JSONObject().put("source", h.source.key).put("name", named(h.name.ifBlank { null })).put("kind", h.kind?.key ?: JSONObject.NULL)
                .put("detail", named(h.detail.ifBlank { null }))
        }))
        data.lan().note(d.ip)?.let { n ->
            n.ping?.let { p -> o.put("ping", JSONObject().put("average_ms", p.average ?: JSONObject.NULL).put("loss_percent", p.lossPercent).put("readings", p.count).put("at", time(n.pingAt, data))) }
            n.ports?.let { r -> o.put("ports", JSONObject().put("checked", r.checked).put("no_answer", r.silent).put("at", time(r.at, data))
                .put("open", JSONArray(r.open.map { JSONObject().put("port", it).put("service", CommonPorts.name(it)) }))) }
        }
        return o
    }

    private fun compare(args: JSONObject, data: NetData): JSONObject {
        val own = data.status().wifi
        val name = if (args.has("name")) (args.opt("name") as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: throw ToolFailure("BAD_ARGUMENT", "«name» is a network name.")
            else own?.ssid ?: throw ToolFailure("BAD_ARGUMENT", "The phone is not on a named Wi‑Fi now: pass «name».")
        val aps = data.nearby()
        // The name as it left, or as it is.
        val same = ApCompare.same(aps, name).ifEmpty { aps.firstOrNull { it.ssid.isNotEmpty() && Secrets.mask(it.ssid) == name }?.let { ApCompare.same(aps, it.ssid) }.orEmpty() }
        if (same.isEmpty()) throw ToolFailure("NOT_FOUND", if (aps.isEmpty()) "No Wi‑Fi list yet: the user has to allow «Wi‑Fi cercanas» in Redes."
            else "No access point named «$name» in the last scan.")
        val rows = ApCompare.rows(aps, same.map { it.bssid }.take(12), own)
        val best = ApCompare.best(rows)
        return JSONObject().put("network", named(name)).put("access_points", JSONArray(rows.mapIndexed { i, r ->
            JSONObject().put("n", i + 1).put("band", r.ap.band?.key ?: JSONObject.NULL).put("channel", r.ap.channel).put("width_mhz", r.ap.widthMhz)
                .put("signal_dbm", r.ap.dbm).put("signal", r.level.key).put("distance_m", Math.round(r.metres * 10) / 10.0)
                .put("channel_load", r.load).put("connected", r.connected).put("best", r === best)
        })).put("note", "Distance is approximate (free-space loss); walls make it look farther. Signals of other access points come from the last scan.")
            .also { o -> best?.let { b -> if (!b.connected && own?.ssid == name) o.put("advice", "Another access point of this network is ${b.ap.dbm - (own.dbm)} dB stronger here (${b.ap.band?.label}, channel ${b.ap.channel}).") } }
    }

    private fun status(s: Status, aps: List<AccessPoint>): JSONObject {
        val o = JSONObject().put("link", s.link.key).put("online", s.online).put("metered", s.metered)
            .put("addresses", JSONArray(s.addresses)).put("gateway", s.gateway).put("dns", JSONArray(s.dns)).put("private_dns", s.privateDns)
        s.wifi?.let { w ->
            o.put("wifi", JSONObject().put("name", named(w.ssid)).put("signal_dbm", w.dbm).put("signal", w.level.key)
                .put("band", w.band?.key ?: JSONObject.NULL).put("channel", w.channel).put("link_mbps", w.linkMbps)
                .put("generation", if (w.generation > 0) w.generation else JSONObject.NULL).put("security", w.security?.key ?: JSONObject.NULL)
                .put("width_mhz", if (w.widthMhz > 0) w.widthMhz else JSONObject.NULL)
                .put("max_link_mbps", if (w.maxRxMbps > 0) JSONObject().put("rx", w.maxRxMbps).put("tx", w.maxTxMbps) else JSONObject.NULL)
                .put("factors", WifiFactors.of(w, aps).let { f ->
                    JSONObject().put("grade", f.verdict.key).put("warnings", JSONArray(f.problems)).put("channel_load", f.load)
                }))
        }
        if (s.link == Link.CELLULAR) o.put("mobile", JSONObject().put("carrier", s.carrier).put("type", s.cellType))
        return o
    }

    private fun nearby(data: NetData, limit: Int): JSONObject {
        val aps = data.nearby()
        val own = data.status().wifi
        val o = JSONObject().put("total", aps.size).put("networks", JSONArray(aps.take(limit).map { ap ->
            JSONObject().put("name", named(ap.ssid.ifEmpty { "(hidden)" })).put("signal_dbm", ap.dbm).put("band", ap.band?.key ?: JSONObject.NULL)
                .put("channel", ap.channel).put("width_mhz", ap.widthMhz).put("security", ap.security.key).put("yours", own?.bssid != null && own.bssid.equals(ap.bssid, true))
        }))
        if (aps.isEmpty()) o.put("note", "No list yet: the user has to allow «Wi‑Fi cercanas» in Redes (Android asks for it).")
        own?.let { w -> Channels.advice(w.asAccessPoint(), aps) }?.let { a ->
            o.put("advice", JSONObject().put("band", a.band.key).put("channel", a.current).put("load", a.load).put("best_channel", a.best)
                .put("best_load", a.bestLoad).put("worth_changing", a.worthChanging))
        }
        return o
    }

    private fun health(args: JSONObject, data: NetData): JSONObject {
        val own = data.status().wifi?.let { w -> data.nearby().firstOrNull { it.bssid.equals(w.bssid, true) } ?: w.asAccessPoint() }
        val band = if (args.has("band")) (args.opt("band") as? String)?.let { k -> Band.entries.firstOrNull { it.key == k } }
            ?: throw ToolFailure("BAD_ARGUMENT", "«band» is «2.4», «5» or «6».") else own?.band ?: Band.B24
        val aps = data.nearby()
        if (aps.isEmpty()) throw ToolFailure("NOT_FOUND", "No Wi‑Fi list yet: the user has to allow «Wi‑Fi cercanas» in Redes (Android asks for it).")
        return JSONObject().put("band", band.key).put("channels", JSONArray(ChannelHealthList.of(aps, band, own).map { h ->
            JSONObject().put("channel", h.channel).put("networks", h.networks).put("load", h.load).put("grade", h.grade.key)
                .put("yours", h.yours).put("advised", h.advised)
        }))
    }

    private suspend fun test(args: JSONObject, data: NetData): JSONObject {
        val mobileOk = if (args.has("allow_mobile")) args.opt("allow_mobile") as? Boolean ?: throw ToolFailure("BAD_ARGUMENT", "«allow_mobile» is true or false.") else false
        val s = data.status()
        if (s.link == Link.NONE || !s.online) throw ToolFailure("NO_CONNECTION", "The phone has no working internet connection now.")
        if (s.link == Link.CELLULAR && !mobileOk) throw ToolFailure("ON_MOBILE_DATA", "The phone is on mobile data; a test uses the user's data. Ask the user, then call again with allow_mobile true.")
        if (s.link == Link.CELLULAR || s.metered) return ask(s, data)
        val r = try { data.speedTest() } catch (_: com.zirakusa.redes.data.Busy) { throw ToolFailure("BUSY", "A speed test is already running on the phone.") }
        return JSONObject().put("test", result(r, data.zone()))
    }

    /** Data that may cost money: the person says yes in Redes, for this network, once. */
    private fun ask(s: Status, data: NetData): JSONObject {
        when (data.ask(Ask(SPEED_TEST, JSONObject().put("network", s.networkName()).put("link", s.link.key).toString()))) {
            Asked.WAITING -> Unit
            Asked.TOO_MANY -> throw ToolFailure("TOO_MANY", "Too many requests: ${Requests.PENDING} may wait at once and ${Requests.RECENT} be made every ten minutes. Ask the person to answer the ones on the phone.")
            Asked.SILENT -> throw ToolFailure("NOTIFICATIONS_OFF", "Redes' notifications are off, so it can't ask the person. Nothing was done.")
        }
        return JSONObject().put("needs_confirmation", true).put("done", false)
            .put("message", "No test yet: this connection's data may cost money, so the person has to confirm it inside Redes. Read network_speed_history later.")
    }
    const val SPEED_TEST = "network_speed_test"

    /** Whether the phone is still on the network the person read about. */
    fun still(ask: Ask, s: Status): Boolean = ask.kind == SPEED_TEST && s.link != Link.NONE &&
        runCatching { JSONObject(ask.args) }.getOrNull()?.let { it.optString("network") == s.networkName() && it.optString("link") == s.link.key } == true

    /** Names (networks, devices, hosts) are free text somebody wrote: codes and keys in them stay in the phone. */
    private fun named(name: String?): Any = name?.let { Secrets.mask(it) } ?: JSONObject.NULL

    private fun result(r: Result, zone: ZoneId) = JSONObject().put("id", r.id)
        .put("at", Instant.ofEpochMilli(r.at).atZone(zone).toLocalDateTime().withNano(0).toString())
        .put("download_mbps", r.down).put("upload_mbps", r.up).put("ping_ms", r.ping).put("jitter_ms", r.jitter).put("link", r.link.key)
        .put("network", named(r.network)).put("server", r.server).put("good_for", JSONArray(r.uses.map { it.key }))

    /** The connected Wi‑Fi only; access points by channel and signal, never their hardware addresses. */
    private fun signal(data: NetData, minutes: Int): JSONObject {
        val w = data.status().wifi ?: throw ToolFailure("NOT_FOUND", "The phone is not on Wi‑Fi now.")
        val now = data.now()
        val samples = data.signal().filter { now - it.at in 0..minutes * 60_000L }
        val o = JSONObject().put("name", named(w.ssid)).put("signal_dbm", w.dbm).put("signal", w.level.key)
            .put("band", w.band?.key ?: JSONObject.NULL).put("width_mhz", if (w.widthMhz > 0) w.widthMhz else JSONObject.NULL).put("band_label", w.bandWidth)
            .put("channel", w.channel).put("link_mbps", JSONObject().put("down", w.downMbps).put("up", w.upMbps))
            .put("readings", JSONArray(samples.map { JSONObject().put("seconds_ago", (now - it.at) / 1000).put("dbm", it.dbm) }))
        if (samples.isNotEmpty()) o.put("readings_min_dbm", samples.minOf { it.dbm }).put("readings_max_dbm", samples.maxOf { it.dbm })
            .put("readings_avg_dbm", Math.round(samples.map { it.dbm }.average()))
        else o.put("note", "No readings in memory: they are taken while Redes is open.")
        o.put("roaming", JSONArray(data.roaming().take(10).map { e: RoamEvent ->
            JSONObject().put("at", Instant.ofEpochMilli(e.at).atZone(data.zone()).toLocalDateTime().withNano(0).toString()).put("network", named(e.ssid))
                .put("from_channel", e.fromChannel).put("to_channel", e.toChannel).put("before_dbm", e.dbmBefore).put("after_dbm", e.dbmAfter)
        }))
        return o
    }

    private fun stats(p: List<Ping>) = LatencyStats.of(p).let { t ->
        JSONObject().put("readings", t.count).put("average_ms", t.average ?: JSONObject.NULL).put("jitter_ms", t.jitter ?: JSONObject.NULL)
            .put("min_ms", t.min ?: JSONObject.NULL).put("max_ms", t.max ?: JSONObject.NULL).put("loss_percent", t.lossPercent)
    }

    private fun latency(s: Status, g: List<Ping>, i: List<Ping>, data: NetData): JSONObject {
        return JSONObject().put("router", stats(g).put("address", s.gateway)).put("internet", stats(i).put("host", "speed.cloudflare.com"))
            .put("hosts", JSONArray(data.hosts().map { (name, address, p) -> stats(p).put("host", if (name.all { it.isDigit() || it == '.' }) name else named(name)).put("address", address ?: JSONObject.NULL) }))
            .put("at", Instant.ofEpochMilli(data.now()).atZone(data.zone()).toLocalDateTime().withNano(0).toString())
    }

    private fun range(args: JSONObject, key: String, default: Int, ok: IntRange): Int {
        if (!args.has(key)) return default
        val n = (args.opt(key) as? Int) ?: (args.opt(key) as? Long)?.toInt() ?: throw ToolFailure("BAD_ARGUMENT", "«$key» is a whole number.")
        if (n !in ok) throw ToolFailure("BAD_ARGUMENT", "«$key» is ${ok.first}–${ok.last}.")
        return n
    }

    private fun limit(args: JSONObject, default: Int, max: Int): Int {
        if (!args.has("limit")) return default
        val n = (args.opt("limit") as? Int) ?: (args.opt("limit") as? Long)?.toInt() ?: throw ToolFailure("BAD_ARGUMENT", "«limit» is a whole number.")
        if (n !in 1..max) throw ToolFailure("BAD_ARGUMENT", "«limit» is 1–$max.")
        return n
    }
}
