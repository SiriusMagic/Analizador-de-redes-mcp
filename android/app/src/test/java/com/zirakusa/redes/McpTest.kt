package com.zirakusa.redes

import com.zirakusa.redes.data.Ask
import com.zirakusa.redes.data.Asked
import com.zirakusa.redes.data.Busy
import com.zirakusa.redes.data.History
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.MapValues
import com.zirakusa.redes.data.Ping
import com.zirakusa.redes.data.Result
import com.zirakusa.redes.data.RoamEvent
import com.zirakusa.redes.data.Sample
import com.zirakusa.redes.data.Status
import com.zirakusa.redes.mcp.Access
import com.zirakusa.redes.mcp.McpHandler
import com.zirakusa.redes.mcp.MotionNow
import com.zirakusa.redes.mcp.NetData
import com.zirakusa.redes.mcp.Token
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneOffset

/** Redes' MCP: tools list, good calls, bad arguments, not found, mobile data and busy, read-only tokens, wrong tokens, hub link. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpTest {
    private val history = History(MapValues())
    private val data = object : NetData {
        var now: Status = Nets.wifi
        var busy = false
        var tests = 0
        override fun status() = now
        override fun history() = history.list()
        var around = Nets.around
        override fun nearby() = around
        override suspend fun speedTest(): Result { if (busy) throw Busy(); tests++; return history.add(Result(0, 1_700_000_000_000, 92.4, 18.1, 11.0, 2.0, now.link, now.networkName(), "UIO")) }
        var asks = 0
        var answer = Asked.WAITING
        override fun ask(ask: Ask): Asked { if (answer == Asked.WAITING) asks++; return answer }
        override fun zone() = ZoneOffset.UTC
        override fun now() = 1_700_000_300_000
        var pings = listOf(Ping(1_700_000_290_000, 3.0), Ping(1_700_000_292_000, null))
        var latencyRounds = 0
        override fun signal() = listOf(Sample(1_700_000_000_000, -80), Sample(1_700_000_230_000, -60), Sample(1_700_000_298_000, -52))
        override fun roaming() = listOf(RoamEvent(1_700_000_100_000, "Casa", "aa:bb:cc:00:00:02", "aa:bb:cc:00:00:01", -78, -52, 36, 6))
        override fun gatewayPings() = pings
        override fun internetPings() = pings.map { it.copy(ms = it.ms?.times(10)) }
        override fun hosts() = listOf(Triple("x.com", "172.66.0.227", pings.map { it.copy(ms = it.ms?.times(20)) }))
        val lanMem = com.zirakusa.redes.data.LanMemory()
        override fun lan() = lanMem
        var lanRuns = listOf<com.zirakusa.redes.data.LanResult>()
        override fun lanTests() = lanRuns
        var dns = listOf<Ping>()
        override fun dnsPings() = dns
        var noticesOn = false
        var noticeList = listOf<com.zirakusa.redes.data.Notice>()
        override fun notices() = noticesOn to noticeList
        var motion = MotionNow(false, com.zirakusa.redes.data.PresenceSensor().reading, emptyList())
        override fun motion() = motion
        override suspend fun latencyTest(count: Int): com.zirakusa.redes.mcp.LatencyRun {
            if (busy) throw Busy(); latencyRounds += count
            return com.zirakusa.redes.mcp.LatencyRun(List(count) { Ping(it.toLong(), 2.0 + it) }, List(count) { Ping(it.toLong(), if (it == 0) null else 30.0) },
                List(count) { Ping(it.toLong(), 4.0) })
        }
    }
    private val writer = Token("red_" + "w".repeat(40), Access.WRITE)
    private val reader = Token("red_" + "r".repeat(40), Access.READ)
    private val handler = McpHandler({ listOf(writer, reader) }, data, "0.1.0")

    private fun rpc(token: Token, method: String, params: JSONObject = JSONObject()) = runBlocking {
        JSONObject(handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(),
            JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params).toString()).body).getJSONObject("result")
    }
    private fun tool(name: String, args: JSONObject, token: Token = writer) = rpc(token, "tools/call", JSONObject().put("name", name).put("arguments", args))
    private fun ok(name: String, args: JSONObject = JSONObject()) =
        tool(name, args).also { assertFalse(it.toString(), it.optBoolean("isError")) }.getJSONObject("structuredContent")
    private fun code(name: String, args: JSONObject = JSONObject(), token: Token = writer) = tool(name, args, token).also { assertTrue(it.optBoolean("isError")) }
        .getJSONObject("structuredContent").getJSONObject("error").getString("code")
    private fun names(token: Token) = rpc(token, "tools/list").getJSONArray("tools").let { t -> (0 until t.length()).map { t.getJSONObject(it).getString("name") } }

    @Test fun listsTheTools() {
        assertEquals(listOf("network_status", "network_wifi_nearby", "network_channel_health", "network_speed_history", "network_speed_result", "network_speed_test",
            "network_signal", "network_latency", "network_latency_test", "network_motion") + NEW, names(writer))
        assertEquals(listOf("network_status", "network_wifi_nearby", "network_channel_health", "network_speed_history", "network_speed_result", "network_signal",
            "network_latency", "network_motion") + NEW, names(reader))                    // the new ones only read
        assertEquals("redes", rpc(writer, "initialize").getJSONObject("serverInfo").getString("name"))
    }

    @Test fun statusNearbyAndTests() {
        val s = ok("network_status")
        assertEquals("wifi", s.getString("link")); assertEquals("Casa", s.getJSONObject("wifi").getString("name"))
        assertEquals(6, s.getJSONObject("wifi").getInt("channel")); assertEquals("excellent", s.getJSONObject("wifi").getString("signal"))
        assertEquals("192.168.1.1", s.getString("gateway"))
        assertEquals(20, s.getJSONObject("wifi").getInt("width_mhz"))
        val f = s.getJSONObject("wifi").getJSONObject("factors")
        assertEquals("fair", f.getString("grade")); assertEquals("[\"spectrum\"]", f.getJSONArray("warnings").toString())
        val n = ok("network_wifi_nearby", JSONObject().put("limit", 3))
        assertEquals(5, n.getInt("total")); assertEquals(3, n.getJSONArray("networks").length())
        assertEquals(1, n.getJSONObject("advice").getInt("best_channel")); assertTrue(n.getJSONObject("advice").getBoolean("worth_changing"))
        assertEquals(20, n.getJSONArray("networks").getJSONObject(0).getInt("width_mhz"))
        assertFalse(n.getJSONArray("networks").getJSONObject(0).has("bssid"))                 // neighbours' hardware addresses never go out
        val h = ok("network_channel_health")
        assertEquals("2.4", h.getString("band")); assertEquals(13, h.getJSONArray("channels").length())
        val six = h.getJSONArray("channels").getJSONObject(5)
        assertEquals(6, six.getInt("channel")); assertTrue(six.getBoolean("yours")); assertTrue(h.getJSONArray("channels").getJSONObject(0).getBoolean("advised"))
        assertEquals(1, ok("network_channel_health", JSONObject().put("band", "5")).getJSONArray("channels").getJSONObject(0).getInt("networks"))
        val t = ok("network_speed_test").getJSONObject("test")
        assertEquals(92.4, t.getDouble("download_mbps"), 0.0); assertEquals("Casa", t.getString("network"))
        assertTrue(t.getJSONArray("good_for").toString().contains("video_4k"))
        assertEquals(1, ok("network_speed_history").getInt("total"))
        assertEquals("2023-11-14T22:13:20", ok("network_speed_result", JSONObject().put("id", t.getLong("id"))).getJSONObject("test").getString("at"))
    }

    @Test fun badArgumentsAreRefused() {
        assertEquals("BAD_ARGUMENT", code("network_wifi_nearby", JSONObject().put("limit", 0)))
        assertEquals("BAD_ARGUMENT", code("network_channel_health", JSONObject().put("band", "7")))
        assertEquals("BAD_ARGUMENT", code("network_channel_health", JSONObject().put("band", 5)))
        assertEquals("BAD_ARGUMENT", code("network_speed_history", JSONObject().put("limit", "5")))
        assertEquals("BAD_ARGUMENT", code("network_speed_result", JSONObject().put("id", "1")))
        assertEquals("BAD_ARGUMENT", code("network_speed_test", JSONObject().put("allow_mobile", "yes")))
        assertEquals("BAD_ARGUMENT", code("network_status", JSONObject().put("host", "evil.example")))
        assertEquals(0, data.tests)
    }

    @Test fun notFoundMobileBusyAndReadOnly() {
        assertEquals("NOT_FOUND", code("network_speed_result", JSONObject().put("id", 99)))
        assertEquals("UNKNOWN_TOOL", code("network_ping_host"))
        data.around = emptyList()
        assertEquals("NOT_FOUND", code("network_channel_health"))
        data.around = Nets.around
        assertEquals("READ_ONLY", code("network_speed_test", JSONObject(), reader))
        data.now = Nets.mobile
        assertEquals("ON_MOBILE_DATA", code("network_speed_test"))
        // Where data may cost money the AI's word is not enough (1.0.1 believed «allow_mobile»): the person says yes in Redes.
        for (s in listOf(Nets.mobile, Nets.wifi.copy(metered = true))) {
            data.now = s; val asked = ok("network_speed_test", JSONObject().put("allow_mobile", true))
            assertTrue(asked.getBoolean("needs_confirmation")); assertFalse(asked.getBoolean("done")); assertFalse(asked.has("test"))
        }
        assertEquals(2, data.asks); assertEquals(0, data.tests)
        data.answer = Asked.TOO_MANY; assertEquals("TOO_MANY", code("network_speed_test")); data.answer = Asked.SILENT; assertEquals("NOTIFICATIONS_OFF", code("network_speed_test"))
        data.now = Nets.wifi; ok("network_speed_test"); data.busy = true
        assertEquals("BUSY", code("network_speed_test"))
        data.now = Status(Link.NONE)
        assertEquals("NO_CONNECTION", code("network_speed_test"))
        assertEquals(1, data.tests)
    }

    /** «Señal» and «Latencia»: good calls, bad arguments, not found, read-only and busy; no hardware addresses go out. */
    @Test fun signalAndLatency() {
        val s = ok("network_signal", JSONObject().put("minutes", 1))
        assertEquals(-52, s.getInt("signal_dbm")); assertEquals("2,4 GHz (20 MHz)", s.getString("band_label")); assertEquals(144, s.getJSONObject("link_mbps").getInt("down"))
        assertEquals(1, s.getJSONArray("readings").length()); assertEquals(2, s.getJSONArray("readings").getJSONObject(0).getInt("seconds_ago"))
        assertEquals(3, ok("network_signal").getJSONArray("readings").length())
        val roam = s.getJSONArray("roaming").getJSONObject(0)
        assertEquals(36, roam.getInt("from_channel")); assertEquals(-52, roam.getInt("after_dbm"))
        assertFalse(s.toString().contains("aa:bb:cc"))                                           // no BSSID at all, not even yours
        val l = ok("network_latency")
        assertEquals(3.0, l.getJSONObject("router").getDouble("average_ms"), 0.0); assertEquals(50, l.getJSONObject("router").getInt("loss_percent"))
        assertEquals("speed.cloudflare.com", l.getJSONObject("internet").getString("host")); assertEquals("192.168.1.1", l.getJSONObject("router").getString("address"))
        val typed = l.getJSONArray("hosts").getJSONObject(0)                                       // the hosts the user added, only read
        assertEquals("x.com", typed.getString("host")); assertEquals("172.66.0.227", typed.getString("address")); assertEquals(60.0, typed.getDouble("average_ms"), 0.0)
        val t = ok("network_latency_test", JSONObject().put("count", 4))
        assertEquals(4, t.getJSONObject("router").getInt("readings")); assertEquals(25, t.getJSONObject("internet").getInt("loss_percent"))
        assertEquals("192.168.1.1", t.getJSONObject("dns").getString("server")); assertEquals(4.0, t.getJSONObject("dns").getDouble("average_ms"), 0.0)
        assertEquals(4, data.latencyRounds)

        assertEquals("BAD_ARGUMENT", code("network_signal", JSONObject().put("minutes", 0)))
        assertEquals("BAD_ARGUMENT", code("network_signal", JSONObject().put("minutes", "5")))
        assertEquals("BAD_ARGUMENT", code("network_latency", JSONObject().put("host", "8.8.8.8")))     // no host to choose, ever
        assertEquals("BAD_ARGUMENT", code("network_latency_test", JSONObject().put("count", 50)))
        assertEquals("BAD_ARGUMENT", code("network_latency_test", JSONObject().put("host", "google.com")))
        assertEquals("READ_ONLY", code("network_latency_test", JSONObject(), reader))
        assertEquals(4, data.latencyRounds)

        data.pings = emptyList()
        assertEquals("NOT_FOUND", code("network_latency"))
        data.now = Nets.mobile
        assertEquals("NOT_FOUND", code("network_signal"))
        data.busy = true
        assertEquals("BUSY", code("network_latency_test"))
        data.now = Status(Link.NONE)
        assertEquals("NO_CONNECTION", code("network_latency_test"))
    }

    /** «Movimiento (beta)»: only read, only while the person runs it; a still room, then someone walking by. */
    @Test fun motionSensor() {
        assertEquals("NOT_FOUND", code("network_motion"))
        val sensor = com.zirakusa.redes.data.PresenceSensor()
        var t = 1_700_000_200_000
        repeat(30) { sensor.feed(com.zirakusa.redes.data.Rssi(t, -55 - it % 2)); t += 500 }            // 15 s calm: learned
        data.motion = MotionNow(true, sensor.reading, sensor.events)
        val calm = tool("network_motion", JSONObject(), reader).getJSONObject("structuredContent")
        assertEquals("still", calm.getString("state")); assertEquals(0, calm.getJSONArray("moments").length())
        listOf(-55, -63, -50, -66, -52, -64, -49, -61).forEach { sensor.feed(com.zirakusa.redes.data.Rssi(t, it)); t += 500 }
        data.motion = MotionNow(true, sensor.reading, sensor.events)
        val moving = ok("network_motion", JSONObject().put("limit", 3))
        assertEquals("motion", moving.getString("state")); assertEquals(100, moving.getInt("motion_level"))
        assertTrue(moving.getJSONArray("moments").getJSONObject(0).getBoolean("ongoing"))
        assertTrue(moving.getString("note").contains("not who or what"))
        assertEquals("BAD_ARGUMENT", code("network_motion", JSONObject().put("limit", 50)))
        assertEquals("BAD_ARGUMENT", code("network_motion", JSONObject().put("target", "kitchen")))
        data.motion = MotionNow(false, sensor.reading, sensor.events)                                    // stopped: the moments stay
        assertEquals("stopped", ok("network_motion").getString("state"))
    }

    private val NEW = listOf("network_devices", "network_device_detail", "network_lan_speed", "network_ap_compare", "network_dns", "network_notices")

    /** «Descubrir»: only the user's last search and checks are read; never an address, and no tool starts a search. */
    @Test fun devicesAreReadNeverSearched() {
        assertEquals("NOT_FOUND", code("network_devices"))
        assertEquals("NOT_FOUND", code("network_device_detail", JSONObject().put("id", 1)))
        val printer = com.zirakusa.redes.data.Device("192.168.1.40", com.zirakusa.redes.data.Role.OTHER, "Impresora Sala", com.zirakusa.redes.data.DeviceKind.PRINTER,
            listOf(com.zirakusa.redes.data.LanHint("192.168.1.40", com.zirakusa.redes.data.Source.MDNS, "Impresora Sala", com.zirakusa.redes.data.DeviceKind.PRINTER, "_ipp._tcp :631")))
        data.lanMem.found(listOf(com.zirakusa.redes.data.Device("192.168.1.1", com.zirakusa.redes.data.Role.GATEWAY, kind = com.zirakusa.redes.data.DeviceKind.ROUTER), printer), 1_700_000_100_000)
        data.lanMem.update("192.168.1.40") { it.copy(ports = com.zirakusa.redes.data.PortReport(1_700_000_200_000, listOf(80, 631), 2, 23),
            ping = com.zirakusa.redes.data.LatencyStats.of(listOf(Ping(1, 4.0), Ping(2, null))), pingAt = 1_700_000_150_000) }
        val all = ok("network_devices", JSONObject().put("limit", 5))
        assertEquals(2, all.getInt("total")); assertEquals("router", all.getJSONArray("devices").getJSONObject(0).getString("kind"))
        val p = all.getJSONArray("devices").getJSONObject(1)
        assertEquals(2, p.getInt("id")); assertEquals("printer", p.getString("kind")); assertEquals("[\"mdns\"]", p.getJSONArray("sources").toString())
        assertEquals("ipp", p.getJSONObject("ports").getJSONArray("open").getJSONObject(1).getString("service"))
        assertEquals(50, p.getJSONObject("ping").getInt("loss_percent"))
        assertFalse(all.toString().contains("192.168."))                                             // never an address
        val d = ok("network_device_detail", JSONObject().put("id", 2)).getJSONObject("device")
        assertEquals("_ipp._tcp :631", d.getJSONArray("said").getJSONObject(0).getString("detail"))
        assertFalse(d.toString().contains("192.168."))
        assertEquals("NOT_FOUND", code("network_device_detail", JSONObject().put("id", 3)))
        assertEquals("BAD_ARGUMENT", code("network_device_detail", JSONObject().put("id", "192.168.1.40")))
        assertEquals("BAD_ARGUMENT", code("network_devices", JSONObject().put("subnet", "10.0.0.0/8")))  // no target can be passed
        assertEquals("BAD_ARGUMENT", code("network_devices", JSONObject().put("limit", 0)))
        assertEquals(2, tool("network_devices", JSONObject(), reader).getJSONObject("structuredContent").getInt("total"))
    }

    @Test fun lanSpeedApCompareDnsAndNotices() {
        assertEquals("NOT_FOUND", code("network_lan_speed"))
        data.lanRuns = listOf(com.zirakusa.redes.data.LanResult(1_700_000_000_000, "Redes Teléfono de prueba", 312.0, 288.0, 3.2, 0.5, "192.168.1.30"),
            com.zirakusa.redes.data.LanResult(1_699_000_000_000, com.zirakusa.redes.data.Peer.TYPED, 90.0, 80.0, 4.0, 1.0, "192.168.1.31"))
        val l = ok("network_lan_speed", JSONObject().put("limit", 1))
        assertEquals(312.0, l.getJSONArray("tests").getJSONObject(0).getDouble("download_mbps"), 0.0); assertEquals("Redes Teléfono de prueba", l.getJSONArray("tests").getJSONObject(0).getString("peer"))
        val typed = ok("network_lan_speed").getJSONArray("tests").getJSONObject(1)                // a typed phone: a label, its address apart
        assertEquals("IP escrita", typed.getString("peer")); assertEquals("192.168.1.31", typed.getString("address"))
        assertEquals("BAD_ARGUMENT", code("network_lan_speed", JSONObject().put("peer", "192.168.1.30:4000")))     // the AI never picks a phone
        for (arg in listOf("open", "listen", "port")) assertEquals("BAD_ARGUMENT", code("network_lan_speed", JSONObject().put(arg, true)))   // nor opens this one's port

        data.around = Nets.around + com.zirakusa.redes.data.AccessPoint("Casa", "aa:bb:cc:00:00:09", 5180, -45, com.zirakusa.redes.data.Security.WPA2, 80, 5210)
        val c = ok("network_ap_compare")
        assertEquals("Casa", c.getString("network")); assertEquals(2, c.getJSONArray("access_points").length())
        val first = c.getJSONArray("access_points").getJSONObject(0)
        assertEquals("5", first.getString("band")); assertTrue(first.getBoolean("best")); assertFalse(first.getBoolean("connected"))
        assertTrue(c.getString("advice").contains("7 dB"))
        assertFalse(c.toString().contains("aa:bb:cc"))                                                   // no hardware addresses
        assertEquals(1, ok("network_ap_compare", JSONObject().put("name", "Tienda")).getJSONArray("access_points").length())
        assertEquals("NOT_FOUND", code("network_ap_compare", JSONObject().put("name", "Nadie")))
        assertEquals("BAD_ARGUMENT", code("network_ap_compare", JSONObject().put("name", 5)))
        data.around = Nets.around

        assertEquals("NOT_FOUND", code("network_dns"))
        data.dns = listOf(Ping(1, 4.0), Ping(2, 6.0), Ping(3, null), Ping(4, 5.0))
        val d = ok("network_dns")
        assertEquals("192.168.1.1", d.getString("server")); assertEquals(25, d.getInt("loss_percent")); assertEquals(5.0, d.getDouble("average_ms"), 0.0)
        assertEquals("BAD_ARGUMENT", code("network_dns", JSONObject().put("server", "8.8.8.8")))

        assertFalse(ok("network_notices").getBoolean("enabled"))
        data.noticesOn = true
        data.noticeList = listOf(com.zirakusa.redes.data.Notice(1_700_000_000_000, com.zirakusa.redes.data.NoticeKind.ROAMED, "Casa", 6, 36))
        val n = ok("network_notices", JSONObject().put("limit", 5))
        assertTrue(n.getBoolean("enabled")); assertEquals("access_point_changed", n.getJSONArray("notices").getJSONObject(0).getString("kind"))
        assertEquals(36, n.getJSONArray("notices").getJSONObject(0).getInt("to_channel"))
        assertEquals("BAD_ARGUMENT", code("network_notices", JSONObject().put("limit", 21)))
    }

    @Test fun wrongAndPausedTokensAreRefused() = runBlocking {
        val body = """{"jsonrpc":"2.0","id":1,"method":"tools/list"}"""
        assertEquals(401, handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer wrong_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"), emptyMap(), body).status)
        assertEquals(401, handler.handle("POST", "/mcp", mapOf("Authorization" to "Bearer red_wrong"), emptyMap(), body).status)
        assertEquals(401, handler.handle("POST", "/mcp", emptyMap(), emptyMap(), body).status)
        assertEquals(200, handler.handle("POST", "/mcp", emptyMap(), mapOf("token" to reader.secret), body).status)
        assertTrue(Token.secret().startsWith("red_"))
    }

    /** Arka runs the tools through the signed IPC door (`familia` › hub): only Arka, only with the switch on, no public link. */
    @Test fun arkaRunsToolsOverIpc() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        com.zirakusa.redes.mcp.McpMode.load(app)
        val list = JSONObject(com.zirakusa.redes.mcp.McpMode.local("""{"jsonrpc":"2.0","id":1,"method":"tools/list"}""")!!)
        assertTrue(list.getJSONObject("result").getJSONArray("tools").length() > 0)
        com.zirakusa.familia.hub.HubIpc.load(app)
        fun ask(method: String, arka: Boolean = true) = com.zirakusa.familia.hub.HubIpc.answer(method,
            android.os.Bundle().apply { putString("request", """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""") }, arka, "com.zirakusa.gatewayhub", run = { com.zirakusa.redes.mcp.McpMode.local(it) })
        com.zirakusa.familia.hub.HubIpc.enable(false)
        assertEquals("NOT_SAME_DEVELOPER", ask("tool", arka = false).getString("error"))
        assertEquals("IPC_OFF", ask("tool").getString("error"))
        com.zirakusa.familia.hub.HubIpc.enable(true)
        // Without a signed session nothing runs, not even with the switch on (1.0.0 let the first ones through).
        assertEquals("NO_SESSION", ask("tool").getString("error"))
        val key = ByteArray(32) { 9 }
        val hub = com.zirakusa.familia.hub.HubIpc
        fun send(method: String, extras: android.os.Bundle) = hub.answer(method, extras, true, "com.zirakusa.gatewayhub", run = { com.zirakusa.redes.mcp.McpMode.local(it) })
        send("handshake", android.os.Bundle().apply { putString("key", com.zirakusa.familia.hub.HubSession.encode(key)) })
        assertEquals("BAD_NONCE", ask("tool").getString("error"))
        val request = """{"jsonrpc":"2.0","id":2,"method":"tools/list"}"""
        fun signed(n: Int, at: Long, body: String = request, sent: String = body) = android.os.Bundle().apply {
            val nonce = com.zirakusa.familia.hub.HubSession.encode(ByteArray(16) { n.toByte() })
            putString("request", sent); putString("nonce", nonce); putLong("at", at)
            putString("mac", com.zirakusa.familia.hub.HubSession.run { encode(hmac(key, request(nonce, at, body))) })
        }
        val now = System.currentTimeMillis()
        assertEquals(2, JSONObject(send("tool", signed(1, now)).getString("response")!!).getInt("id"))
        assertEquals("REPLAY", send("tool", signed(1, now)).getString("error"))
        assertEquals("STALE", send("tool", signed(2, now - 120_000)).getString("error"))
        assertEquals("BAD_MAC", send("tool", signed(3, now, sent = request.replace("list", "call"))).getString("error"))
        // Off, Arka can only ask: a notification, never the switch.
        hub.enable(false)
        assertEquals("NEEDS_PERSON", send("connect", android.os.Bundle()).getString("error")); assertFalse(hub.enabled)
    }
}
