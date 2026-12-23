package com.zirakusa.redes

import com.zirakusa.redes.data.AccessPoint
import com.zirakusa.redes.data.ApCompare
import com.zirakusa.redes.data.ApTrack
import com.zirakusa.redes.data.ConnWatch
import com.zirakusa.redes.data.DnsPacket
import com.zirakusa.redes.data.LanHistory
import com.zirakusa.redes.data.LanResult
import com.zirakusa.redes.data.LanSpeedTest
import com.zirakusa.redes.data.LatencyLog
import com.zirakusa.redes.data.LatencyMeter
import com.zirakusa.redes.data.MapValues
import com.zirakusa.redes.data.NoticeKind
import com.zirakusa.redes.data.NoticeLog
import com.zirakusa.redes.data.Peer
import com.zirakusa.redes.data.PeerDial
import com.zirakusa.redes.data.PeerGuard
import com.zirakusa.redes.data.PeerLink
import com.zirakusa.redes.data.PeerProtocol
import com.zirakusa.redes.data.Phase
import com.zirakusa.redes.data.Pinger
import com.zirakusa.redes.data.Security
import com.zirakusa.redes.data.Settings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream

/** «Entre dispositivos» (protocol over pipes, no network), «Comparar puntos de acceso», DNS packets and connection notices. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class PeerTest {
    /** A fake other phone: every connection is a pair of pipes to [PeerProtocol.serve] on its own thread. */
    private class FakePhone : PeerDial {
        val opened = java.util.concurrent.atomic.AtomicInteger()   // two streams open at once
        override fun open(): PeerLink {
            opened.incrementAndGet()
            val toServer = PipedOutputStream(); val serverIn = PipedInputStream(toServer, 1 shl 16)
            val toClient = PipedOutputStream(); val clientIn = PipedInputStream(toClient, 1 shl 16)
            Thread { runCatching { PeerProtocol.serve(serverIn, toClient) }; runCatching { toClient.close() }; runCatching { serverIn.close() } }.apply { isDaemon = true }.start()
            return PeerLink(clientIn, toServer) { runCatching { toServer.close() }; runCatching { clientIn.close() } }
        }
    }

    @Test fun twoPhonesMeasurePingDownAndUp() = runBlocking {
        val other = FakePhone()
        val phases = HashSet<Phase>()
        val r = LanSpeedTest(other, ms = 300, streams = 2, pings = 4)
            .run("Redes Teléfono de prueba") { p, _, _ -> phases += p }
        assertTrue(r.down > 0); assertTrue(r.up > 0); assertTrue(r.ping >= 0)
        assertEquals("Redes Teléfono de prueba", r.peer)
        assertEquals(1 + 2 + 2, other.opened.get())                                 // one for the pings, two each way
        assertTrue(phases.containsAll(listOf(Phase.PING, Phase.DONE)))
    }

    @Test fun theListeningSideOnlySpeaksItsProtocol() {
        val out = ByteArrayOutputStream()
        PeerProtocol.serve(ByteArrayInputStream("GET / HTTP/1.1\r\n\r\n".toByteArray()), out)
        assertEquals(0, out.size())                                             // anything else: nothing answered
        PeerProtocol.serve(ByteArrayInputStream(("REDES/1 PING\nPING\nPING\nquit\n").toByteArray()), out)
        assertEquals("PONG\nPONG\nPONG\n", out.toString())
        assertNull(PeerProtocol.readLine(ByteArrayInputStream(ByteArray(100) { 'a'.code.toByte() })))   // too long
        assertNull(PeerProtocol.readLine(ByteArrayInputStream(byteArrayOf(0, 1, 2, '\n'.code.toByte()))))
        // UP: what comes is read and dropped, nothing is kept or answered.
        val sink = ByteArrayOutputStream()
        PeerProtocol.serve(ByteArrayInputStream("REDES/1 UP\n".toByteArray() + ByteArray(200_000)), sink)
        assertEquals(0, sink.size())
    }

    @Test fun onlyPhonesOfTheSameNetwork() {
        assertTrue(PeerGuard.accept("192.168.1.30", "192.168.1.23"))
        assertFalse(PeerGuard.accept("192.168.2.30", "192.168.1.23"))
        assertFalse(PeerGuard.accept("8.8.8.8", "192.168.1.23"))
        assertFalse(PeerGuard.accept("192.168.1.23", "192.168.1.23"))
        assertEquals(Peer(Peer.TYPED, "192.168.1.30", 41234), Peer.typed(" 192.168.1.30:41234 ", "192.168.1.23"))
        assertNull(Peer.typed("192.168.1.30", "192.168.1.23"))                 // the port is needed
        assertNull(Peer.typed("192.168.1.30:80", "192.168.1.23"))              // only high (random) ports
        assertNull(Peer.typed("1.1.1.1:41234", "192.168.1.23"))
        assertNull(Peer.typed("phone.local:41234", "192.168.1.23"))
    }

    @Test fun theListeningSideStopsAfterItsTimeCap() {
        var t = 0L
        val endless = object : java.io.OutputStream() { var n = 0L; override fun write(b: Int) { n++ }
            override fun write(b: ByteArray, off: Int, len: Int) { n += len; t += 1_000 } }      // each block «takes» 1 s
        PeerProtocol.serve(ByteArrayInputStream("REDES/1 DOWN\n".toByteArray()), endless) { t }
        assertTrue(t <= PeerProtocol.MAX_MS + 1_000); assertTrue(endless.n <= 16L * PeerProtocol.BLOCK)
    }

    @Test fun historyOfTestsBetweenPhones() {
        val h = LanHistory(MapValues())
        repeat(LanHistory.MAX + 3) { h.add(LanResult(it.toLong(), "B", 300.0, 280.0, 3.1, 0.4)) }
        assertEquals(LanHistory.MAX, h.list().size); assertEquals((LanHistory.MAX + 2).toLong(), h.list().first().at)
        h.clear(); assertTrue(h.list().isEmpty())
    }

    private val own = Nets.home.copy(bssid = "aa:bb:cc:00:00:01", dbm = -50)
    private val aps = listOf(
        AccessPoint("Casa", "aa:bb:cc:00:00:01", 2437, -58, Security.WPA2),
        AccessPoint("Casa", "aa:bb:cc:00:00:02", 5180, -49, Security.WPA2, 80, 5210),
        AccessPoint("Casa", "aa:bb:cc:00:00:03", 5745, -75, Security.WPA2),
        AccessPoint("Vecino", "11:00:00:00:00:01", 2437, -48, Security.WPA2),
        AccessPoint("", "11:00:00:00:00:02", 2462, -60, Security.WPA2),
    )

    @Test fun compareStartsWithYourNetworkInEveryBand() {
        val chosen = ApCompare.start(aps, own)
        assertEquals(listOf("aa:bb:cc:00:00:02", "aa:bb:cc:00:00:01", "aa:bb:cc:00:00:03"), chosen)
        val rows = ApCompare.rows(aps, chosen, own)
        assertEquals(-50, rows.first { it.connected }.ap.dbm)                  // the connected one with its live signal
        assertEquals("aa:bb:cc:00:00:01", rows.first { it.connected }.ap.bssid)
        assertTrue(rows.all { it.metres > 0 })
        // −49 against −50: not worth moving, the connected one stays the best.
        assertTrue(ApCompare.best(rows)!!.connected)
        val weaker = ApCompare.rows(aps, chosen, own.copy(dbm = -70))
        assertEquals("aa:bb:cc:00:00:02", ApCompare.best(weaker)!!.ap.bssid)
        assertTrue(ApCompare.same(aps, "").isEmpty())                          // hidden networks are never grouped
    }

    @Test fun compareKeepsAtMostFour() {
        var c = listOf<String>()
        listOf("A1", "a2", "a3", "a4", "a5").forEach { c = ApCompare.toggle(c, it) }
        assertEquals(listOf("a2", "a3", "a4", "a5"), c)
        assertEquals(listOf("a2", "a4", "a5"), ApCompare.toggle(c, "A3"))
        val track = ApTrack()
        val rows = ApCompare.rows(aps, listOf("aa:bb:cc:00:00:02"), own)
        track.observe(1, rows); track.observe(2, rows)
        assertEquals(2, track.of("AA:BB:CC:00:00:02").size)
        track.observe(3, emptyList()); assertTrue(track.of("aa:bb:cc:00:00:02").isEmpty())
    }

    @Test fun channelDetailAndShareText() {
        val d = com.zirakusa.redes.data.ChannelDetail.of(Nets.around, com.zirakusa.redes.data.Band.B24, 6)
        assertEquals(listOf("Vecino", "Casa"), d.on.map { it.ssid })                  // strongest first
        assertEquals(listOf("Tienda"), d.interfering.map { it.ssid })                  // channel 5 spills over 6; 11 does not
        val five = com.zirakusa.redes.data.ChannelDetail.of(Nets.crowd, com.zirakusa.redes.data.Band.B5, 36)
        assertEquals(listOf("KAPAK_RAYMI", "CHALAN_5G"), five.on.map { it.ssid })
        assertTrue(five.interfering.isEmpty())                                         // 40 MHz on 44 (5210–5250) does not reach 36
        val ch44 = com.zirakusa.redes.data.ChannelDetail.of(Nets.crowd, com.zirakusa.redes.data.Band.B5, 44)
        assertEquals(listOf("Ropita"), ch44.on.map { it.ssid }); assertEquals(listOf("KAPAK_RAYMI"), ch44.interfering.map { it.ssid })   // 80 MHz from 36 covers 44
        val r = com.zirakusa.redes.data.Result(1, 1_700_000_000_000, 92.44, 18.06, 11.0, 2.0, com.zirakusa.redes.data.Link.WIFI, "Casa", "UIO")
        val es = com.zirakusa.redes.data.ShareText.of(r, "Casa", java.time.ZoneOffset.UTC, es = true)
        assertEquals("Redes · 2023-11-14 22:13:20 · Casa\n↓ 92,4 Mbps  ↑ 18,1 Mbps\nLatencia 11 ms · fluctuación 2 ms", es)
        assertTrue(com.zirakusa.redes.data.ShareText.of(r, "", java.time.ZoneOffset.UTC, es = false).contains("Ping 11 ms"))
    }

    @Test fun routerOnlyOnTheOwnSlash24() = runBlocking {
        val asked = ArrayList<String>()
        val pinger = object : Pinger {
            override suspend fun gateway(address: String): Double? { asked += address; return 1.0 }
            override suspend fun internet() = 20.0
        }
        val meter = LatencyMeter(pinger, LatencyLog(), clock = { 5L })
        meter.once(Nets.wifi.copy(gateway = "10.0.0.1"), speedTestRunning = false, saver = false)    // private, but not the /24
        meter.once(Nets.wifi, speedTestRunning = false, saver = false)
        assertEquals(listOf("192.168.1.1"), asked)
    }

    @Test fun dnsQuestionAndAnswer() {
        val q = DnsPacket.query(0xBEEF)
        assertEquals(0xBE, q[0].toInt() and 0xFF); assertEquals(0xEF, q[1].toInt() and 0xFF)
        assertEquals(12 + "speed.cloudflare.com".length + 2 + 4, q.size)
        assertEquals(5, q[12].toInt())                                          // «speed»
        val answer = q.copyOf(); answer[2] = 0x81.toByte(); answer[3] = 0x80.toByte()
        assertTrue(DnsPacket.answers(answer, answer.size, 0xBEEF))
        assertFalse(DnsPacket.answers(q, q.size, 0xBEEF))                       // a question is not an answer
        assertFalse(DnsPacket.answers(answer, answer.size, 0x1234))
        assertEquals("192.168.1.1", DnsPacket.server(Nets.wifi))
        assertNull(DnsPacket.server(Nets.wifi.copy(dns = listOf("8.8.8.8"))))   // a DNS on the internet: never asked
        assertNull(DnsPacket.server(Nets.wifi.copy(privateDns = "dns.google")))
    }

    @Test fun latencyMeasuresTheLocalDns() = runBlocking {
        val asked = ArrayList<String>()
        val pinger = object : Pinger {
            override suspend fun gateway(address: String) = 2.0
            override suspend fun internet() = 20.0
            override suspend fun dns(server: String): Double? { asked += server; return 3.0 }
        }
        val meter = LatencyMeter(pinger, LatencyLog(), clock = { 5L })
        meter.once(Nets.wifi, speedTestRunning = false, saver = true)
        meter.once(Nets.wifi.copy(dns = listOf("1.1.1.1")), speedTestRunning = false, saver = true)
        assertEquals(listOf("192.168.1.1"), asked)
        assertEquals(3.0, meter.log.dns.list().single().ms!!, 0.0)
    }

    @Test fun noticesFollowTheConnection() {
        val w = ConnWatch()
        assertNull(w.step(Nets.home, 1))                                        // the first reading only sets the start
        assertNull(w.step(Nets.home.copy(dbm = -60), 2))
        val roam = w.step(Nets.home.copy(bssid = "aa:bb:cc:00:00:02", mhz = 5180), 3)!!
        assertEquals(NoticeKind.ROAMED, roam.kind); assertEquals(6, roam.fromChannel); assertEquals(36, roam.toChannel)
        assertEquals(NoticeKind.DISCONNECTED, w.step(null, 4)!!.kind)
        assertNull(w.step(null, 5))
        assertEquals(NoticeKind.CONNECTED, w.step(Nets.home, 6)!!.kind)
        assertEquals(NoticeKind.CONNECTED, w.step(Nets.office, 7)!!.kind)      // another network
        val log = NoticeLog(MapValues())
        repeat(NoticeLog.MAX + 2) { log.add(roam.copy(at = it.toLong())) }
        assertEquals(NoticeLog.MAX, log.list().size); assertEquals(NoticeKind.ROAMED, log.list().first().kind)
        assertFalse(Settings(MapValues()).notices)                              // off by default
    }
}
