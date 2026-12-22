package com.zirakusa.redes

import com.zirakusa.redes.data.CheckRefusal
import com.zirakusa.redes.data.CheckRefused
import com.zirakusa.redes.data.CommonPorts
import com.zirakusa.redes.data.Device
import com.zirakusa.redes.data.DeviceCheck
import com.zirakusa.redes.data.DeviceKind
import com.zirakusa.redes.data.Devices
import com.zirakusa.redes.data.KindGuess
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.LanHint
import com.zirakusa.redes.data.LanMemory
import com.zirakusa.redes.data.LanVoices
import com.zirakusa.redes.data.Mdns
import com.zirakusa.redes.data.NetBios
import com.zirakusa.redes.data.Reach
import com.zirakusa.redes.data.Role
import com.zirakusa.redes.data.Snmp
import com.zirakusa.redes.data.Source
import com.zirakusa.redes.data.Ssdp
import com.zirakusa.redes.data.UpnpInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.math.BigInteger

/** «Descubrir»: the phone's own /24, the device page's checks and their limits, and mDNS, SSDP/UPnP, NetBIOS and SNMP. */
class LanTest {
    @Test fun onlyTheOwnSlash24() {
        assertTrue(Lan.sameNet("192.168.1.40", "192.168.1.23"))
        assertFalse(Lan.sameNet("192.168.2.40", "192.168.1.23"))     // another network
        assertFalse(Lan.sameNet("192.168.1.255", "192.168.1.23"))    // broadcast
        assertFalse(Lan.sameNet("192.168.1.0", "192.168.1.23"))
        assertFalse(Lan.sameNet("8.8.8.8", "8.8.8.1"))               // public: never
        assertFalse(Lan.sameNet("printer.local", "192.168.1.23"))    // names are never looked up
        assertEquals("192.168.1.23", Lan.own(Nets.wifi))
        assertNull(Lan.own(Nets.mobile.copy(addresses = listOf("100.64.1.2"))))
    }

    @Test fun portsAreAShortFixedList() {
        assertTrue(CommonPorts.list.size in 15..30)
        assertEquals(CommonPorts.list.size, CommonPorts.list.map { it.port }.distinct().size)
        assertEquals("ipp", CommonPorts.name(631)); assertEquals("?", CommonPorts.name(12345))
    }

    @Test fun portCheckFindsTheOpenOnesFewAtATime() = runBlocking {
        var t = 1_000L
        val check = DeviceCheck { t }
        var flying = 0; var most = 0; val asked = ArrayList<Int>()
        val r = check.ports("192.168.1.40", "192.168.1.23", { _, port ->
            synchronized(asked) { asked += port; flying++; most = maxOf(most, flying) }
            kotlinx.coroutines.delay(5)
            synchronized(asked) { flying-- }
            when (port) { 80, 631 -> true; 22 -> null; else -> false }
        }, gapMs = 0)
        assertEquals(listOf(80, 631), r.open)
        assertEquals(1, r.silent); assertEquals(CommonPorts.list.size, r.checked)
        assertEquals(CommonPorts.list.map { it.port }.sorted(), asked.sorted())  // only the list, each once
        assertTrue(most <= DeviceCheck.PARALLEL)
        // The same device again too soon: refused, with the time to wait.
        val again = runCatching { check.ports("192.168.1.40", "192.168.1.23", { _, _ -> true }, gapMs = 0) }.exceptionOrNull() as CheckRefused
        assertEquals(CheckRefusal.TOO_SOON, again.why); assertEquals(DeviceCheck.COOLDOWN_MS, again.waitMs)
        t += DeviceCheck.COOLDOWN_MS
        assertEquals(CommonPorts.list.size, check.ports("192.168.1.40", "192.168.1.23", { _, _ -> true }, gapMs = 0).open.size)
    }

