package com.zirakusa.redes

import com.zirakusa.redes.data.PeerDoor
import com.zirakusa.redes.data.PeerEnd
import com.zirakusa.redes.data.PeerProtocol
import com.zirakusa.redes.data.PeerWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * The only port Redes ever opens: a TCP one that Android picks at random, on the phone's own address, for as long as
 * [window] says. Closing it also cuts every connection it had. [changed] is called (from any thread) when what
 * [door] says may be different; [closed], once each time the port closes.
 */
class PeerServer(private val window: PeerWindow, private val changed: () -> Unit = {}, private val closed: () -> Unit = {}) {
    private var server: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private val sockets = HashMap<PeerWindow.Link, Socket>()

    @Synchronized fun door() = if (window.isOpen) PeerDoor(server?.localPort ?: 0, window.left, window.peer, window.measuring)
        else PeerDoor(end = window.end)

    /** Opens on [address] for phones of the network of [own]; the port, or 0 when it may not or could not. */
    @Synchronized fun open(address: InetAddress, own: String): Int {
        if (!window.allow(own)) return 0
        val s = ServerSocket()
        if (runCatching { s.bind(InetSocketAddress(address, 0), BACKLOG) }.isFailure) { runCatching { s.close() }; window.close(PeerEnd.FAILED); return 0 }
        server = s
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }
        sc.launch { while (!s.isClosed) { val c = runCatching { s.accept() }.getOrNull() ?: break; take(c, s, sc) } }
        sc.launch { while (!s.isClosed) { delay(TICK_MS); if (window.tick()) shut(s) else changed() } }
        return s.localPort
    }

    fun close(why: PeerEnd) { window.close(why); shut(null) }

    /** The page or the app is left: closed, and only another tap on the page opens it again. */
    fun leave() { window.leave(); shut(null) }

    private fun take(c: Socket, s: ServerSocket, sc: CoroutineScope) {
        val link = synchronized(this) {
            if (server !== s) null else window.admit(c.inetAddress?.hostAddress.orEmpty())?.also { sockets[it] = c }
        }
        if (link == null) { runCatching { c.close() }; return }
        sc.launch {
            try {
                c.soTimeout = HELLO_MS; c.tcpNoDelay = true
                PeerProtocol.serve(c.getInputStream(), c.getOutputStream(), { mode ->
                    window.hello(link, mode).also { ok -> if (ok) { c.soTimeout = IDLE_MS; dropOthers(link.ip); changed() } }
                })
            } catch (_: Exception) { } finally {
                runCatching { c.close() }
                window.ended(link)
                synchronized(this@PeerServer) { sockets.remove(link) }
                changed()
            }
        }
    }

    /** Once a phone is chosen, whoever else was connected is cut. */
    @Synchronized private fun dropOthers(ip: String) = sockets.forEach { (l, c) -> if (l.ip != ip) runCatching { c.close() } }

    /** Closes the socket and its connections; [only] keeps an old opening from closing a newer one. */
    private fun shut(only: ServerSocket?) {
        synchronized(this) {
            val s = server ?: return
            if (only != null && only !== s) return
            server = null
            runCatching { s.close() }
            sockets.values.forEach { runCatching { it.close() } }; sockets.clear()
            scope?.cancel(); scope = null
        }
        closed(); changed()
    }

    private companion object {
        const val BACKLOG = 4
        const val TICK_MS = 500L
        /** A connection that says nothing is cut after this; one of a test, after [IDLE_MS] without data. */
        const val HELLO_MS = 3_000
        const val IDLE_MS = 15_000
    }
}
