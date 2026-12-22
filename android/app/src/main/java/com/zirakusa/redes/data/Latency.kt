package com.zirakusa.redes.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * How latency is measured; the app gives a short TCP knock to the router and Cloudflare's tiny request, tests a fake.
 * Each answer is the time in ms, or null when nothing came back (lost).
 */
interface Pinger {
    /** The router of the phone's own network ([address] is always a local one, see [Lan.isLocal]). */
    suspend fun gateway(address: String): Double?
    /** «Internet»: speed.cloudflare.com. */
    suspend fun internet(): Double?
    /** A host the person typed in «Latencia de red» (never one from the AI): its address and the time of a TCP knock. */
    suspend fun host(name: String): HostAnswer = HostAnswer(null, null)
    /** The phone's DNS server ([server] is always a local one, see [DnsPacket.server]): the time of one answer. */
    suspend fun dns(server: String): Double? = null
}

/** What a typed host said: the address its name gave (null: not found) and the time (null: lost). */
data class HostAnswer(val address: String?, val ms: Double?)

/** One latency reading: when, and the time (null = lost). */
data class Ping(val at: Long, val ms: Double?)

/** Average, jitter (how much it jumps from one to the next), best and worst, and how many were lost (%). */
data class LatencyStats(val count: Int, val average: Double?, val jitter: Double?, val min: Double?, val max: Double?, val lossPercent: Int) {
    companion object {
        fun of(pings: List<Ping>): LatencyStats {
            val ok = pings.mapNotNull { it.ms }
            val loss = if (pings.isEmpty()) 0 else Math.round((pings.size - ok.size) * 100.0 / pings.size).toInt()
            if (ok.isEmpty()) return LatencyStats(pings.size, null, null, null, null, loss)
            return LatencyStats(pings.size, round(ok.average()), round(SpeedMath.jitter(ok)), round(ok.min()), round(ok.max()), loss)
        }
        private fun round(v: Double) = Math.round(v * 10) / 10.0
    }
}

/**
 * «Latencia»: the router's, Internet's and each typed host's readings, only in memory (the last [capacity], 3 minutes at
 * one each 2 s), and the address each host's name gave.
 */
class LatencyLog(private val capacity: Int = 90) {
    val gateway = Ring<Ping>(capacity)
    val internet = Ring<Ping>(capacity)
    /** The phone's DNS server, when it is on the local network ([DnsPacket.server]). */
    val dns = Ring<Ping>(capacity)
    private val hosts = HashMap<String, Ring<Ping>>()
    private val addresses = HashMap<String, String>()

    @Synchronized fun host(name: String): Ring<Ping> = hosts.getOrPut(name) { Ring(capacity) }
    @Synchronized fun hostPings(): Map<String, List<Ping>> = hosts.mapValues { it.value.list() }
    @Synchronized fun addresses(): Map<String, String> = HashMap(addresses)
    @Synchronized fun note(name: String, address: String) { addresses[name] = address }
    /** Forgets the hosts no longer in the list. */
    @Synchronized fun keep(names: Collection<String>) { hosts.keys.retainAll(names.toSet()); addresses.keys.retainAll(names.toSet()) }
    @Synchronized fun clear() { gateway.clear(); internet.clear(); dns.clear(); hosts.clear(); addresses.clear() }
}

/**
 * Takes latency readings. The router, Internet and the typed hosts are knocked all at once, each on its own: one still
 * waiting for its answer (Cloudflare can take 3 s) is not asked again, and the others go on at their own pace. The router
 * is only knocked when it is a local address; Internet and the hosts are skipped while a speed test runs (it would spoil
 * both) and, on mobile data with «Ahorro de datos», asked only every fifth round.
 */
class LatencyMeter(private val pinger: Pinger, val log: LatencyLog, private val clock: () -> Long = System::currentTimeMillis) {
    private val flying = HashSet<String>()
    private var round = 0

    /** Something is still waiting for its answer. */
    val busy: Boolean get() = synchronized(flying) { flying.isNotEmpty() }

    /** Whether [key] («gateway», «internet» or a host) is waiting for its answer now. */
    fun inFlight(key: String) = synchronized(flying) { key in flying }

    private fun take(key: String) = synchronized(flying) { flying.add(key) }
    private fun done(key: String) = synchronized(flying) { flying.remove(key) }

