package com.zirakusa.redes.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream

/** What a connection asks for in its first line; a test goes in this order (one PING, some DOWN at once, some UP at once). */
enum class PeerMode { PING, DOWN, UP }

/**
 * «Velocidad › Entre dispositivos»: Redes' own small protocol between two phones of the same local network. The client
 * opens a connection and sends one line: «REDES/1 PING» (then each «PING» line gets «PONG»), «REDES/1 DOWN» (the
 * server sends filler until the client closes, at most [MAX_BYTES]) or «REDES/1 UP» (the client sends filler, the
 * server reads and drops it). No file, no command, nothing else is ever read or run.
 */
object PeerProtocol {
    const val HELLO = "REDES/1"
    const val MAX_BYTES = 2L shl 30
    /** No connection streams or swallows filler for longer than this, whatever the other side does. */
    const val MAX_MS = 15_000L
    const val BLOCK = 64 * 1024
    private const val MAX_LINE = 32

    /** One line of at most [MAX_LINE] ASCII characters, or null (closed, too long or not text). */
    fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (c !in 0x20..0x7E && c != '\r'.code || sb.length >= MAX_LINE) return null
            sb.append(c.toChar())
        }
    }

    /**
     * The listening side of one connection (blocking; the app runs it on its own thread and closes the socket after).
     * [allow] decides, once the first line is right, whether this phone may go on ([PeerWindow.hello]).
     */
    fun serve(input: InputStream, output: OutputStream, allow: (PeerMode) -> Boolean = { true }, clock: () -> Long = System::currentTimeMillis) {
        val end = clock() + MAX_MS
        val line = readLine(input)
        val mode = PeerMode.entries.firstOrNull { line == "$HELLO $it" } ?: return
        if (!allow(mode)) return
        when (mode) {
            PeerMode.PING -> {
                output.write("PONG\n".toByteArray()); output.flush()
                while (clock() < end && readLine(input) == "PING") { output.write("PONG\n".toByteArray()); output.flush() }
            }
            PeerMode.DOWN -> {
                val block = ByteArray(BLOCK)
                var sent = 0L
                while (sent < MAX_BYTES && clock() < end) { output.write(block); sent += BLOCK }
            }
            PeerMode.UP -> {
                val block = ByteArray(BLOCK)
                var got = 0L
                while (got < MAX_BYTES && clock() < end) { val n = input.read(block); if (n < 0) break; got += n }
            }
        }
    }
}

/** A connection to the other phone: its two streams, closed together. */
class PeerLink(val input: InputStream, val output: OutputStream, private val onClose: () -> Unit) : Closeable {
    override fun close() { runCatching { onClose() } }
}

/** Opens a new connection to the chosen phone (the app: a TCP socket to an address of the /24; tests: pipes to [PeerProtocol.serve]). */
fun interface PeerDial { fun open(): PeerLink }

/** The other phone found with mDNS ([Mdns.REDES]) or typed: its name, address and port. */
data class Peer(val name: String, val ip: String, val port: Int) {
    companion object {
        /** The name of a phone typed by its address («IP escrita»); its address goes apart, as hosts do. */
        const val TYPED = "IP escrita"
        /**
         * «192.168.1.30:41234» typed by the person, only when that address is on the phone's own /24 ([own]); null else.
         */
        fun typed(text: String, own: String): Peer? {
            val t = text.trim()
            val ip = t.substringBefore(':'); val port = t.substringAfter(':', "").toIntOrNull() ?: return null
            if (port !in 1024..65535 || !Lan.sameNet(ip, own) || ip == own) return null
            return Peer(TYPED, ip, port)
        }
    }
}

/** Only phones of the same /24 may connect to the listening side (and only while the person has its port open, [PeerWindow]). */
object PeerGuard {
    fun accept(remote: String, own: String) = Lan.sameNet(remote, own) && remote != own
}

/** A finished test between two phones. */
data class LanResult(val at: Long, val peer: String, val down: Double, val up: Double, val ping: Double, val jitter: Double, val address: String = "") {
    fun json(): JSONObject = JSONObject().put("at", at).put("peer", peer).put("down", down).put("up", up).put("ping", ping).put("jitter", jitter).put("ip", address)
    companion object {
        fun from(o: JSONObject) = LanResult(o.getLong("at"), o.optString("peer"), o.getDouble("down"), o.getDouble("up"), o.getDouble("ping"), o.getDouble("jitter"), o.optString("ip"))
    }
}

