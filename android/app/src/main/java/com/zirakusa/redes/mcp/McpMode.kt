package com.zirakusa.redes.mcp

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import com.zirakusa.redes.BuildConfig
import com.zirakusa.redes.data.SharedValues

/**
 * This app's tools for Arka (Gateway Hub), answered on the phone over Android IPC only (FAMILIA.md §3): no server, port,
 * relay or stored token. [HubLinkProvider] (module `familia` › hub) checks it is Arka, the switch and the signature.
 */
object McpMode {
    /** Called on the main thread after a tool ran a speed test, so the screen reloads the history. */
    var onChanged: () -> Unit = {}

    private var prefs: android.content.SharedPreferences? = null
    /** The handler's key, made fresh in memory each start: it never leaves the app (Arka is checked by `familia` › hub). */
    private val token = Token(Token.secret())

    fun load(context: Context) {
        if (prefs != null) return
        val app = context.applicationContext
        val p = app.getSharedPreferences("mcp", Context.MODE_PRIVATE)
        prefs = p
        // The old Modo MCP kept a hub token, the relay key and the device id here: gone with it.
        p.edit { listOf("arka", "relay", "device", "redirect", "tokens", "enabled").forEach(::remove) }
        data = LiveData(app)
    }

    private var data: NetData? = null

    /** One JSON-RPC request from Arka (through [HubLinkProvider]). Null before [load]. */
    fun local(body: String): String? {
        val d = data ?: return null
        return kotlinx.coroutines.runBlocking {
            McpHandler({ listOf(token) }, d, BuildConfig.VERSION_NAME).handle("POST", "/mcp", mapOf("Authorization" to "Bearer ${token.secret}"), emptyMap(), body).body
        }
    }

}

/** The real connection and tests for the tools: the same history as the screens and the app's one [com.zirakusa.redes.data.Runner]. */
class LiveData(context: Context) : NetData {
    private val app = context.applicationContext
    private val phone = com.zirakusa.redes.Phone(context)
    private val values = SharedValues(context)
    private val main = Handler(Looper.getMainLooper())
    override fun status() = phone.status()
    override fun history() = com.zirakusa.redes.data.History(values).list()
    override fun nearby() = phone.lastScan()
    override suspend fun speedTest() = com.zirakusa.redes.Tests.runner(values).run(phone.status()).also { main.post { McpMode.onChanged() } }
    override fun ask(ask: com.zirakusa.redes.data.Ask) = com.zirakusa.redes.AskNotes.propose(app, ask)
    override fun signal() = com.zirakusa.redes.Live.signal.ring.list()
    override fun roaming() = com.zirakusa.redes.Live.roaming(values).list()
    override fun gatewayPings() = com.zirakusa.redes.Live.latency.log.gateway.list()
    override fun internetPings() = com.zirakusa.redes.Live.latency.log.internet.list()
    override fun hosts(): List<Triple<String, String?, List<com.zirakusa.redes.data.Ping>>> {
        val log = com.zirakusa.redes.Live.latency.log
        val pings = log.hostPings(); val addresses = log.addresses()
        return com.zirakusa.redes.data.LatencyHosts(values).list().filterNot(com.zirakusa.redes.data.Hosts::fixed)
            .map { Triple(it, addresses[it], pings[it].orEmpty()) }
    }
    override fun lan() = com.zirakusa.redes.Live.lan
    override fun lanTests() = com.zirakusa.redes.data.LanHistory(values).list()
    override fun dnsPings() = com.zirakusa.redes.Live.latency.log.dns.list()
    override fun notices() = com.zirakusa.redes.data.Settings(values).notices to com.zirakusa.redes.data.NoticeLog(values).list()
    override fun motion() = com.zirakusa.redes.Live.presence.let { MotionNow(com.zirakusa.redes.Live.presenceRunning, it.reading, it.events) }
    override suspend fun latencyTest(count: Int): LatencyRun {
        val meter = com.zirakusa.redes.Live.latency
        val runner = com.zirakusa.redes.Tests.runner(values)
        val from = now()
        repeat(count) {
            if (runner.running) throw com.zirakusa.redes.data.Busy()
            // Never on «Ahorro de datos» rules here: the AI asked with a read-and-write token, and each round is a few KB.
            meter.once(phone.status(), runner.running, saver = false)
            kotlinx.coroutines.delay(500)
        }
        return LatencyRun(meter.log.gateway.list().filter { it.at >= from }, meter.log.internet.list().filter { it.at >= from }, meter.log.dns.list().filter { it.at >= from })
    }
}
