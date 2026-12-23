package com.zirakusa.redes

import com.zirakusa.redes.data.DevicePinger
import com.zirakusa.redes.data.DnsPacket
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.PortProbe
import com.zirakusa.redes.data.Pinger
import com.zirakusa.redes.data.Reach
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * The phone's own local network, never the internet: a short TCP knock to an address of the /24 (an answer or a «no»
 * from the device both mean it is there and how long it took). Addresses are built from their four numbers, so no name
 * is ever looked up; only private ones are knocked ([Lan.isLocal]).
 */
object Local : Pinger, Reach, DevicePinger, PortProbe {
    internal fun address(ip: String): InetAddress? =
        Lan.parts(ip)?.takeIf { Lan.isLocal(ip) }?.let { p -> InetAddress.getByAddress(ByteArray(4) { p[it].toByte() }) }

    /** ms until the device answered (open or refused), or null (no answer within [timeout]). */
    internal fun knock(a: InetAddress, port: Int, timeout: Int): Double? {
        val start = System.nanoTime()
        return try {
            Socket().use { it.connect(InetSocketAddress(a, port), timeout) }
            (System.nanoTime() - start) / 1_000_000.0
        } catch (e: ConnectException) {
            if (e.message.orEmpty().contains("refused", true)) (System.nanoTime() - start) / 1_000_000.0 else null
        } catch (_: Exception) { null }
    }

    /** The router: its DNS port (routers answer there) and its web page at the same time; DNS's time when both answer. */
    override suspend fun gateway(address: String): Double? {
        val a = address(address) ?: return null
        return either({ knock(a, 53, 1_000) }, { knock(a, 80, 1_000) })
    }

    /**
     * Two knocks at once: [first]'s time when it answers, else [second]'s. Waits for [first] only while [second] has
     * nothing; a knock already answered is never waited for again.
     */
    internal suspend fun either(first: () -> Double?, second: () -> Double?): Double? = coroutineScope {
        val a = async(Dispatchers.IO) { first() }
        val b = async(Dispatchers.IO) { second() }
        a.await() ?: b.await()
    }

    /** «Internet» is Cloudflare's speed server. */
    override suspend fun internet(): Double? = Cloudflare.latency()

    /** A host the person typed in «Latencia de red» ([HostKnock]: the only knock outside the local network). */
    override suspend fun host(name: String) = HostKnock.answer(name)

    override suspend fun alive(ip: String): Boolean = withContext(Dispatchers.IO) {
        val a = address(ip) ?: return@withContext false
        runCatching { a.isReachable(300) }.getOrDefault(false) || PORTS.any { knock(a, it, 300) != null }
    }

    /** The name the local DNS gives (only called when every DNS server is on the local network). */
    override suspend fun name(ip: String): String = withContext(Dispatchers.IO) {
        val a = address(ip) ?: return@withContext ""
        runCatching { a.canonicalHostName.trimEnd('.') }.getOrDefault("").takeIf { it != ip && Lan.parts(it) == null }.orEmpty()
    }

    private val PORTS = listOf(80, 443)

    /**
     * The phone's DNS server (only a local one, [DnsPacket.server]): one question by UDP for the name the app already
     * uses; ms until it answered, or null. Its socket is closed with the answer, or after 1.5 s.
     */
    override suspend fun dns(server: String): Double? = withContext(Dispatchers.IO) {
        val a = address(server) ?: return@withContext null
        val id = (Math.random() * 0xFFFF).toInt()
        runCatching {
            DatagramSocket().use { s ->
                s.soTimeout = 1_500
                s.connect(a, DnsPacket.PORT)   // Android drops whatever any other address sends to this socket
                val q = DnsPacket.query(id)
                val start = System.nanoTime()
                s.send(DatagramPacket(q, q.size, a, DnsPacket.PORT))
                val buf = ByteArray(512)
                val deadline = start + 1_500_000_000L
                while (System.nanoTime() < deadline) {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    if (p.address == a && DnsPacket.answers(buf, p.length, id)) return@runCatching (System.nanoTime() - start) / 1_000_000.0
                }
                null
            }
        }.getOrNull()
    }

    /** «Ficha › Ping»: ICMP when Android allows it, else the time of a TCP knock on 80 or 443 (open or refused). */
    override suspend fun ping(ip: String): Double? = withContext(Dispatchers.IO) {
        val a = address(ip) ?: return@withContext null
        val start = System.nanoTime()
        if (runCatching { a.isReachable(1_000) }.getOrDefault(false)) return@withContext (System.nanoTime() - start) / 1_000_000.0
        either({ knock(a, 80, 800) }, { knock(a, 443, 800) })
    }

    /** «Ficha › Puertos comunes»: open (connected), closed (refused) or null (no answer in 400 ms). No data is sent. */
    override suspend fun knock(ip: String, port: Int): Boolean? = withContext(Dispatchers.IO) {
        val a = address(ip) ?: return@withContext null
        try { Socket().use { it.connect(InetSocketAddress(a, port), 400) }; true }
        catch (e: ConnectException) { if (e.message.orEmpty().contains("refused", true)) false else null }
        catch (_: Exception) { null }
    }
}