    @Test fun nothingOutsideTheNetworkIsChecked() = runBlocking {
        val check = DeviceCheck { 0L }
        for (ip in listOf("8.8.8.8", "192.168.7.1", "10.0.0.5", "example.com")) {
            try { check.ports(ip, "192.168.1.23", { _, _ -> fail("knocked $ip"); null }); fail() } catch (e: CheckRefused) { assertEquals(CheckRefusal.NOT_LOCAL, e.why) }
            try { check.ping(ip, "192.168.1.23", { fail("pinged $ip"); null }); fail() } catch (e: CheckRefused) { assertEquals(CheckRefusal.NOT_LOCAL, e.why) }
        }
    }

    @Test fun pingGivesAverageAndLoss() = runBlocking {
        var n = 0
        val seen = ArrayList<Double?>()
        val s = DeviceCheck { 0L }.ping("192.168.1.1", "192.168.1.23", { n++; if (n % 5 == 0) null else 4.0 }, count = 10, gapMs = 0) { seen += it.ms }
        assertEquals(10, s.count); assertEquals(20, s.lossPercent); assertEquals(4.0, s.average!!, 0.01); assertEquals(10, seen.size)
    }

    @Test fun mdnsTypesSayTheKind() {
        assertEquals("_ipp._tcp", Mdns.type("_ipp._tcp.")); assertEquals("_ipp._tcp", Mdns.type("_ipp._tcp.local."))
        assertEquals(DeviceKind.PRINTER, Mdns.kind("_ipp._tcp.")); assertEquals(DeviceKind.TV, Mdns.kind("_googlecast._tcp"))
        assertNull(Mdns.kind("_whatever._tcp"))
        val h = Mdns.hint("192.168.1.50", "_ipp._tcp.", "HP LaserJet\u0007", 631)
        assertEquals("HP LaserJet", h.name); assertEquals("_ipp._tcp :631", h.detail); assertEquals(Source.MDNS, h.source)
    }

    @Test fun ssdpAnswersAndSafeDescriptions() {
        val h = Ssdp.headers("HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=1800\r\nLocation: http://192.168.1.1:1900/igd.xml\r\nSERVER: Linux UPnP/1.0\r\n\r\n")!!
        assertEquals("http://192.168.1.1:1900/igd.xml", h["location"]); assertEquals("Linux UPnP/1.0", h["server"])
        assertNull(Ssdp.headers("NOTIFY * HTTP/1.1\r\n"))
        assertTrue(Ssdp.SEARCH.startsWith("M-SEARCH * HTTP/1.1\r\n") && "ssdp:all" in Ssdp.SEARCH && "MX: 1" in Ssdp.SEARCH)
        val own = "192.168.1.23"
        assertEquals("http://192.168.1.1/d.xml", Ssdp.safeLocation("http://192.168.1.1/d.xml", own))
        assertNull(Ssdp.safeLocation("https://192.168.1.1/d.xml", own))           // only plain http on the LAN
        assertNull(Ssdp.safeLocation("http://8.8.8.8/d.xml", own))                 // never the internet
        assertNull(Ssdp.safeLocation("http://router.local/d.xml", own))            // never a name
        assertNull(Ssdp.safeLocation("http://user@192.168.1.1/d.xml", own))
        assertNull(Ssdp.safeLocation("http://192.168.2.1/d.xml", own))             // another network
        assertNull(Ssdp.safeLocation("http://192.168.1.1:99999/d.xml", own))
        assertEquals("192.168.1.1", Ssdp.host("http://192.168.1.1:1900/igd.xml"))
    }

    @Test fun upnpDescription() {
        val xml = """<?xml version="1.0"?><root><device><deviceType>urn:schemas-upnp-org:device:InternetGatewayDevice:1</deviceType>
            <friendlyName>Router &amp; Wi‑Fi</friendlyName><manufacturer>ACME</manufacturer><modelName>AX3000</modelName></device></root>"""
        val u = UpnpInfo.parse(xml)!!
        assertEquals("Router & Wi‑Fi", u.name); assertEquals("ACME", u.maker); assertEquals("AX3000", u.model); assertEquals(DeviceKind.ROUTER, u.kind)
        assertEquals(DeviceKind.TV, UpnpInfo.parse("<deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType><friendlyName>Sala</friendlyName>")!!.kind)
        assertNull(UpnpInfo.parse("<html>nope</html>"))
    }