/** The tests between phones, newest first, at most [MAX], in the app's preferences (out of backups). */
class LanHistory(private val kv: KeyValues) {
    fun list(): List<LanResult> = runCatching {
        val a = JSONArray(kv.get(KEY) ?: "[]"); (0 until a.length()).map { LanResult.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    fun add(r: LanResult): LanResult { kv.put(KEY, JSONArray((listOf(r) + list()).take(MAX).map { it.json() }).toString()); return r }
    fun clear() = kv.put(KEY, null)
    companion object { const val MAX = 50; private const val KEY = "lan_history" }
}

/**
 * The test against the other phone: [pings] round trips, then [streams] downloads at once for [ms], then the same
 * for uploads. Each connection is closed when its time is up. [progress] gets the phase, the speed so far and 0–1.
 * Both phones on the same access point: each byte crosses the air twice, so expect about half of one hop.
 */
class LanSpeedTest(private val dial: PeerDial, private val ms: Long = 5_000, private val streams: Int = 2, private val pings: Int = 6,
    private val clock: () -> Long = System::currentTimeMillis) {

    suspend fun run(peer: String, address: String = "", progress: (Phase, Double, Float) -> Unit = { _, _, _ -> }): LanResult = withContext(Dispatchers.IO) {
        progress(Phase.PING, 0.0, 0f)
        val times = ArrayList<Double>()
        dial.open().use { link ->
            link.output.write("${PeerProtocol.HELLO} PING\n".toByteArray()); link.output.flush()
            check(PeerProtocol.readLine(link.input) == "PONG") { "Not Redes" }
            repeat(pings) { i ->
                val t = System.nanoTime()
                link.output.write("PING\n".toByteArray()); link.output.flush()
                check(PeerProtocol.readLine(link.input) == "PONG")
                times += (System.nanoTime() - t) / 1_000_000.0
                progress(Phase.PING, times.last(), (i + 1f) / (pings + 1))
            }
        }
        val ping = SpeedMath.median(times)
        progress(Phase.PING, ping, 1f)
        val down = transfer(Phase.DOWNLOAD, progress) { link, note ->
            link.output.write("${PeerProtocol.HELLO} DOWN\n".toByteArray()); link.output.flush()
            val block = ByteArray(PeerProtocol.BLOCK)
            note { link.input.read(block) }
        }
        val up = transfer(Phase.UPLOAD, progress) { link, note ->
            link.output.write("${PeerProtocol.HELLO} UP\n".toByteArray())
            val block = ByteArray(PeerProtocol.BLOCK)
            note { link.output.write(block); block.size }
        }
        check(down > 0 || up > 0) { "No data moved" }
        progress(Phase.DONE, down, 1f)
        LanResult(clock(), peer, SpeedMath.round(down), SpeedMath.round(up), Math.round(ping * 10) / 10.0, Math.round(SpeedMath.jitter(times) * 10) / 10.0, address)
    }

    /** [streams] connections at once, each moving blocks with [one] until [ms] passed; the speed without the first second. */
    private suspend fun transfer(phase: Phase, progress: (Phase, Double, Float) -> Unit,
        one: (PeerLink, (() -> Int) -> Unit) -> Unit): Double = coroutineScope {
        val start = clock()
        val events = ArrayList<Pair<Long, Int>>()
        var shown = start
        List(streams) {
            async(Dispatchers.IO) {
                runCatching {
                    dial.open().use { link ->
                        one(link) { step ->
                            while (clock() - start < ms) {
                                val n = step(); if (n < 0) break
                                val now = clock()
                                synchronized(events) {
                                    events += (now - start) to n
                                    if (now - shown >= 250) { shown = now; progress(phase, SpeedMath.throughput(events.toList()), ((now - start).toFloat() / ms).coerceIn(0f, 1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }.awaitAll()
        SpeedMath.throughput(synchronized(events) { events.toList() })
    }
}
