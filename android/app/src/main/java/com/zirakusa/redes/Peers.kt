package com.zirakusa.redes

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.Mdns
import com.zirakusa.redes.data.Peer
import com.zirakusa.redes.data.PeerDial
import com.zirakusa.redes.data.PeerGuard
import com.zirakusa.redes.data.PeerLink
import com.zirakusa.redes.data.PeerProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

/**
 * «Velocidad › Entre dispositivos»: the listening side and the search for the other phone. The listening side opens a
 * TCP port that Android picks at random on the phone's own address, accepts only phones of the same /24
 * ([PeerGuard]), at most [MAX_LINKS] at a time, announces itself over mDNS ([Mdns.REDES]) and stops as soon as the
 * screen closes ([stop]). Nothing is listened to otherwise.
 */
class Peers(context: Context, private val model: String) {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private var server: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var registered: NsdManager.RegistrationListener? = null
    private var browsing: NsdManager.DiscoveryListener? = null
    private val links = AtomicInteger()

    /** The port the listening side is on (0: not listening). */
    val port get() = server?.localPort ?: 0

    /** Starts listening on [own] (a private IPv4 of the phone); [found] gets each other Redes phone mDNS shows. */
    fun start(own: String, found: (Peer) -> Unit) {
        if (server != null || !Lan.isLocal(own)) return
        val a = Local.address(own) ?: return
        val s = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(a, 0), 4) } }.getOrNull() ?: return
        server = s
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }
        sc.launch {
            while (!s.isClosed) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                val from = c.inetAddress?.hostAddress.orEmpty()
                if (!PeerGuard.accept(from, own) || links.get() >= MAX_LINKS) { runCatching { c.close() }; continue }
                links.incrementAndGet()
                sc.launch {
                    try { c.use { it.soTimeout = 15_000; it.tcpNoDelay = true; PeerProtocol.serve(it.getInputStream(), it.getOutputStream()) } }
                    catch (_: Exception) { } finally { links.decrementAndGet() }
                }
            }
        }
        announce(s.localPort)
        browse(own, s.localPort, found)
    }

    private fun announce(port: Int) {
        val manager = nsd ?: return
        val info = NsdServiceInfo().apply { serviceName = "Redes ${model.ifBlank { "Android" }}".take(60); serviceType = Mdns.REDES; this.port = port }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) = Unit
            override fun onServiceUnregistered(i: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) = Unit
        }
        if (runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }.isSuccess) registered = l
    }

    private fun browse(own: String, myPort: Int, found: (Peer) -> Unit) {
        val manager = nsd ?: return
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                scope?.launch {
                    Nsd.resolve(manager, info, 3_000)?.let { (ip, p) ->
                        if (Lan.sameNet(ip, own) && !(ip == own && p == myPort) && ip != own) found(Peer(info.serviceName.take(60), ip, p))
                    }
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        }
        if (runCatching { manager.discoverServices(Mdns.REDES, NsdManager.PROTOCOL_DNS_SD, l) }.isSuccess) browsing = l
    }

    /** Closes the port and stops announcing and looking. */
    fun stop() {
        registered?.let { l -> runCatching { nsd?.unregisterService(l) } }; registered = null
        browsing?.let { l -> runCatching { nsd?.stopServiceDiscovery(l) } }; browsing = null
        runCatching { server?.close() }; server = null
        scope?.cancel(); scope = null
    }

    companion object {
        const val MAX_LINKS = 4

        /** Connections to [peer], only when it is on the /24 of [own]. */
        fun dial(peer: Peer, own: String): PeerDial = PeerDial {
            require(Lan.sameNet(peer.ip, own)) { "Not on your network" }
            val a = Local.address(peer.ip) ?: error("Not on your network")
            val s = Socket()
            s.connect(InetSocketAddress(a, peer.port), 2_000)
            s.soTimeout = 6_000; s.tcpNoDelay = true
            PeerLink(s.getInputStream(), s.getOutputStream()) { s.close() }
        }
    }
}
