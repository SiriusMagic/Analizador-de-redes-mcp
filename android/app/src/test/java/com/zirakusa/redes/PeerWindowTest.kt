package com.zirakusa.redes

import com.zirakusa.redes.data.LanSpeedTest
import com.zirakusa.redes.data.PeerDial
import com.zirakusa.redes.data.PeerDoor
import com.zirakusa.redes.data.PeerEnd
import com.zirakusa.redes.data.PeerLink
import com.zirakusa.redes.data.PeerMode
import com.zirakusa.redes.data.PeerProtocol
import com.zirakusa.redes.data.PeerWindow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/** When the port of «Entre dispositivos» opens and closes, with a clock of its own, and the real port on loopback. */
class PeerWindowTest {
    private var now = 1_000_000L
    private val own = "192.168.1.23"; private val other = "192.168.1.30"; private val third = "192.168.1.31"
    private fun window() = PeerWindow({ now })
    private fun open() = window().apply { enter(); assertTrue(allow(own)) }

    /** One connection of [ip] from its first line to its end, [ms] later. */
    private fun PeerWindow.run(ip: String, mode: PeerMode, ms: Long = 5_000) { val l = admit(ip)!!; assertTrue(hello(l, mode)); now += ms; ended(l) }

    @Test fun enteringNeverOpensAndATapDoes() {
        val w = window()
        assertFalse(w.allow(own))                                       // not even a tap, without its page in view
        w.enter()
        assertFalse(w.isOpen); assertNull(w.admit(other)); assertEquals(0L, w.left)
        now += 600_000; assertFalse(w.tick()); assertFalse(w.isOpen)
        assertTrue(w.allow(own)); assertTrue(w.isOpen); assertEquals(PeerWindow.LIMIT_MS, w.left)
        assertFalse(w.allow(own))                                       // already open
    }

    @Test fun closesAfterAWholeTest() {
        val w = open()
        w.run(other, PeerMode.PING, 100)
        now += 1_500; assertFalse(w.tick())                             // between phases it stays open
        val d = List(2) { w.admit(other)!! }; d.forEach { assertTrue(w.hello(it, PeerMode.DOWN)) }
        now += 5_000; d.forEach(w::ended)
        now += 1_500; assertFalse(w.tick())                             // only pings and downloads: not finished
        val u = List(2) { w.admit(other)!! }; u.forEach { assertTrue(w.hello(it, PeerMode.UP)) }
        now += 5_000; w.ended(u[0]); now += 1_500; assertFalse(w.tick()) // the other upload goes on
        w.ended(u[1]); assertFalse(w.tick())
        now += PeerWindow.SETTLE_MS; assertTrue(w.tick())
        assertFalse(w.isOpen); assertEquals(PeerEnd.DONE, w.end); assertNull(w.admit(other))
    }

    @Test fun closesAtTheLimitWithoutATest() {
        val w = open()
        now += PeerWindow.LIMIT_MS - 1; assertFalse(w.tick())
        now += 1; assertTrue(w.tick()); assertEquals(PeerEnd.LIMIT, w.end)
        // Connections that never speak the protocol do not hold it open.
        val s = open(); assertNotNull(s.admit(other)); assertFalse(s.measuring)
        now += PeerWindow.LIMIT_MS; assertTrue(s.tick()); assertEquals(PeerEnd.LIMIT, s.end)
        // Nor does a phone that only asked for a ping and went away.
        val p = open(); p.run(other, PeerMode.PING, 100)
        now += PeerWindow.LIMIT_MS; assertTrue(p.tick()); assertEquals(PeerEnd.LIMIT, p.end)
    }

    @Test fun aRunningTestPassesTheLimitButNotTheCap() {
        val w = open()
        now += PeerWindow.LIMIT_MS - 1_000
        w.run(other, PeerMode.PING, 500)
        val d = w.admit(other)!!; w.hello(d, PeerMode.DOWN); now += 5_000
        assertFalse(w.tick()); assertTrue(w.measuring); assertEquals(PeerWindow.CAP_MS - PeerWindow.LIMIT_MS - 4_500, w.left)
        w.ended(d); now += 1_000; assertFalse(w.tick())                 // between phases, past the limit
        w.run(other, PeerMode.UP); now += PeerWindow.SETTLE_MS; assertTrue(w.tick()); assertEquals(PeerEnd.DONE, w.end)
        // A phone that never finishes: the cap closes it with a connection still open.
        val c = open(); c.run(other, PeerMode.PING, 100); c.hello(c.admit(other)!!, PeerMode.DOWN)
        now += PeerWindow.CAP_MS - 101; assertFalse(c.tick())
        now += 1; assertTrue(c.tick()); assertEquals(PeerEnd.CAP, c.end); assertFalse(c.measuring)
        // One that leaves half way, past the limit: closed once the gap between phases is over.
        val g = open(); g.run(other, PeerMode.PING, 100); val h = g.admit(other)!!; g.hello(h, PeerMode.DOWN)
        now += PeerWindow.LIMIT_MS; g.ended(h); assertFalse(g.tick())
        now += PeerWindow.GAP_MS; assertTrue(g.tick()); assertEquals(PeerEnd.LIMIT, g.end)
    }

    @Test fun leavingClosesAndComingBackDoesNotOpen() {
        val w = open()
        assertTrue(w.leave()); assertFalse(w.isOpen); assertEquals(PeerEnd.LEFT, w.end)
        assertFalse(w.allow(own))                                       // out of view
        w.enter(fresh = false); assertFalse(w.isOpen); assertEquals(PeerEnd.LEFT, w.end)
        now += 10_000; assertFalse(w.tick()); assertFalse(w.isOpen); assertNull(w.admit(other))
        assertTrue(w.allow(own)); assertNull(w.end)                     // only a new tap
    }

