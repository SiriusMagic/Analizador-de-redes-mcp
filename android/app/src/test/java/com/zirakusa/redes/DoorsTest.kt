package com.zirakusa.redes

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.redes.data.Ask
import com.zirakusa.redes.data.Asked
import com.zirakusa.redes.data.History
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.MapValues
import com.zirakusa.redes.data.Requests
import com.zirakusa.redes.data.Runner
import com.zirakusa.redes.data.Secrets
import com.zirakusa.redes.data.Settings
import com.zirakusa.redes.data.SharedValues
import com.zirakusa.redes.data.Status
import com.zirakusa.redes.mcp.LiveData
import com.zirakusa.redes.mcp.NetTools
import com.zirakusa.redes.ui.AskEnd
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesApp
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Attacks on every door of Redes 1.0.2: what the AI asks, other apps' orders, what leaves and the update. The port's own rules: PeerWindowTest and PeerTest. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
class DoorsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private val values by lazy { SharedValues(app) }
    private val speed = Ask(NetTools.SPEED_TEST, """{"network":"Claro 4G","link":"${Link.CELLULAR.key}"}""")

    @Before fun start() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @Test fun theNotificationSaysNothingAndHasNoButtons() {
        assertEquals(Asked.WAITING, LiveData(app).ask(speed))
        val n = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertNull(n.actions); assertFalse(n.extras.toString().contains("Claro"))
        val opens = shadowOf(n.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, opens.component!!.className); assertEquals(setOf(MainActivity.ASK), opens.extras!!.keySet())
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS); assertEquals(Asked.SILENT, LiveData(app).ask(speed.copy(args = "{}")))
    }

    @Test fun fewRequestsAtATime() {
        val r = Requests(MapValues()) { 1_000L }
        for (i in 1..Requests.PENDING) assertNotNull(r.add(speed.copy(args = "$i"))); assertNull(r.add(speed.copy(args = "x")))
    }

    @Test fun theTestRunsOnlyAfterTheTapAndOnThatNetwork() {
        val kv = MapValues(); var now: Status = Nets.mobile; val history = History(kv)
        val state = RedesState(kv, Runner(history, FakeServer(), Settings(kv), seconds = 1), { now }, launch = { block -> runBlocking { block() } }); state.refresh()
        val ends = mutableListOf<AskEnd>(); state.asks.onEnd = { ends += it }
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        val first = Requests(kv).add(speed)!!; compose.onNodeWithText("Confirmar").assertDoesNotExist()
        state.asks.review(first.id); compose.waitForIdle()
        compose.onNodeWithText("Claro 4G · hasta", substring = true).assertIsDisplayed(); assertTrue(history.list().isEmpty())
        compose.onNodeWithText("No").performClick(); compose.waitForIdle(); assertTrue(history.list().isEmpty()); assertNull(Requests(kv).get(first.id))
        // Another network than the one it was asked on: nothing.
        val second = Requests(kv).add(speed)!!; state.asks.review(second.id); val seen = state.asks.shown!!
        now = Nets.wifi; state.answer(seen, true); assertTrue(history.list().isEmpty()); assertEquals(AskEnd.CHANGED, ends.last())
        now = Nets.mobile; val third = Requests(kv).add(speed.copy(kind = "network_open_port")); if (third != null) { state.asks.review(third.id); assertNull(state.asks.shown) }
        val last = Requests(kv).add(speed)!!; state.asks.review(last.id); state.answer(state.asks.shown!!, true); assertEquals(1, history.list().size)
        state.asks.review(last.id); assertNull(state.asks.shown); assertEquals(1, history.list().size)
    }

    /** Only created, not shown: on screen Redes measures latency, and tests use no internet. No tool opens the port, searches the network or checks a device, and what another app sends only shows something. */
    @Test fun nobodyOpensThePortNorSearchesFromOutside() {
        val open = NetTools.tools.filter { it.write }.map { it.name }; assertEquals(listOf("network_speed_test", "network_latency_test"), open)
        assertEquals(setOf("allow_mobile", "count"), NetTools.tools.filter { it.write }.flatMap { it.schema.getJSONObject("properties").keys().asSequence().toList() }.toSet())
        values.put("asked_notifications", "1"); assertEquals(Asked.WAITING, LiveData(app).ask(speed)); val id = Requests(values).pending().single().id
        for (i in listOf(Intent(), Intent("com.zirakusa.gatewayhub.action.APP").putExtra("page", "LAN_SPEED").putExtra("open", true).putExtra("host", "10.0.0.1"),
            Intent().putExtra(MainActivity.ASK, "x"), Intent().putExtra(HubAsk.OPEN, true), Intent().putExtra(MainActivity.ASK, id).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY),
            Intent().putExtra(MainActivity.ASK, id).putExtra("confirm", true))) {
            // This phone isn't on «Claro 4G» any more: opening the right request drops it, and never runs it.
            val waiting = if (i.hasExtra("confirm")) 0 else 1
            val c = Robolectric.buildActivity(MainActivity::class.java, i.setClass(app, MainActivity::class.java)).create(); ShadowLooper.idleMainLooper()
            val s = MainActivity::class.java.getDeclaredField("state").apply { isAccessible = true }.get(c.get()) as RedesState
            assertFalse(s.door.open); assertTrue(s.page == Page.MAIN || s.page == Page.SETTINGS); assertTrue(Live.lan.devices.isEmpty()); assertNull(s.phase)
            assertFalse(HubIpc.enabled); assertEquals(waiting, Requests(values).pending().size); assertTrue(History(values).list().isEmpty()); c.destroy()
        }
    }

    /** A key somebody put in the name of a network does not leave; usual names do. */
    @Test fun namesLeaveWithoutKeys() {
        assertFalse("48392017" in Secrets.mask("Casa clave 48392017"))
        for (n in listOf("Casa", "Claro 4G", "DeUnaNET_5G", "Familia Pérez", "TP-Link_2.4", "MANUEL_5GHz", "Pixel 8")) assertEquals(n, Secrets.mask(n))
    }

    /** Coming from 1.0.1 with the switch on: off, said once, and only the person turns it on. */
    @Test fun theUpdateTurnsItOff() {
        app.getSharedPreferences("hub_ipc", 0).edit().clear().putBoolean("enabled", true).commit()
        HubIpc.javaClass.getDeclaredField("prefs").apply { isAccessible = true }.set(HubIpc, null)
        HubIpc.load(app); assertFalse(HubIpc.enabled); assertNotNull(HubIpc.notice)
        val kv = MapValues(); val state = RedesState(kv, Runner(History(kv), FakeServer(), Settings(kv)), { Nets.wifi }); compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        compose.onNodeWithText("Entendido").performClick(); compose.waitForIdle(); assertNull(HubIpc.notice)
        state.openHub = true; state.page = Page.SETTINGS; compose.waitForIdle()
        compose.onNodeWithText("Solo tú puedes encenderlo", substring = true).assertExists(); assertFalse(HubIpc.enabled)
    }
}
