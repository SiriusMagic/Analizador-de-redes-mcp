package com.zirakusa.redes.data

/**
 * «Latencia de red»: the rows the person sees, in their order. Two are always there ([PORTAL]: the router; [CLOUDFLARE]:
 * speed.cloudflare.com) and the rest are names or addresses the person typed on the phone («Agregar nuevo»). The AI never
 * adds one: MCP only reads them. Pure; [LatencyHosts] keeps the list in the preferences.
 */
object Hosts {
    const val PORTAL = "@portal"
    const val CLOUDFLARE = "@cloudflare"
    /** At most this many typed hosts (each one is a knock every round while the page is open). */
    const val MAX = 8
    val DEFAULT = listOf(PORTAL, CLOUDFLARE)

    fun fixed(id: String) = id == PORTAL || id == CLOUDFLARE

    /**
     * What the person typed, as a host to knock: «https://www.Google.com/search» → «www.google.com», «[2800::1]:443» →
     * «2800::1». A name needs a dot and only letters, digits and hyphens (no spaces, no «localhost»); an address is IPv4
     * or IPv6. null when it is neither.
     */
    fun clean(typed: String): String? {
        var s = typed.trim().lowercase()
        listOf("https://", "http://").forEach { s = s.removePrefix(it) }
        s = s.substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@')
        s = when {
            s.startsWith("[") -> s.removePrefix("[").substringBefore(']')
            s.count { it == ':' } == 1 -> s.substringBefore(':')
            else -> s
        }.trimEnd('.')
        if (s.isEmpty() || s.length > 253) return null
        if (Lan.parts(s) != null) return s
        if (':' in s) return s.takeIf(::ipv6)
        val labels = s.split('.')
        if (labels.size < 2 || labels.last().all(Char::isDigit)) return null
        val ok = labels.all { l -> l.length in 1..63 && !l.startsWith('-') && !l.endsWith('-') && l.all { it in 'a'..'z' || it.isDigit() || it == '-' } }
        return s.takeIf { ok }
    }

    private fun ipv6(s: String): Boolean {
        if (!s.all { it.isDigit() || it in 'a'..'f' || it == ':' }) return false
        val groups = s.split(':')
        if (groups.size !in 3..8 || s.contains(":::") || s.windowed(2).count { it == "::" } > 1) return false
        return groups.all { it.length <= 4 } && (groups.size == 8 || "::" in s)
    }

    /** The saved order: unknown or damaged entries dropped, repeats once, and the two fixed rows always present. */
    fun read(saved: String?): List<String> {
        val l = saved.orEmpty().split('\n').filter { fixed(it) || (it.isNotBlank() && clean(it) == it) }.distinct()
        val typed = l.filterNot(::fixed).take(MAX).toSet()
        val kept = l.filter { fixed(it) || it in typed }
        return kept + DEFAULT.filter { it !in kept }
    }

    enum class Added { ADDED, INVALID, REPEATED, FULL }

    /** [list] with [typed] added at the top, or why not. */
    fun add(list: List<String>, typed: String): Pair<Added, List<String>> {
        val host = clean(typed) ?: return Added.INVALID to list
        if (host in list) return Added.REPEATED to list
        if (list.count { !fixed(it) } >= MAX) return Added.FULL to list
        return Added.ADDED to listOf(host) + list
    }

    /**
     * What is wrong with [typed] as the person types, before «Guardar»: [Added.INVALID], [Added.REPEATED] or [Added.FULL];
     * null while the box is empty or when it can be added.
     */
    fun check(list: List<String>, typed: String): Added? =
        if (typed.isBlank()) null else add(list, typed).first.takeIf { it != Added.ADDED }

    /** [list] without [id]; the two fixed rows stay. */
    fun remove(list: List<String>, id: String) = if (fixed(id)) list else list - id

    /** [list] with the row at [from] moved to [to] (both kept inside the list). */
    fun move(list: List<String>, from: Int, to: Int): List<String> {
        if (from !in list.indices) return list
        val t = to.coerceIn(list.indices)
        if (t == from) return list
        return list.toMutableList().apply { add(t, removeAt(from)) }
    }
}

/** The list of «Latencia de red», in the preferences (out of backups, like everything of Redes). */
class LatencyHosts(private val kv: KeyValues) {
    fun list() = Hosts.read(kv.get(KEY))
    fun save(list: List<String>) = kv.put(KEY, list.joinToString("\n"))
    private companion object { const val KEY = "latency_hosts" }
}
