package com.zirakusa.redes.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** A well-known TCP service: its port and short name («http», «ipp»…). */
data class Service(val port: Int, val name: String)

/**
 * «Puertos comunes»: the small fixed list a device page checks. Never a range, never every port: only these, so it can
 * say what a device offers (a printer, a camera's video, a shared folder) without sweeping it.
 */
object CommonPorts {
    val list = listOf(
        Service(21, "ftp"), Service(22, "ssh"), Service(23, "telnet"), Service(53, "dns"), Service(80, "http"),
        Service(139, "netbios"), Service(443, "https"), Service(445, "smb"), Service(515, "lpd"), Service(548, "afp"),
        Service(554, "rtsp"), Service(631, "ipp"), Service(1883, "mqtt"), Service(3389, "rdp"), Service(5000, "upnp"),
        Service(5900, "vnc"), Service(7000, "airplay"), Service(8008, "cast"), Service(8009, "cast"), Service(8080, "http-alt"),
        Service(8443, "https-alt"), Service(9100, "jetdirect"), Service(62078, "iphone-sync"),
    )
    fun name(port: Int) = list.firstOrNull { it.port == port }?.name ?: "?"
}

/** Knocks one TCP port of a device of the local network: true open, false closed, null no answer. Tests give a fake. */
fun interface PortProbe { suspend fun knock(ip: String, port: Int): Boolean? }

/** One ping to a device of the local network: ms, or null when lost. */
fun interface DevicePinger { suspend fun ping(ip: String): Double? }

/** What a port check found: when, the ports open (in order) and how many gave no answer at all. */
data class PortReport(val at: Long, val open: List<Int>, val silent: Int, val checked: Int)

/** Why a device check did not run. */
enum class CheckRefusal { NOT_LOCAL, TOO_SOON, BUSY }
class CheckRefused(val why: CheckRefusal, val waitMs: Long = 0) : Exception(why.name)

/**
 * «Ficha del dispositivo»: a ping and a check of [CommonPorts], only for a device of the phone's own /24 ([Lan.sameNet]),
 * only when the person taps, one check at a time, at most [PARALLEL] knocks at once with a pause between them, and the
 * same device not again before [COOLDOWN_MS]. No brute force, no passwords: a TCP knock that sends no data.
 */
class DeviceCheck(private val clock: () -> Long = System::currentTimeMillis) {
    private val last = HashMap<String, Long>()
    @Volatile var running = false; private set

    /** ms to wait before [ip] can be checked again (0: now). */
    @Synchronized fun waitFor(ip: String): Long = last[ip]?.let { (it + COOLDOWN_MS - clock()).coerceAtLeast(0) } ?: 0

    @Synchronized private fun take(ip: String, own: String, cooldown: Boolean) {
        if (!Lan.sameNet(ip, own)) throw CheckRefused(CheckRefusal.NOT_LOCAL)
        if (running) throw CheckRefused(CheckRefusal.BUSY)
        val wait = if (cooldown) waitFor(ip) else 0
        if (wait > 0) throw CheckRefused(CheckRefusal.TOO_SOON, wait)
        running = true
    }

    @Synchronized private fun done(ip: String) { last[ip] = clock(); running = false }

    /** [CommonPorts] of [ip]; [each] says how many are done. */
    suspend fun ports(ip: String, own: String, probe: PortProbe, gapMs: Long = GAP_MS, each: (Int) -> Unit = {}): PortReport {
        take(ip, own, cooldown = true)
        try {
            val gate = Semaphore(PARALLEL)
            var done = 0
            val answers = coroutineScope {
                CommonPorts.list.map { s ->
                    async {
                        gate.withPermit {
                            val a = probe.knock(ip, s.port)
                            delay(gapMs)
                            synchronized(this@DeviceCheck) { done++; each(done) }
                            s.port to a
                        }
                    }
                }.awaitAll()
            }
            return PortReport(clock(), answers.filter { it.second == true }.map { it.first }.sorted(), answers.count { it.second == null }, answers.size)
        } finally { done(ip) }
    }

    /** [count] pings to [ip], one every [gapMs]; [each] gets every reading as it comes. */
    suspend fun ping(ip: String, own: String, pinger: DevicePinger, count: Int = PINGS, gapMs: Long = 500, each: (Ping) -> Unit = {}): LatencyStats {
        take(ip, own, cooldown = false) // ten pings half a second apart are their own limit
        try {
            val all = ArrayList<Ping>()
            repeat(count) { i ->
                if (i > 0) delay(gapMs)
                val p = Ping(clock(), pinger.ping(ip)); all += p; each(p)
            }
            return LatencyStats.of(all)
        } finally { synchronized(this) { running = false } }
    }

    companion object {
        const val PARALLEL = 4
        const val GAP_MS = 60L
        const val COOLDOWN_MS = 30_000L
        const val PINGS = 10
    }
}
