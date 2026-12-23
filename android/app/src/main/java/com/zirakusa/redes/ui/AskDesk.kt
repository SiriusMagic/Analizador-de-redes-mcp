package com.zirakusa.redes.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.redes.data.Ask
import com.zirakusa.redes.data.KeyValues
import com.zirakusa.redes.data.Requests

/** How an answered request ended, for a short notice. */
enum class AskEnd { GONE, CHANGED, DONE }

/** The AI's requests in the app: open one, and do exactly what was on the screen, once, or nothing. [still]: it can still be done as asked. */
class AskDesk(kv: KeyValues, now: () -> Long = System::currentTimeMillis, private val still: (Ask) -> Boolean) {
    private val requests = Requests(kv, now)
    var shown by mutableStateOf<Ask?>(null); private set
    /** A request got its answer: its notification goes. */
    var onDecided: (String) -> Unit = {}
    var onEnd: (AskEnd) -> Unit = {}

    /** Opens the request [id]; one that isn't there never closes the one being read. */
    fun review(id: String) {
        val seen = requests.get(id)
        if (seen == null || !still(seen)) {
            requests.take(id); onDecided(id)
            if (shown == null) onEnd(if (seen == null) AskEnd.GONE else AskEnd.CHANGED)
            return
        }
        if (shown == null) shown = seen
    }

    /** Not now: it stays in its notification. */
    fun close() { shown = null }

    /** The person's answer to [seen], what was on the screen. [act] does it and says false when it no longer can. */
    fun decide(seen: Ask, yes: Boolean, act: (Ask) -> Boolean) {
        if (shown !== seen) return
        shown = null; onDecided(seen.id)
        val ask = requests.take(seen.id)
        if (!yes) return
        onEnd(if (ask != seen) AskEnd.GONE else if (still(ask) && act(ask)) AskEnd.DONE else AskEnd.CHANGED)
    }
}
