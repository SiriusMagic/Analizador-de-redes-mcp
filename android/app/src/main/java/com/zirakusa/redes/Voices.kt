package com.zirakusa.redes

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.LanHint
import com.zirakusa.redes.data.LanVoices
import com.zirakusa.redes.data.Mdns
import com.zirakusa.redes.data.NetBios
import com.zirakusa.redes.data.Snmp
import com.zirakusa.redes.data.Source
import com.zirakusa.redes.data.Ssdp
import com.zirakusa.redes.data.UpnpInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.sync.withLock

/**
 * «Descubrir › Buscar»: how the devices of the local network say who they are. Everything stays on the local network:
 * mDNS through Android's NsdManager, one SSDP search to the multicast group, NetBIOS and SNMP questions to addresses of
 * the /24, and UPnP descriptions only from an address of the /24 ([Ssdp.safeLocation]), with no redirects. Each UDP
 * socket lives for one question (3 s at most, less when the search is stopped) and is always closed; none waits for others.
 */
class Voices(context: Context) : LanVoices {
    private companion object { const val DESCRIBE_MS = 3_000L }
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)

    override suspend fun mdns(ms: Long): List<LanHint> {
        val manager = nsd ?: return emptyList()
        val found = ConcurrentLinkedQueue<NsdServiceInfo>()
        val listeners = Mdns.TYPES.keys.map { type ->
            object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) { found += info }
                override fun onServiceLost(info: NsdServiceInfo) = Unit
                override fun onDiscoveryStarted(type: String) = Unit
                override fun onDiscoveryStopped(type: String) = Unit
                override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
                override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
            }.also { l -> runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l) } }
        }
        try { delay(ms) } finally { listeners.forEach { runCatching { manager.stopServiceDiscovery(it) } } }
        // Each service found is asked for its address, one at a time (Android resolves one at a time).
        return found.distinctBy { it.serviceName + it.serviceType }.take(40).mapNotNull { info ->
            Nsd.resolve(manager, info, 1_500)?.let { (ip, port) -> Mdns.hint(ip, info.serviceType, info.serviceName, port) }
        }
    }

    override suspend fun ssdp(own: String, ms: Long): List<LanHint> = withContext(Dispatchers.IO) {
        val answers = HashMap<String, Map<String, String>>()
        runCatching {
            DatagramSocket().use { s ->
                s.soTimeout = 300
                val q = Ssdp.SEARCH.toByteArray()
                s.send(DatagramPacket(q, q.size, InetAddress.getByAddress(byteArrayOf(239.toByte(), 255.toByte(), 255.toByte(), 250.toByte())), Ssdp.PORT))
                val buf = ByteArray(2048)
                val end = System.currentTimeMillis() + ms.coerceAtMost(3_000)
                while (isActive && System.currentTimeMillis() < end && answers.size < 64) {
                    val p = DatagramPacket(buf, buf.size)
                    try { s.receive(p) } catch (_: SocketTimeoutException) { continue }
                    val from = p.address.hostAddress ?: continue
                    if (!Lan.sameNet(from, own)) continue
                    Ssdp.headers(String(buf, 0, p.length, Charsets.UTF_8))?.let { h -> if (from !in answers || "location" in h) answers[from] = h }
                }
            }
        }
        ensureActive()   // «Detener»: no description is asked for
        // All descriptions together never take more than [DESCRIBE_MS]: after that, only the SSDP answer is kept.
        val stop = System.currentTimeMillis() + DESCRIBE_MS
        answers.mapNotNull { (ip, h) ->
            val url = Ssdp.safeLocation(h["location"], own)?.takeIf { Ssdp.host(it) == ip }
            val info = url?.takeIf { System.currentTimeMillis() < stop }?.let { describe(it, stop) }
            if (info == null) LanHint(ip, Source.SSDP, "", null, h["server"].orEmpty().take(60))
            else LanHint(ip, Source.SSDP, info.name, info.kind, listOf(info.maker, info.model).filter { it.isNotBlank() }.joinToString(" · "))
        }
    }

    /** A UPnP description from the /24: plain http, no redirects, at most 1.5 s each and never past [stop], at most 64 KB. */
    private fun describe(url: String, stop: Long): UpnpInfo? = runCatching {
        val left = (stop - System.currentTimeMillis()).coerceAtMost(1_500).toInt()
        if (left <= 0) return@runCatching null
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false; c.connectTimeout = left; c.readTimeout = left; c.useCaches = false
        try {
            if (c.responseCode != 200) return@runCatching null
            val bytes = c.inputStream.use { it.readNBytesCompat(64 * 1024, minOf(stop, System.currentTimeMillis() + 1_500)) }
            UpnpInfo.parse(String(bytes, Charsets.UTF_8))
        } finally { c.disconnect() }
    }.getOrNull()

    override suspend fun netbios(ip: String): LanHint? = ask(ip, NetBios.PORT, { NetBios.query(it) }) { b, id -> NetBios.parse(b, id) }
        ?.let { (name, group) -> LanHint(ip, Source.NETBIOS, name, null, group) }

    override suspend fun snmp(ip: String): LanHint? = ask(ip, Snmp.PORT, { Snmp.getSysName(it) }) { b, id -> Snmp.parse(b, id) }
        ?.let { LanHint(ip, Source.SNMP, it) }

    /** One UDP question to [ip] of the /24 and its answer (from that address, with the same id), within 700 ms. */
    private suspend fun <T> ask(ip: String, port: Int, question: (Int) -> ByteArray, read: (ByteArray, Int) -> T?): T? = withContext(Dispatchers.IO) {
        val a = Local.address(ip) ?: return@withContext null
        val id = 1 + (Math.random() * 0x7FFE).toInt()
        runCatching {
            DatagramSocket().use { s ->
                s.soTimeout = 700
                s.connect(a, port)   // Android drops whatever any other address sends to this socket
                val q = question(id)
                s.send(DatagramPacket(q, q.size, a, port))
                val buf = ByteArray(1500)
                val p = DatagramPacket(buf, buf.size)
                s.receive(p)
                if (p.address == a) read(buf.copyOf(p.length), id) else null
            }
        }.getOrNull()
    }
}

private fun java.io.InputStream.readNBytesCompat(max: Int, until: Long): ByteArray {
    val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
    while (out.size() < max) {
        if (System.currentTimeMillis() > until) error("Too slow")
        val n = read(buf, 0, minOf(buf.size, max - out.size())); if (n < 0) break; out.write(buf, 0, n) }
    return out.toByteArray()
}

/** NsdManager's one-at-a-time resolving, as a suspend call with a time limit. Only IPv4 addresses are kept. */
object Nsd {
    private val lock = kotlinx.coroutines.sync.Mutex()

    @Suppress("DEPRECATION") // resolveService: the new callback API is only from Android 14; this one works on all.
    suspend fun resolve(manager: NsdManager, info: NsdServiceInfo, ms: Long): Pair<String, Int>? = lock.withLock {
        kotlinx.coroutines.withTimeoutOrNull(ms) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                runCatching {
                    manager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(i: NsdServiceInfo, code: Int) { if (cont.isActive) cont.resumeWith(Result.success(null)) }
                        override fun onServiceResolved(i: NsdServiceInfo) {
                            val ip = i.host?.hostAddress?.takeIf { Lan.parts(it) != null }
                            if (cont.isActive) cont.resumeWith(Result.success(ip?.let { it to i.port }))
                        }
                    })
                }.onFailure { if (cont.isActive) cont.resumeWith(Result.success(null)) }
            }
        }
    }
}