    /**
     * One round: every target not already waiting is knocked at the same time; [onEach] runs after each reading is noted
     * (the screen shows it right away). [hosts]: the typed hosts of «Latencia de red» (only while that page is open).
     * False when nothing could start (no connection, or all still waiting).
     */
    suspend fun once(status: Status, speedTestRunning: Boolean, saver: Boolean, hosts: List<String> = emptyList(), onEach: () -> Unit = {}): Boolean {
        if (status.link == Link.NONE) return false
        val n = synchronized(flying) { round++ }
        val jobs = buildList<Pair<String, suspend () -> Unit>> {
            if (Lan.own(status)?.let { Lan.sameNet(status.gateway, it) } == true) add(GATEWAY to { log.gateway.add(Ping(clock(), pinger.gateway(status.gateway))) })
            DnsPacket.server(status)?.let { d -> add(DNS to { log.dns.add(Ping(clock(), pinger.dns(d))) }) }
            if (internetDue(n, status.metered, saver) && !speedTestRunning) {
                add(INTERNET to { log.internet.add(Ping(clock(), pinger.internet())) })
                hosts.filterNot(Hosts::fixed).distinct().take(Hosts.MAX).forEach { h ->
                    add(h to { val a = pinger.host(h); log.host(h).add(Ping(clock(), a.ms)); a.address?.let { log.note(h, it) } })
                }
            }
        }.filter { (key, _) -> take(key) }
        if (jobs.isEmpty()) return false
        coroutineScope {
            jobs.map { (key, knock) -> async { try { knock() } finally { done(key) }; onEach() } }.awaitAll()
        }
        return true
    }

    companion object {
        const val GATEWAY = "@gateway"
        const val INTERNET = "@internet"
        const val DNS = "@dns"
        fun internetDue(round: Int, metered: Boolean, saver: Boolean) = !(metered && saver) || round % 5 == 0
    }
}

/** Pure maths of the phone's own local network: which addresses are local, and its /24 neighbours. */
object Lan {
    /** An IPv4 address as four numbers, or null. Only digits and dots: never a name to look up. */
    fun parts(ip: String): List<Int>? {
        val p = ip.trim().split('.')
        if (p.size != 4 || p.any { it.isEmpty() || it.length > 3 || !it.all(Char::isDigit) }) return null
        return p.map { it.toInt() }.takeIf { l -> l.all { it in 0..255 } }
    }

    /** Private (10/8, 172.16/12, 192.168/16) or link-local (169.254/16) IPv4, or IPv6 link-local / unique local. */
    fun isLocal(ip: String): Boolean {
        parts(ip)?.let { (a, b) -> return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254) }
        val v6 = ip.trim().lowercase()
        if (v6.isEmpty() || !v6.all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '%' } || ':' !in v6) return false
        return v6.startsWith("fe80:") || v6.startsWith("fc") || v6.startsWith("fd")
    }

    /** The 254 addresses of the /24 of [ip] (x.y.z.1 … x.y.z.254), only for a private IPv4; else empty. */
    fun hosts(ip: String): List<String> {
        val p = parts(ip)?.takeIf { isLocal(ip) } ?: return emptyList()
        return (1..254).map { "${p[0]}.${p[1]}.${p[2]}.$it" }
    }

    /**
     * [ip] is a device of the phone's own /24: a private IPv4 with the same first three numbers as [own] and a last one
     * from 1 to 254 (never the network's or the broadcast address). The only targets of a ping, a port check or a
     * phone-to-phone test.
     */
    fun sameNet(ip: String, own: String): Boolean {
        val a = parts(ip) ?: return false; val b = parts(own) ?: return false
        return isLocal(ip) && isLocal(own) && a[0] == b[0] && a[1] == b[1] && a[2] == b[2] && a[3] in 1..254
    }

    /** The phone's own private IPv4 of [s], or null. */
    fun own(s: Status): String? = s.addresses.firstOrNull { parts(it) != null && isLocal(it) }

    /** A number to sort addresses in order (192.168.1.9 before 192.168.1.10). */
    fun order(ip: String): Long = parts(ip)?.fold(0L) { acc, n -> acc * 256 + n } ?: Long.MAX_VALUE
}