    @Test fun netbiosNodeStatus() {
        val q = NetBios.query(0x1234)
        assertEquals(50, q.size)
        assertEquals(0x12, q[0].toInt()); assertEquals(0x34, q[1].toInt()); assertEquals(0x20, q[12].toInt())
        assertEquals('C'.code, q[13].toInt()); assertEquals('K'.code, q[14].toInt())   // «*» = 0x2A → «CK»
        assertEquals(0x21, q[47].toInt())                                              // NBSTAT
        val answer = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x12, 0x34, 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 0))
            write(q, 12, 34)                                                           // the same name
            write(byteArrayOf(0, 0x21, 0, 1, 0, 0, 0, 0, 0, 0x41)); write(2)
            write("LAPTOP-ANA     ".toByteArray()); write(0); write(byteArrayOf(0x04, 0))
            write("CASA           ".toByteArray()); write(0); write(byteArrayOf(0x84.toByte(), 0))
            write(ByteArray(6))
        }.toByteArray()
        assertEquals("LAPTOP-ANA" to "CASA", NetBios.parse(answer, 0x1234))
        assertNull(NetBios.parse(answer, 0x9999))                                     // someone else's answer
        assertNull(NetBios.parse(answer.copyOf(20), 0x1234))
    }

    private fun tlv(tag: Int, body: ByteArray) = byteArrayOf(tag.toByte(), body.size.toByte()) + body
    private fun int(v: Int) = tlv(2, BigInteger.valueOf(v.toLong()).toByteArray())

    @Test fun snmpOnlyReadsTheSystemName() {
        val q = Snmp.getSysName(300)
        val oid = byteArrayOf(0x2B, 6, 1, 2, 1, 1, 5, 0)
        val expected = tlv(0x30, int(1) + tlv(4, "public".toByteArray()) + tlv(0xA0, int(300) + int(0) + int(0) +
            tlv(0x30, tlv(0x30, tlv(6, oid) + tlv(5, ByteArray(0))))))
        assertArrayEquals(expected, q)                                                 // a GET (0xA0), never a SET
        fun answer(id: Int, error: Int, value: ByteArray, o: ByteArray = oid) = tlv(0x30, int(1) + tlv(4, "public".toByteArray()) +
            tlv(0xA2, int(id) + int(error) + int(0) + tlv(0x30, tlv(0x30, tlv(6, o) + value))))
        assertEquals("nas-sala", Snmp.parse(answer(300, 0, tlv(4, "nas-sala".toByteArray())), 300))
        assertNull(Snmp.parse(answer(301, 0, tlv(4, "x".toByteArray())), 300))
        assertNull(Snmp.parse(answer(300, 2, tlv(4, "x".toByteArray())), 300))
        assertNull(Snmp.parse(answer(300, 0, tlv(0x80, ByteArray(0))), 300))          // noSuchObject
        assertNull(Snmp.parse(answer(300, 0, tlv(4, "x".toByteArray()), byteArrayOf(0x2B, 6, 1, 2, 1, 1, 1, 0)), 300))
        assertNull(Snmp.parse(byteArrayOf(0x30, 0x7F, 1), 300))
    }

    @Test fun kindsFromNames() {
        assertEquals(DeviceKind.PHONE, KindGuess.of("iPhone de Ana")); assertEquals(DeviceKind.TABLET, KindGuess.of("Galaxy Tab S9"))
        assertEquals(DeviceKind.COMPUTER, KindGuess.of("DESKTOP-4F2K")); assertEquals(DeviceKind.PRINTER, KindGuess.of("EPSON L3250"))
        assertNull(KindGuess.of("abc"))
    }

    @Test fun mergeJoinsWhatEachDeviceSaid() {
        val s = Nets.wifi
        val found = listOf(Device("192.168.1.1", Role.GATEWAY), Device("192.168.1.23", Role.ME), Device("192.168.1.40", Role.OTHER, "android-1"))
        val hints = listOf(
            LanHint("192.168.1.40", Source.NETBIOS, "SALA-PC", null, "CASA"),
            LanHint("192.168.1.40", Source.MDNS, "Impresora Sala", DeviceKind.PRINTER, "_ipp._tcp :631"),
            LanHint("192.168.1.77", Source.SSDP, "Living TV", DeviceKind.TV),     // did not answer the knock: added
            LanHint("192.168.9.9", Source.MDNS, "Ajeno", DeviceKind.TV),         // another network: dropped
            LanHint("192.168.1.1", Source.SSDP, "Router", DeviceKind.ROUTER),
        )
        val all = Devices.merge(found, hints, s)
        assertEquals(listOf("192.168.1.1", "192.168.1.23", "192.168.1.40", "192.168.1.77"), all.map { it.ip })
        val pc = all.first { it.ip == "192.168.1.40" }
        assertEquals("Impresora Sala", pc.name); assertEquals(DeviceKind.PRINTER, pc.kind); assertEquals(setOf(Source.MDNS, Source.NETBIOS), pc.sources)
        assertEquals(DeviceKind.ROUTER, all[0].kind); assertEquals(DeviceKind.PHONE, all[1].kind)
        assertEquals(DeviceKind.TV, all[3].kind); assertEquals(Role.OTHER, all[3].role)
    }

    @Test fun searchAsksEveryVoiceOnlyOnTheNetwork() = runBlocking {
        val asked = ArrayList<String>()
        val reach = object : Reach {
            override suspend fun alive(ip: String) = ip.endsWith(".40") || ip.endsWith(".41")
            override suspend fun name(ip: String) = if (ip.endsWith(".41")) "galaxy-s23" else ""
        }
        val voices = object : LanVoices {
            override suspend fun mdns(ms: Long) = listOf(LanHint("192.168.1.60", Source.MDNS, "Redes Teléfono de prueba", DeviceKind.REDES, "${Mdns.REDES} :41234"))
            override suspend fun ssdp(own: String, ms: Long) = listOf(LanHint("192.168.1.1", Source.SSDP, "Router", DeviceKind.ROUTER))
            override suspend fun netbios(ip: String): LanHint? { synchronized(asked) { asked += ip }; return if (ip.endsWith(".40")) LanHint(ip, Source.NETBIOS, "SALA-PC") else null }
            override suspend fun snmp(ip: String): LanHint? = null
        }
        var counted = 0
        val all = Devices.lookAll(Nets.wifi, reach, voices, listenMs = 1) { counted = it }
        assertEquals(254, counted)
        assertEquals(listOf("192.168.1.1", "192.168.1.40", "192.168.1.41"), asked.sorted())   // never this phone
        assertEquals(listOf("192.168.1.1", "192.168.1.23", "192.168.1.40", "192.168.1.41", "192.168.1.60"), all.map { it.ip })
        assertEquals("SALA-PC", all[2].name)
        assertEquals(DeviceKind.PHONE, all[3].kind)                                   // from its DNS name
        assertTrue(all[4].redes); assertEquals(DeviceKind.PHONE, all[4].kind)
        assertTrue(Devices.lookAll(Nets.mobile, reach, voices).isEmpty())             // only on Wi‑Fi or cable
    }

    @Test fun memoryKeepsTheChecksOfTheLastSearch() {
        val m = LanMemory()
        m.found(listOf(Device("192.168.1.40", Role.OTHER)), 5)
        m.update("192.168.1.40") { it.copy(pingAt = 9) }
        assertEquals(9L, m.note("192.168.1.40")!!.pingAt)
        m.found(listOf(Device("192.168.1.41", Role.OTHER)), 6)
        assertNull(m.note("192.168.1.40")); assertEquals(6L, m.at)
    }
}
