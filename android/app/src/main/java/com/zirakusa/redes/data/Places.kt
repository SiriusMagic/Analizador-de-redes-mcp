package com.zirakusa.redes.data

import org.json.JSONArray
import org.json.JSONObject

/** A place measured with «Agregar lugar»: its name, the Wi‑Fi there (name and band) and its signal. */
data class Place(val name: String, val ssid: String, val band: String, val dbm: Int, val at: Long) {
    val level get() = SignalLevel.of(dbm)
    fun json(): JSONObject = JSONObject().put("name", name).put("ssid", ssid).put("band", band).put("dbm", dbm).put("at", at)
    companion object {
        fun from(o: JSONObject) = Place(o.optString("name"), o.optString("ssid"), o.optString("band"), o.optInt("dbm"), o.optLong("at"))
    }
}

/**
 * «Plano de planta»: the rooms where you measured the Wi‑Fi («Sala», «Cocina»…), strongest first, so you see where it
 * reaches well and where to move the router or add a repeater. Kept in the phone's preferences (out of backups), at most
 * [MAX]; measuring a place again replaces it. Pure apart from [KeyValues].
 */
class Places(private val kv: KeyValues) {
    fun list(): List<Place> = runCatching {
        val a = JSONArray(kv.get(KEY) ?: "[]"); (0 until a.length()).map { Place.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList()).sortedWith(compareByDescending<Place> { it.dbm }.thenBy { it.name.lowercase() })

    /** The signal of [w] now, as [name]; null when there is no name or no Wi‑Fi. */
    fun add(name: String, w: WifiNow?, at: Long): Place? {
        val n = clean(name) ?: return null
        if (w == null || w.dbm !in -127..0) return null
        val p = Place(n, w.ssid.orEmpty(), w.band?.label.orEmpty(), w.dbm, at)
        val rest = list().filterNot { it.name.equals(n, ignoreCase = true) }.sortedByDescending { it.at }.take(MAX - 1)
        save(listOf(p) + rest)
        return p
    }

    fun remove(name: String) = save(list().filterNot { it.name.equals(name, ignoreCase = true) })

    private fun save(places: List<Place>) = kv.put(KEY, if (places.isEmpty()) null else JSONArray(places.map { it.json() }).toString())

    companion object {
        const val MAX = 30
        const val NAME_MAX = 40
        private const val KEY = "places"
        /** One line, no extra spaces, at most [NAME_MAX] letters; null when nothing is left. */
        fun clean(name: String) = name.replace(Regex("\\s+"), " ").trim().take(NAME_MAX).ifBlank { null }

        /** The person typed something but no name is left (only spaces): «Escribe un nombre…» under the box. Empty is not an error yet. */
        fun blankName(typed: String) = typed.isNotEmpty() && clean(typed) == null
    }
}
