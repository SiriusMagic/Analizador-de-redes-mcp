package com.zirakusa.redes.data

/** Why the port of «Entre dispositivos» closed last ([FAILED]: Android did not let it open). */
enum class PeerEnd { DONE, LIMIT, CAP, PERSON, LEFT, FAILED }

/**
 * The port of «Entre dispositivos» as the screen shows it: its number (0: closed), the ms until it closes by itself,
 * the only phone it accepts once one spoke, whether that phone is measuring now, and why it closed last.
 */
data class PeerDoor(val port: Int = 0, val left: Long = 0, val peer: String? = null, val measuring: Boolean = false, val end: PeerEnd? = null) {
    val open get() = port > 0
    /** What is left as «1:45», rounded up to whole seconds. */
    val clock: String get() = ((left + 999) / 1000).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }
}

/**
 * When the port of «Entre dispositivos» may be open and who may use it: pure, with [clock] (ms) from outside. Only
 * [allow] (the person's tap) opens it, with the page in view. It closes after a whole test ([PeerMode.UP] is the last
 * phase), after [LIMIT_MS] without one, at [CAP_MS] whatever happens, when the person says so and on leaving the page
 * or the app; coming back ([enter]) never opens it. The first phone allowed by [guard] that starts a test as Redes does
 * («REDES/1 PING») stays as the only one; every other address is refused until it closes. Safe from any thread.
 */
class PeerWindow(private val clock: () -> Long, private val guard: (remote: String, own: String) -> Boolean = PeerGuard::accept) {
    /** One accepted connection; it means nothing once the port closed. */
    class Link internal constructor(val ip: String) { internal var mode: PeerMode? = null }

    private var shown = false
    private var own: String? = null
    private var openedAt = 0L
    private val links = HashSet<Link>()
    /** The last time the chosen phone began or ended a connection, and whether an upload of its test has ended. */
    private var lastMove = 0L
    private var uploaded = false

    @get:Synchronized var peer: String? = null; private set
    @get:Synchronized var end: PeerEnd? = null; private set
    val isOpen @Synchronized get() = own != null
    /** The chosen phone has a connection, or had one just now (it opens new ones between phases). */
    val measuring @Synchronized get() = own != null && peer != null && (links.isNotEmpty() || clock() - lastMove < GAP_MS)
    /** The ms until it closes by itself: at [LIMIT_MS], or at [CAP_MS] while a test runs. */
    val left @Synchronized get() = if (own == null) 0 else (openedAt + (if (measuring) CAP_MS else LIMIT_MS) - clock()).coerceAtLeast(0)

    /** The page came into view ([fresh]) or the app came back to it: nothing opens. */
    @Synchronized fun enter(fresh: Boolean = true) { shown = true; if (fresh) end = null }

    /** The person's tap: opens for phones of the network of [own]. False when the page is not in view or it is already open. */
    @Synchronized fun allow(own: String): Boolean {
        if (!shown || this.own != null) return false
        this.own = own; openedAt = clock(); lastMove = 0; uploaded = false; peer = null; end = null
        return true
    }

    /** A connection from [ip]: null means refuse it (closed, another network, another phone, or [MAX_LINKS] already). */
    @Synchronized fun admit(ip: String): Link? {
        val o = own ?: return null
        if (!guard(ip, o) || peer.let { it != null && it != ip } || links.size >= MAX_LINKS) return null
        return Link(ip).also { links += it }
    }

    /** [link] asked for [mode] in Redes' protocol: the first to ask for a ping is the chosen phone. False: hang up. */
    @Synchronized fun hello(link: Link, mode: PeerMode): Boolean {
        if (link !in links) return false
        if (peer == null) { if (mode != PeerMode.PING) return false; peer = link.ip; links.removeAll { it.ip != link.ip } }
        if (peer != link.ip) return false
        // Another phase or another test begins: an upload that ended before no longer closes the port.
        if (mode != PeerMode.UP) uploaded = false
        link.mode = mode; lastMove = clock()
        return true
    }

    /** [link] is over (once; later calls and links of an earlier opening do nothing). */
    @Synchronized fun ended(link: Link) {
        if (!links.remove(link) || link.mode == null) return
        lastMove = clock()
        if (link.mode == PeerMode.UP) uploaded = true
    }

    /** Called often while open: closes when it is time. True when it closed now. */
    @Synchronized fun tick(): Boolean {
        if (own == null) return false
        val now = clock()
        return when {
            uploaded && links.isEmpty() && now - lastMove >= SETTLE_MS -> close(PeerEnd.DONE)
            now - openedAt >= CAP_MS -> close(PeerEnd.CAP)
            now - openedAt >= LIMIT_MS && !measuring -> close(PeerEnd.LIMIT)
            else -> false
        }
    }

    /** Closes for [why]; closing twice does nothing (and keeps the first reason). True when it was open. */
    @Synchronized fun close(why: PeerEnd): Boolean {
        if (own == null) return false
        own = null; peer = null; links.clear(); uploaded = false; end = why
        return true
    }

    /** The page or the app is left. True when the port was open. */
    @Synchronized fun leave(): Boolean { shown = false; return close(PeerEnd.LEFT) }

    companion object {
        const val MAX_LINKS = 4
        const val LIMIT_MS = 120_000L
        const val CAP_MS = 180_000L
        /** Longer than the other phone waits to connect (2 s): between two phases the test is still running. */
        const val GAP_MS = 3_000L
        /** After the last upload ends, time for the other upload of the same test to appear. */
        const val SETTLE_MS = 1_000L
    }
}
