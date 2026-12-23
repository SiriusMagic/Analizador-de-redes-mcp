package com.zirakusa.redes.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Something the AI asked for and only the person can do, inside the app. It never changes once made. [kind]: the tool that
 * asked; [args]: everything it would do, whole, as JSON.
 */
data class Ask(val kind: String, val args: String = "{}", val id: String = "", val at: Long = 0)

/**
 * What waits for the person's answer, kept in the app's preferences (as in SMS, Teléfono, Grabadora and Cámara). Few at a time
 * ([PENDING]) and few in a while ([RECENT] every [WINDOW]), so the AI can't flood the phone with notices; each is good
 * for [LIFE] and one answer.
 */
class Requests(private val kv: KeyValues, private val now: () -> Long = System::currentTimeMillis) {
    /** Keeps [ask] (its id and time are given here). The same one still waiting is not kept twice. Null: too many. */
    fun add(ask: Ask): Ask? = synchronized(LOCK) {
        val time = now()
        val recent = times().filter { time - it in 0 until WINDOW }
        if (recent.size >= RECENT) return null
        val all = pending()
        val same = all.firstOrNull { it.kind == ask.kind && it.args == ask.args }
        if (same == null && all.size >= PENDING) return null
        kv.put(TIMES, JSONArray(recent + time).toString())
        same ?: ask.copy(id = id(), at = time).also { save(all + it) }
    }

    fun get(id: String): Ask? = synchronized(LOCK) { pending().firstOrNull { it.id == id } }

    /** The one with [id], out of the list: whoever takes it is the only one who can act on it. */
    fun take(id: String): Ask? = synchronized(LOCK) {
        val all = pending()
        all.firstOrNull { it.id == id }?.also { save(all - it) }
    }

    fun pending(): List<Ask> = synchronized(LOCK) {
        val time = now()
        runCatching {
            val a = JSONArray(kv.get(ASKS) ?: "[]")
            (0 until a.length()).map { a.getJSONObject(it) }.map { Ask(it.getString("kind"), it.getString("args"), it.getString("id"), it.getLong("at")) }
        }.getOrDefault(emptyList()).filter { time - it.at in 0 until LIFE }
    }

    private fun save(all: List<Ask>) = kv.put(ASKS, JSONArray(all.map {
        JSONObject().put("id", it.id).put("at", it.at).put("kind", it.kind).put("args", it.args)
    }).toString())
    private fun times(): List<Long> = runCatching { JSONArray(kv.get(TIMES) ?: "[]").let { a -> (0 until a.length()).map(a::getLong) } }.getOrDefault(emptyList())
    private fun id() = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }

    companion object {
        const val PENDING = 3
        const val RECENT = 5
        const val WINDOW = 10 * 60_000L
        const val LIFE = 60 * 60_000L
        private const val ASKS = "asks"; private const val TIMES = "ask_times"
        private val LOCK = Any()
    }
}

/** What came of asking: it waits for the person, too many already do, or notifications are off and it can't be told. */
enum class Asked { WAITING, TOO_MANY, SILENT }
