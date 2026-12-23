package com.zirakusa.redes

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.SystemClock
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.Mdns
import com.zirakusa.redes.data.Peer
import com.zirakusa.redes.data.PeerDial
import com.zirakusa.redes.data.PeerDoor
import com.zirakusa.redes.data.PeerEnd
import com.zirakusa.redes.data.PeerLink
import com.zirakusa.redes.data.PeerWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * «Velocidad › Entre dispositivos», the Android side. Two separate things: looking for other phones over mDNS ([look]:
 * no port, nothing announced; while the page is in view) and listening ([open]: a port and its mDNS announcement,
 * [Mdns.REDES], only after the person's tap). [PeerWindow] decides when the port closes and who may use it, and
 * [PeerServer] holds it; the announcement goes away with the port. [changed] is called from any thread.
 */
class Peers(context: Context, private val model: String, changed: () -> Unit) {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private val window = PeerWindow(SystemClock::elapsedRealtime)
    private val server = PeerServer(window, changed, closed = ::silence)
    private var scope: CoroutineScope? = null
    private var registered: NsdManager.RegistrationListener? = null
    private var browsing: NsdManager.DiscoveryListener? = null

    /** The port as the screen shows it. */
    fun door(): PeerDoor = server.door()

    /**
     * The page is in view ([fresh]) or the app came back to it: looks for other phones of the /24 of [own]. [found] gets
     * each one, and [lost] the name of one that no longer waits for a test. Never opens the port.
     */
    fun look(own: String, fresh: Boolean, found: (Peer) -> Unit, lost: (String) -> Unit) {
        window.enter(fresh)
        if (browsing != null || !Lan.isLocal(own)) return
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        browse(own, found, lost)
    }

    /** The person's tap: opens the port on [own] and announces it. */
    @Synchronized fun open(own: String) {
        val a = Local.address(own) ?: return
        val port = server.open(a, own)
        if (port > 0) announce(port)
    }

    /** «Cerrar puerto». */
    fun close() = server.close(PeerEnd.PERSON)

    /** The page or the app is left: closes the port and stops announcing and looking. */
    fun leave() {
        server.leave()
        browsing?.let { l -> runCatching { nsd?.stopServiceDiscovery(l) } }; browsing = null
        scope?.cancel(); scope = null
    }

    @Synchronized private fun silence() { registered?.let { l -> runCatching { nsd?.unregisterService(l) } }; registered = null }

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

    private fun browse(own: String, found: (Peer) -> Unit, lost: (String) -> Unit) {
        val manager = nsd ?: return
        val here = ConcurrentHashMap.newKeySet<String>()
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                here += info.serviceName
                scope?.launch {
                    Nsd.resolve(manager, info, 3_000)?.let { (ip, p) ->
                        if (Lan.sameNet(ip, own) && ip != own && info.serviceName in here) found(Peer(info.serviceName.take(60), ip, p))
                    }
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) { here -= info.serviceName; lost(info.serviceName.take(60)) }
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
        }
        if (runCatching { manager.discoverServices(Mdns.REDES, NsdManager.PROTOCOL_DNS_SD, l) }.isSuccess) browsing = l
    }

    companion object {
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
