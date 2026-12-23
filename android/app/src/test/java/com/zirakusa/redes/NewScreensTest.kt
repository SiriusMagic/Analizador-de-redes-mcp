package com.zirakusa.redes

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.redes.data.DeviceKind
import com.zirakusa.redes.data.History
import com.zirakusa.redes.data.LanHint
import com.zirakusa.redes.data.LanResult
import com.zirakusa.redes.data.LanVoices
import com.zirakusa.redes.data.MapValues
import com.zirakusa.redes.data.Peer
import com.zirakusa.redes.data.PeerDial
import com.zirakusa.redes.data.PeerDoor
import com.zirakusa.redes.data.PeerEnd
import com.zirakusa.redes.data.PeerLink
import com.zirakusa.redes.data.PeerProtocol
import com.zirakusa.redes.data.Reach
import com.zirakusa.redes.data.Runner
import com.zirakusa.redes.data.Settings
import com.zirakusa.redes.data.Source
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesApp
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.PipedInputStream
import java.io.PipedOutputStream

/** The pages of 1.0.0, painted and tapped: a device's page (ping, common ports), «Entre dispositivos» and «Comparar». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h1400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NewScreensTest {
    @get:Rule val compose = createComposeRule()
    private val values = MapValues()
    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).captureRoboImage("build/screenshots/redes-$name.png") }

    private class HomeReach : Reach {
        override suspend fun alive(ip: String) = ip.substringAfterLast('.').toInt() in setOf(40, 77)
        override suspend fun name(ip: String) = ""
    }
    private class HomeVoices : LanVoices {
        override suspend fun mdns(ms: Long) = listOf(LanHint("192.168.1.40", Source.MDNS, "Impresora Sala", DeviceKind.PRINTER, "_ipp._tcp :631"))
        override suspend fun netbios(ip: String) = if (ip.endsWith(".77")) LanHint(ip, Source.NETBIOS, "LAPTOP-ANA", null, "CASA") else null
    }
    private class Pipes : PeerDial {
        override fun open(): PeerLink {
            val a = PipedOutputStream(); val ai = PipedInputStream(a, 1 shl 16); val b = PipedOutputStream(); val bi = PipedInputStream(b, 1 shl 16)
            Thread { runCatching { PeerProtocol.serve(ai, b) }; runCatching { b.close() } }.apply { isDaemon = true }.start()
            return PeerLink(bi, a) { runCatching { a.close() }; runCatching { bi.close() } }
        }
    }

    private fun state(): RedesState {
        val runner = Runner(History(values), FakeServer(), Settings(values), seconds = 1)
        return RedesState(values, runner, { Nets.wifi }, { Nets.around + com.zirakusa.redes.data.AccessPoint("Casa", "aa:bb:cc:00:00:09", 5180, -45,
            com.zirakusa.redes.data.Security.WPA2, 80, 5210) }, launch = { block -> runBlocking { block() } }, reach = HomeReach(), model = "Teléfono de prueba",
            voices = HomeVoices(), probe = { _, port -> port == 631 || port == 80 }, devicePinger = { 3.0 }, dial = { _, _ -> Pipes() })
    }

    @Test fun devicePage() {
        val s = state(); s.refresh()
        compose.setContent { RedesTheme(s.themeMode, s.accent) { RedesApp(s) } }
        s.page = Page.DISCOVER
        compose.onNodeWithText("Buscar").performClick()
        compose.onNodeWithText("Impresora Sala").assertExists(); compose.onNodeWithText("LAPTOP-ANA").assertExists()
        compose.onNodeWithText("Impresora Sala").performClick()
        assertEquals(Page.DEVICE, s.page)
        compose.onNodeWithText("_ipp._tcp :631", substring = true).assertExists()
        compose.onNodeWithText("Revisar puertos comunes (23)").performClick()
        compose.onNodeWithText("ipp").assertExists(); compose.onNodeWithText("http").assertExists()
        compose.onNodeWithText("Hacer ping (10 veces)").performClick()
        compose.onNodeWithText("0 %").assertExists()
        shot("device")
        compose.onNodeWithText("Revisar puertos comunes (23)").performClick()                       // too soon: says so, checks nothing
        compose.onNodeWithText("Espera", substring = true).assertExists()
        assertTrue(Live.lan.devices.isEmpty())                                                     // the test's own memory, not the app's
        assertEquals(listOf(80, 631), s.lan.note("192.168.1.40")!!.ports!!.open)
    }

    /** On a metered network «Iniciar» asks first; «Cancelar» runs nothing, «No volver a preguntar» is remembered. */
    @Test fun meteredWarningAndShare() {
        val runner = Runner(History(values), FakeServer(), Settings(values), seconds = 1)
        val s = RedesState(values, runner, { Nets.mobile }, launch = { block -> runBlocking { block() } })
        s.refresh()
        var shared = ""
        compose.setContent { RedesTheme(s.themeMode, s.accent) { RedesApp(s, AppActions(shareText = { shared = it })) } }
        compose.onNodeWithText("Iniciar prueba de velocidad").performClick()
        compose.onNodeWithText("Red con datos limitados").assertExists()
        shot("metered")
        compose.onNodeWithText("Cancelar").performClick()
        assertTrue(s.results.isEmpty())
        compose.onNodeWithText("Iniciar prueba de velocidad").performClick()
        compose.onNodeWithText("No volver a preguntar").performClick()
        compose.onNodeWithText("Probar igual").performClick()
        compose.waitUntil(20_000) { s.results.isNotEmpty() }
        assertTrue(Settings(values).meteredOk)
        compose.onNodeWithText("Compartir resultado").performClick()
        assertTrue(shared.startsWith("Redes · ") && "Mbps" in shared)
    }

    @Test fun betweenPhonesAndCompare() {
        val s = state(); s.refresh()
        var looking: String? = null; var opened = 0
        val actions = AppActions(lanLook = { looking = it }, lanStop = { looking = null; s.door = PeerDoor() },
            lanOpen = { assertEquals("192.168.1.23", it); opened++; s.door = PeerDoor(41234, 104_200) }, lanClose = { s.door = PeerDoor(end = PeerEnd.PERSON) })
        compose.setContent { RedesTheme(s.themeMode, s.accent) { RedesApp(s, actions) } }
        s.page = Page.LAN_SPEED
        compose.waitForIdle()
        assertEquals("192.168.1.23", looking); assertEquals(0, opened)                             // opening the page only looks: no port
        compose.onNodeWithText("Puerto cerrado").assertExists(); compose.onNodeWithText("192.168.1.23:", substring = true).assertDoesNotExist()
        shot("lan-closed")
        compose.onNodeWithText("Permitir que otro teléfono mida").performClick()
        assertEquals(1, opened)
        compose.onNodeWithText("192.168.1.23:41234").assertExists(); compose.onNodeWithText("Se cierra solo en 1:45").assertExists()
        compose.onNodeWithText("Puerto cerrado").assertDoesNotExist()
        shot("lan-open")
        s.door = PeerDoor(41234, 170_000, "192.168.1.30", measuring = true)
        compose.onNodeWithText("Midiendo con 192.168.1.30. Se cierra al terminar o, como mucho, en 2:50.").assertExists()
        compose.onNodeWithText("Cerrar puerto").performClick()
        compose.onNodeWithText("Puerto cerrado").assertExists(); compose.onNodeWithText("192.168.1.23:41234").assertDoesNotExist()
        s.door = PeerDoor(end = PeerEnd.LIMIT)                                                     // closed by itself: it says why
        compose.onNodeWithText("Se cerró: pasaron 2 minutos sin prueba.").assertExists()
        compose.onNodeWithText("Permitir que otro teléfono mida").performClick()                   // open again when the page is left
        assertEquals(2, opened)
        s.peerFound(Peer("Redes Teléfono de prueba", "192.168.1.30", 39999))
        s.peerFound(Peer("Redes Teléfono de prueba", "192.168.1.30", 40000))
        assertEquals(listOf(40000), s.peers.map { it.port })                                       // opened again: its new port, one row
        s.peerFound(Peer("Redes Otro", "192.168.1.31", 40001)); s.peerLost("Redes Otro")
        compose.onNodeWithText("Redes Otro").assertDoesNotExist()                                  // it closed its port
        compose.onNodeWithText("Redes Teléfono de prueba").performClick()
        compose.waitUntil(10_000) { s.lanResults.isNotEmpty() }
        assertTrue(s.lanResults.first().down > 0)
        shot("lan-speed")
        s.page = Page.MAIN
        compose.waitForIdle()
        assertEquals(null, looking); assertFalse(s.door.open)                                      // leaving the page stops it all
        s.openCompare()
        compose.onNodeWithText("Comparar AP").assertExists(); compose.onNodeWithText("Mejor").assertExists()
        shot("compare")
        // A channel's page from «Salud del canal».
        s.openChannel(com.zirakusa.redes.data.Band.B24, 6)
        compose.onNodeWithText("En este canal (2)").assertExists(); compose.onNodeWithText("Canales vecinos que lo pisan (1)").assertExists()
        shot("channel")
        s.page = Page.SETTINGS
        compose.onNodeWithText("Avisos de conexión").performClick()
        assertTrue(s.notices)
        assertEquals(LanResult::class, s.lanResults.first()::class)
    }
}