    @Test fun onlyTheFirstPhoneThatSpeaksRedes() {
        val w = open()
        assertNull(w.admit("192.168.2.30")); assertNull(w.admit("8.8.8.8")); assertNull(w.admit(own))
        val silent = w.admit(third)!!                                   // connected first, said nothing
        val early = w.admit(third)!!; assertFalse(w.hello(early, PeerMode.DOWN)); w.ended(early)    // a test starts with a ping
        assertNull(w.peer)
        w.run(other, PeerMode.PING, 100)
        assertEquals(other, w.peer)
        assertNull(w.admit(third)); assertFalse(w.hello(silent, PeerMode.PING)); assertEquals(other, w.peer)
        val l = List(PeerWindow.MAX_LINKS) { w.admit(other)!! }; assertNull(w.admit(other))
        w.ended(l[0]); assertNotNull(w.admit(other))
        w.close(PeerEnd.PERSON); w.allow(own); assertNull(w.peer); assertNotNull(w.admit(third))    // another opening, another choice
    }

    @Test fun closingTwiceIsHarmless() {
        val w = open(); val l = w.admit(other)!!; w.hello(l, PeerMode.PING)
        assertTrue(w.close(PeerEnd.PERSON)); assertFalse(w.close(PeerEnd.LIMIT)); assertFalse(w.leave())
        assertEquals(PeerEnd.PERSON, w.end)
        // A connection of the earlier opening means nothing to the new one.
        w.enter(); w.allow(own); val n = w.admit(other)!!; w.hello(n, PeerMode.PING); w.ended(l); w.ended(l)
        assertTrue(w.measuring); assertFalse(w.hello(l, PeerMode.UP))
        assertEquals("2:00", PeerDoor(1, 120_000).clock); assertEquals("0:05", PeerDoor(1, 4_001).clock)
    }

    // ——— The real port, on loopback (127.0.0.x stands for the phones of the network) ———
    private val here = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private val closed = AtomicInteger()
    private val real = PeerWindow({ System.nanoTime() / 1_000_000 }) { remote, _ -> remote.startsWith("127.0.0.") }
    private val server = PeerServer(real, closed = { closed.incrementAndGet() })
    @After fun stop() = server.leave()

    private fun connect(port: Int, from: Int = 2) = Socket().apply {
        bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, from.toByte())), 0)); connect(InetSocketAddress(here, port), 2_000); soTimeout = 6_000
    }
    private fun Socket.say(line: String): String? { getOutputStream().write("$line\n".toByteArray()); return PeerProtocol.readLine(getInputStream()) }
    /** The other side hung up: the end of the stream or a reset, never a byte. */
    private fun Socket.isCut() = try { getInputStream().read() < 0 } catch (e: java.net.SocketTimeoutException) { throw e } catch (_: IOException) { true }
    /**
     * The port is gone: refused, for good. The kernel frees it when the thread waiting in accept() wakes, moments after
     * close(): a connection that slips in before that is hung up without a word.
     */
    private fun refused(port: Int) {
        val end = System.nanoTime() + 1_000_000_000L
        while (System.nanoTime() < end) {
            val c = try { connect(port) } catch (_: ConnectException) { break } catch (_: java.net.SocketException) { continue }   // reset while it closes
            c.use { assertTrue(it.isCut()) }
        }
        repeat(3) { assertThrows(ConnectException::class.java) { connect(port).close() } }
    }

    @Test fun afterClosingTheConnectionIsRefused() {
        assertEquals(0, server.open(here, "127.0.0.1"))                 // the page is not in view
        real.enter(); assertFalse(server.door().open)
        val port = server.open(here, "127.0.0.1")
        assertTrue(port > 0); assertEquals(port, server.door().port); assertEquals(0, server.open(here, "127.0.0.1"))
        val c = connect(port); assertEquals("PONG", c.say("REDES/1 PING"))
        server.close(PeerEnd.PERSON); server.close(PeerEnd.PERSON); server.leave()
        assertTrue(c.isCut()); refused(port)                            // the open connection is cut too
        assertEquals(1, closed.get()); assertEquals(PeerDoor(end = PeerEnd.PERSON), server.door())
        real.enter(fresh = false); refused(port); assertFalse(server.door().open)
    }

    /** The other phone runs the same client as Redes 1.0.0; a third one is cut; the port closes by itself at the end. */
    @Test fun aWholeTestOverTheRealPortClosesIt() = runBlocking {
        real.enter(); val port = server.open(here, "127.0.0.1")
        val silent = connect(port, from = 3)
        val dial = PeerDial { connect(port).let { s -> PeerLink(s.getInputStream(), s.getOutputStream()) { s.close() } } }
        dial.open().use { l -> l.output.write("REDES/1 PING\n".toByteArray()); assertEquals("PONG", PeerProtocol.readLine(l.input)) }
        assertEquals("127.0.0.2", server.door().peer)
        assertTrue(silent.isCut())
        connect(port, from = 3).use { s -> assertTrue(s.isCut()) }
        val r = LanSpeedTest(dial, ms = 1_500).run("Redes")
        assertTrue(r.down > 0); assertTrue(r.up > 0)
        val end = System.nanoTime() + 10_000_000_000L
        while (server.door().open && System.nanoTime() < end) Thread.sleep(50)
        assertEquals(PeerEnd.DONE, server.door().end); while (closed.get() == 0 && System.nanoTime() < end) Thread.sleep(10)
        refused(port); assertEquals(1, closed.get())
    }
}
