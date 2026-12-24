package com.zirakusa.redes

import org.junit.Assert.assertEquals
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import com.zirakusa.redes.data.AccessPoint
import com.zirakusa.redes.data.ApInfo
import com.zirakusa.redes.data.CellTech
import com.zirakusa.redes.data.Security
import com.zirakusa.redes.data.Sim
import com.zirakusa.redes.data.Status
import com.zirakusa.redes.data.WifiNow
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.redes.data.BleDevice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.zirakusa.redes.data.History
import com.zirakusa.redes.data.HostAnswer
import com.zirakusa.redes.data.Hosts
import com.zirakusa.redes.data.LatencyHosts
import com.zirakusa.redes.data.LatencyLog
import com.zirakusa.redes.data.LatencyMeter
import com.zirakusa.redes.data.Pinger
import com.zirakusa.redes.data.Reach
import com.zirakusa.redes.data.Roaming
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.MapValues
import com.zirakusa.redes.data.Phase
import com.zirakusa.redes.data.Result
import com.zirakusa.redes.data.Runner
import com.zirakusa.redes.data.Settings
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.Tab
import com.zirakusa.redes.ui.RedesApp
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every screen, painted: Velocidad (with the test's sheet), Latencia de red, Wi‑Fi cercanas (with and without permission) and Ajustes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotsTest {
    private class SteadyPinger : Pinger {
        var n = 0
        override suspend fun gateway(address: String): Double? = (n++).let { if (it % 17 == 9) null else 2.0 + (it % 5) }
        override suspend fun internet(): Double? = if (n % 23 == 11) null else 28.0 + (n * 7 % 13)
    }
    private class HomeReach : Reach {
        override suspend fun alive(ip: String) = ip.substringAfterLast('.').toInt() in setOf(5, 12, 34, 101)
        override suspend fun name(ip: String) = if (ip.endsWith(".34")) "tele-sala.lan" else ""
    }

    /** Señal (live chart, latency, roaming), the path on Velocidad, the history cards and Descubrir (Wi‑Fi and Bluetooth). */
    @Config(qualifiers = "es-w411dp-h1400dp-xhdpi")
    @Test fun signalDiscoverAndHistory() {
        var t = 1_763_700_000_000L
        val h = History(values)
        h.add(Result(0, 1_763_600_000_000, 18.2, 4.1, 41.0, 9.0, Link.CELLULAR, "Claro 4G", "UIO"))
        h.add(Result(0, 1_763_650_000_000, 92.4, 31.0, 14.0, 3.0, Link.WIFI, "DeUnaNET_5G", "UIO"))
        val runner = Runner(h, FakeServer(), Settings(values), seconds = 1)
        runBlocking { runner.run(Nets.officeStatus) }
        val roaming = Roaming(values)
        roaming.observe(Nets.office.copy(bssid = "aa:bb:cc:00:00:07", dbm = -81, mhz = 5180), t - 90_000)
        roaming.observe(Nets.office.copy(rxMbps = 780, txMbps = 650), t - 88_000)
        var wifi = Nets.office.copy(rxMbps = 780, txMbps = 650)
        val meter = LatencyMeter(SteadyPinger(), LatencyLog()) { t }
        val state = RedesState(values, runner, { Nets.officeStatus.copy(wifi = wifi, dns = listOf("192.168.0.1")) }, { Nets.crowd },
            launch = { block -> runBlocking { block() } }, roaming = roaming, meter = meter, reach = HomeReach(), model = "Teléfono de prueba", clock = { t })
        state.canName = true
        repeat(140) { i ->
            wifi = wifi.copy(dbm = -60 - (i / 10 % 4) * 3 - (i % 3)); state.refresh(); runBlocking { state.measureLatency() }; t += 2_000
        }
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        tab("Señal")
        compose.onNodeWithText("5 GHz (80 MHz)").assertExists(); compose.onNodeWithText("↓ 780 ↑ 650").assertExists()
        compose.onNodeWithText("Roaming de punto de acceso").assertExists()
        shot("signal")
        tab("Velocidad")
        compose.onNodeWithText("Teléfono de prueba").assertExists(); compose.onNodeWithText("AS27947").assertExists()
        compose.onNodeWithText("190.152.10.20").assertExists(); compose.onNodeWithText("Disponible").assertExists()
        shot("speed-path")
        state.page = Page.HISTORY
        compose.onNodeWithText("Historial de prueba de velocidad").assertExists()
        shot("history")
        state.query = "celular"
        compose.onNodeWithText("Celular · Claro 4G").assertExists(); compose.onNodeWithText("DeUnaNET_5G").assertDoesNotExist()
        state.page = Page.DISCOVER
        // Nothing starts on its own: the person taps «Buscar».
        compose.onNodeWithText("Dispositivos (0)").assertExists(); compose.onNodeWithText("Toca «Buscar» para ver los dispositivos de tu red.").assertExists()
        shot("discover-idle")
        compose.onNodeWithText("Buscar").performClick()
        compose.onNodeWithText("Dispositivos (6)").assertExists(); compose.onNodeWithText("Portal").assertExists()
        compose.onNodeWithText("Teléfono de prueba").assertExists(); compose.onNodeWithText("Yo").assertExists()
        compose.onNodeWithText("tele-sala.lan").assertExists(); compose.onNodeWithText("192.168.0.34").assertExists()
        shot("discover-wifi")
        state.bleState = BleState.NO_PERMISSION
        compose.onNodeWithText("Bluetooth").performClick()
        compose.onNodeWithText("Acceso a dispositivos cercanos").assertExists(); compose.onNodeWithText("Solicitar acceso").assertExists()
        shot("discover-ble-permission")
        state.bleState = BleState.READY
        compose.onNodeWithText("Toca «Buscar» para escuchar los dispositivos Bluetooth cercanos.").assertExists()
        compose.onNodeWithText("Buscar").performClick()
        assert(state.bleListening); compose.onNodeWithText("Detener").assertExists(); compose.onNodeWithText("Escuchando dispositivos cercanos…").assertExists()
        shot("discover-ble-listening")
        compose.onNodeWithText("Detener").performClick()
        assert(!state.bleListening); compose.onNodeWithText("Buscar").assertExists()
        state.bleSeen(BleDevice("C4:7F:00:11:22:33", "Galaxy Buds", -58, t)); state.bleSeen(BleDevice("5A:10:9E:44:55:66", "", -77, t))
        compose.onNodeWithText("Bluetooth").performClick()
        compose.onNodeWithText("Galaxy Buds").assertExists(); compose.onNodeWithText("Genérico").assertExists()
        shot("discover-bluetooth")
        // «Movimiento (beta)»: nothing until «Empezar»; then a calm room and someone walking by.
        compose.onNodeWithText("Movimiento").performClick()
        compose.onNodeWithText("BETA").assertExists(); compose.onNodeWithText("Empezar").assertExists()
        shot("discover-motion-idle")
        compose.onNodeWithText("Empezar").performClick()
        assert(state.motionOn); compose.onNodeWithText("Detener").assertExists()
        var at = t
        fun feed(vararg dbm: Int) = dbm.forEach { state.presence.feed(com.zirakusa.redes.data.Rssi(at, it)); at += 500 }
        feed(-55, -56); state.presenceTick()
        compose.onNodeWithText("Aprendiendo la señal…").assertExists()
        feed(*IntArray(24) { -55 - it % 2 }); state.presenceTick()
        compose.onNodeWithText("Sin movimiento").assertExists()
        feed(-55, -63, -50, -66, -52, -64, -49, -61); state.presenceTick()
        compose.onNodeWithText("Movimiento detectado").assertExists(); compose.onNodeWithText("Movimientos (1)").assertExists()
        shot("discover-motion")
        compose.onNodeWithText("Detener").performClick()
        assert(!state.motionOn); compose.onNodeWithText("Detenido").assertExists()
    }

    /** No Wi‑Fi yet: the empty states of Señal (no readings, no roaming) and the phone permission explained. */
    @Test fun emptyStates() {
        val state = RedesState(values, Runner(History(values), FakeServer(), Settings(values)), { Nets.mobile }, { emptyList() })
        state.refresh()
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        compose.onNodeWithText("Ver mis SIM").assertExists()
        state.phoneAsked = true
        compose.onNodeWithText("Abrir ajustes de la app").assertExists()
        tab("Señal")
        compose.onNodeWithText("Aún no se han registrado cambios en puntos de acceso").assertExists()
        shot("signal-empty")
    }

    @get:Rule val compose = createComposeRule()
    private val values = MapValues()
    /** A tab of the bottom bar, by its name. */
    private fun tab(name: String) = compose.onNode(hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

    /** «Velocidad» with the values of the owner's two screenshots: 2.4 GHz at 20 MHz, Wi‑Fi 4, two SIMs, the latency row. */
    @Config(qualifiers = "es-w411dp-h1600dp-xhdpi")
    @Test fun speedLikeTheScreenshots() {
        val t = 1_763_700_000_000L
        val rimtel = WifiNow("Rimtel", "aa:bb:cc:00:00:09", -49, 2412, 144, 4, Security.WPA2, widthMhz = 20)
        val status = Status(Link.WIFI, true, false, rimtel, addresses = listOf("192.168.1.232"), gateway = "192.168.1.1")
        val pinger = object : Pinger { override suspend fun gateway(address: String) = 9.0; override suspend fun internet() = 39.0 }
        val meter = LatencyMeter(pinger, LatencyLog()) { t }
        val state = RedesState(values, Runner(History(values), FakeServer(), Settings(values)), { status },
            { listOf(AccessPoint("Rimtel", "aa:bb:cc:00:00:09", 2412, -49, Security.WPA2, 20), AccessPoint("Lejos", "44:00:00:00:00:01", 2412, -92, Security.WPA2, 20)) },
            cells = { listOf(Sim(1, "Claro EC", CellTech.G4, -97), Sim(2, "Movistar", CellTech.G4_PLUS, -93)) }, meter = meter,
            launch = { block -> runBlocking { block() } }, model = "Teléfono de prueba", clock = { t })
        state.canName = true; state.canScan = true; state.canPhone = true; state.refresh(); runBlocking { state.measureLatency() }
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        compose.onNodeWithText("Teléfono de prueba").assertExists(); compose.onNodeWithText("192.168.1.232").assertExists()
        compose.onNodeWithText("Justo").assertExists(); compose.onNodeWithText("Espectro").assertExists()
        compose.onNodeWithText("SIM 1").assertExists(); compose.onNodeWithText("SIM 2").assertExists()
        compose.onNodeWithText("Latencia de red").assertExists(); compose.onNodeWithText("9 ms").assertExists(); compose.onNodeWithText("39 ms").assertExists()
        shot("speed-like-screenshots")
        compose.onNodeWithText("Todos los resultados").performClick()
        compose.onNodeWithText("Aún no hay pruebas. Toca «Iniciar prueba de velocidad».").assertExists()
    }

    /** «Velocidad» after a test, as in the owner's design: the dial, the four figures and what it is good for; also dark and with large letters. */
    @Config(qualifiers = "es-w411dp-h1100dp-xhdpi")
    @Test fun speedDial() {
        val status = Status(Link.WIFI, true, false, WifiNow("Casa", "aa:bb:cc:00:00:09", -49, 5180, 866, 5, Security.WPA2, widthMhz = 80), addresses = listOf("192.168.1.41"), gateway = "192.168.1.1")
        val state = RedesState(values, Runner(History(values), FakeServer(), Settings(values)), { status }, { emptyList() }, model = "Infinix X6873")
        state.canName = true; state.refresh()
        // Just measured: only the test itself writes these.
        fun <T : Any> put(name: String, value: T) = RedesState::class.java.getDeclaredMethod(name, value.javaClass).apply { isAccessible = true }.invoke(state, value)
        put("setLast", Result(0, 1_763_700_000_000, 231.0, 21.9, 58.0, 22.0, Link.WIFI, "Casa", "UIO"))
        put("setOrigin", com.zirakusa.redes.data.Origin("UIO", "2001:db8:c1aa:8010:bf12:1b6a:e001:5d8", ""))
        var mode by androidx.compose.runtime.mutableStateOf(com.zirakusa.redes.ui.theme.ThemeMode.LIGHT); var font by androidx.compose.runtime.mutableStateOf(1f)
        compose.setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, font)) {
                RedesTheme(mode, state.accent) { RedesApp(state) }
            }
        }
        compose.onAllNodesWithText("231").assertCountEquals(2)                                  // the dial and its figure
        listOf("21,9", "58", "22").forEach { compose.onNodeWithText(it).assertExists() }
        listOf("✓ Navegar", "✓ Video 4K", "✗ Juegos en línea").forEach { compose.onNodeWithText(it).assertExists() }
        shot("speed-dial")
        mode = com.zirakusa.redes.ui.theme.ThemeMode.BLACK; shot("speed-dial-dark")
        mode = com.zirakusa.redes.ui.theme.ThemeMode.LIGHT; font = 1.5f; shot("speed-dial-large")
    }

    /** «Señal» with the owner's screenshots: Wi‑Fi (Señal, Rendimiento, Latencia), Celular with two SIMs, and the floor plan. */
    @Config(qualifiers = "es-w411dp-h1400dp-xhdpi")
    @Test fun signalLikeTheScreenshots() {
        var t = 1_763_700_000_000L
        val rimtel = WifiNow("Rimtel", "46:93:60:29:ea:57", -53, 2412, 117, 4, Security.WPA2, widthMhz = 20, rxMbps = 117, txMbps = 78)
        var wifi = rimtel
        val status = { Status(Link.WIFI, true, false, wifi, addresses = listOf("192.168.1.232"), gateway = "192.168.1.1") }
        var n = 0
        val pinger = object : Pinger {
            override suspend fun gateway(address: String) = 4.0 + (n++ % 3)
            override suspend fun internet() = 60.0 + (n * 7 % 30)
        }
        val meter = LatencyMeter(pinger, LatencyLog()) { t }
        var claro = -97
        val h = History(values)
        h.add(Result(0, t - 3_600_000, 41.5, 12.2, 38.0, 6.0, Link.WIFI, "Rimtel", "UIO"))
        val state = RedesState(values, Runner(h, FakeServer(), Settings(values)), status, { emptyList() },
            cells = { listOf(Sim(1, "Claro EC", CellTech.G4, claro), Sim(2, "Movistar", CellTech.G4_PLUS, -90)) }, meter = meter,
            launch = { block -> runBlocking { block() } }, model = "Teléfono de prueba", clock = { t })
        state.canName = true; state.canPhone = true
        repeat(100) { i -> wifi = rimtel.copy(dbm = if (i < 60) -50 else -53 - i % 3); claro = -96 - i / 30; state.refresh(); runBlocking { state.measureLatency() }; t += 2_000 }
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        tab("Señal")
        compose.onNodeWithText("Intensidad de señal").assertExists(); compose.onNodeWithText("2,4 GHz (20 MHz)").assertExists()
        compose.onNodeWithText("46:93:60:29:EA:57").assertExists(); compose.onNodeWithText("CONECTADA").assertExists()
        shot("signal-wifi")
        compose.onNodeWithText("Rendimiento").performClick()
        compose.onNodeWithText("1 prueba en esta red", substring = true).assertExists()
        shot("signal-performance")
        compose.onNodeWithText("Latencia").performClick()
        compose.onNodeWithText("Puerta de enlace de red").assertExists(); compose.onNodeWithText("speed.cloudflare.com").assertExists()
        shot("signal-latency")
        compose.onNodeWithText("Celular").performClick()
        compose.onNodeWithText("Claro EC").assertExists(); compose.onNodeWithText("Regular").assertExists(); compose.onNodeWithText("Buena").assertExists()
        shot("signal-cell")
        compose.onNodeWithText("Plano de planta").performClick()
        compose.onNodeWithText("Crear nueva exploración").assertExists()
        compose.onNodeWithText("Camina por la casa", substring = true).assertExists()
        // «Crear nueva exploración»: first the camera is explained; without it, the map fills the screen.
        compose.onNodeWithText("Crear nueva exploración").performClick()
        compose.onNodeWithText("Usar la cámara").assertExists(); compose.onNodeWithText("Permitir cámara").assertExists()
        shot("survey-permission")
        compose.onNodeWithText("Seguir sin cámara").performClick()
        compose.onNodeWithText("Hecho").assertIsNotEnabled()
        // A walk: north, then east, then back south, the signal falling on the way.
        listOf(0f, 0f, 0f, 0f, 1.57f, 1.57f, 1.57f, 1.57f, 1.57f, 3.14f, 3.14f, 3.14f).forEachIndexed { i, h ->
            wifi = rimtel.copy(dbm = -48 - i * 3); state.refresh(); state.heading = h; state.stepTaken()
        }
        compose.onNodeWithText("12 pasos · 8 m").assertExists(); compose.onNodeWithText("-81 dBm", substring = true).assertExists()
        shot("survey-walk")
        compose.onNodeWithText("Hecho").performClick()
        assertEquals(1, state.surveys.size); assertEquals("Exploración 1", state.surveys[0].name); assertEquals("Rimtel", state.surveys[0].ssid)
        compose.onNodeWithText("Exploración 1").assertExists(); compose.onNodeWithText("Compartir").assertExists()
        wifi = rimtel; state.refresh()
        // «Agregar lugar» keeps the signal of now under a name (the dialog is a window of its own; PlacesTest covers the rules).
        assertTrue(state.addPlace("Sala"))
        wifi = rimtel.copy(dbm = -84); state.refresh(); assertTrue(state.addPlace("Patio"))
        compose.onNodeWithText("Sala").assertExists(); compose.onNodeWithText("-84 dBm").assertExists()
        compose.onNodeWithText("Señal débil en Patio", substring = true).assertExists()
        compose.onNodeWithText("Lugares medidos").assertExists()
        shot("signal-floor-plan")
        compose.onNodeWithText("Eliminar").performClick()
        compose.onNodeWithText("¿Eliminar «Exploración 1»?").assertExists()
    }

    /** «Latencia de red» like the owner's screenshots: a tap on the card measures now; ⋮ adds a host or edits the list. */
    @Test fun latencyPage() {
        val t = 1_763_700_000_000L
        var n = 0
        val pinger = object : Pinger {
            override suspend fun gateway(address: String) = 2.0 + (n++ % 4)
            override suspend fun internet() = 39.0 + (n % 5)
            override suspend fun host(name: String) = HostAnswer("172.66.0.227", 58.0 + (n % 7) * 9)
        }
        val meter = LatencyMeter(pinger, LatencyLog()) { t }
        val status = Nets.wifi.copy(gateway = "192.168.1.1")
        val state = RedesState(values, Runner(History(values), FakeServer(), Settings(values)), { status }, { emptyList() }, meter = meter,
            launch = { block -> runBlocking { block() } }, clock = { t })
        state.refresh()
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        compose.onNodeWithText("Latencia de red").performScrollTo().performClick()                // opens and measures right away
        assertEquals(Page.LATENCY, state.page); assertEquals(1, state.gatewayPings.size)
        compose.onNodeWithText("192.168.1.1").assertExists(); compose.onNodeWithText("speed.cloudflare.com").assertExists()
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Agregar nuevo").assertExists(); compose.onNodeWithText("Editar lista").assertExists()
        shot("latency-menu")
        compose.onNodeWithText("Agregar nuevo").performClick()
        compose.onNodeWithText("Agregar nuevo host").assertExists()
        compose.onNodeWithText("Guardar").assertIsNotEnabled()
        compose.onNodeWithText("Nombre del host").performTextInput("no es un host")
        compose.onNodeWithText("Escribe un nombre como ejemplo.com o una dirección IP.").assertExists()
        compose.onNodeWithText("no es un host").performTextClearance()
        compose.onNodeWithText("Nombre del host").performTextInput("https://X.com/home")
        shot("latency-add")
        compose.onNodeWithText("Guardar").performClick()
        compose.onNodeWithText("Agregar nuevo host").assertDoesNotExist()
        assertEquals(listOf("x.com", Hosts.PORTAL, Hosts.CLOUDFLARE), state.hosts)
        repeat(12) { runBlocking { state.measureLatency() } }
        compose.onNodeWithText("x.com").assertExists(); compose.onNodeWithText("172.66.0.227").assertExists()
        shot("latency")
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Editar lista").performClick()
        compose.onNodeWithText("Hecho").assertExists()
        compose.onNodeWithContentDescription("Quitar Portal").assertDoesNotExist()             // the router and Cloudflare always stay
        shot("latency-edit")
        compose.onNodeWithContentDescription("Quitar x.com").performClick()
        compose.onNodeWithText("x.com").assertDoesNotExist()
        compose.onNodeWithText("Hecho").performClick()
        compose.onNodeWithContentDescription("Más opciones").assertExists()
        assertEquals(listOf(Hosts.PORTAL, Hosts.CLOUDFLARE), LatencyHosts(values).list())
    }

    /** «Historial» empty (what goes here) and a search that finds nothing, with «Borrar búsqueda». */
    @Test fun historyEmptyStates() {
        val state = RedesState(values, Runner(History(values), FakeServer(), Settings(values)), { Nets.wifi }, { Nets.around })
        state.refresh(); state.page = Page.HISTORY
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        compose.onNodeWithText("Aún no hay pruebas").assertExists()
        shot("history-empty")
        History(values).add(Result(0, 1_763_700_000_000, 18.2, 4.1, 41.0, 9.0, Link.CELLULAR, "Claro 4G", "UIO"))
        state.reload(); state.query = "zzz"
        compose.onNodeWithText("Sin coincidencias").assertExists()
        compose.onNodeWithText("Borrar búsqueda").performClick()
        assertEquals("", state.query); compose.onNodeWithText("Claro 4G", substring = true).assertExists()
    }

    private fun shot(name: String) { compose.waitForIdle(); onView(isRoot()).captureRoboImage("build/screenshots/redes-$name.png") }

    @Test fun allScreens() {
        val h = History(values)
        h.add(Result(0, 1_763_700_000_000, 18.2, 4.1, 41.0, 9.0, Link.CELLULAR, "Claro 4G", "UIO"))
        val state = RedesState(values, Runner(h, FakeServer(), Settings(values)), { Nets.wifi }, { Nets.around })
        state.canName = true; state.refresh()
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        compose.onNodeWithText("Iniciar prueba de velocidad").assertExists(); compose.onNodeWithText("Detección automática de servidor").assertExists()
        shot("speed-home")
        // «Red» is gone: it repeated what Señal and Descubrir already show.
        compose.onAllNodes(hasText("Red") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertCountEquals(0)
        assertEquals(4, Tab.entries.size)
        // The test's sheet (like the owner's screenshots): pings, then the download's chart, then the upload with ↓ kept.
        state.progress(Phase.PING, 0.0, 0f)
        compose.onNodeWithText("Probando velocidad de Internet…").assertExists()
        listOf(40.0, 21.0, 19.0, 24.0, 20.0).forEachIndexed { i, ms -> state.progress(Phase.PING, ms, (i + 1) / 11f) }
        state.progress(Phase.PING, 21.0, 1f)
        compose.onNodeWithText("Latencia 21 ms").assertExists(); compose.onNodeWithText("Fluctuación 4 ms").assertExists()
        listOf(40.0, 95.0, 140.0, 170.0, 182.0, 176.0, 187.0).forEachIndexed { i, v -> state.progress(Phase.DOWNLOAD, v, 0.1f * i) }
        compose.onNodeWithText("Descargar").assertExists(); compose.onAllNodesWithText("187").onFirst().assertExists(); compose.onNodeWithText("↑ --- Mbps").assertExists()
        shot("speed-running")
        listOf(10.0, 32.0, 41.0, 44.0).forEachIndexed { i, v -> state.progress(Phase.UPLOAD, v, 0.2f * i) }
        compose.onNodeWithText("Subir").assertExists(); compose.onNodeWithText("↓ 187 Mbps").assertExists(); compose.onNodeWithText("↑ 44,0 Mbps").assertExists()
        shot("speed-running-upload")
        // ✕ on a test the AI started (none to stop from here): the sheet hides until the next one.
        compose.onNodeWithContentDescription("Detener la prueba").performClick()
        compose.onNodeWithText("Probando velocidad de Internet…").assertDoesNotExist()
        state.progress(Phase.DONE, 0.0, 1f)
        tab("Escanear")
        compose.onNodeWithText("Permitir").assertExists()
        state.canScan = true
        compose.onNodeWithText("Todos (5)").assertExists(); compose.onNodeWithText("CONECTADA").assertExists()
        compose.onNodeWithText("11:00:00:00:00:01").assertExists()
        shot("nearby")
        compose.onNodeWithText("Salud del canal").performClick()
        compose.onNodeWithText("Cambia tu router al canal 1: hay menos redes que estorben.").assertExists()
        compose.onNodeWithText("Tu canal").assertExists(); compose.onAllNodesWithText("Recomendado").onFirst().assertExists()
        shot("channel-health")
        state.page = Page.SETTINGS
        compose.onNodeWithText("Ahorro de datos").assertExists()
        shot("settings")
    }

    /** The spectrum (5 GHz with your 80 MHz network, 2.4 GHz, empty 6 GHz) and the speed factors, on a tall phone to see them whole. */
    @Config(qualifiers = "es-w411dp-h1400dp-xhdpi")
    @Test fun spectrumAndFactors() {
        val crowd = Nets.crowd.mapIndexed { i, ap -> if (i == 0) ap.copy(info = ApInfo(5, 2, 7, 31, 20)) else ap }
        val state = RedesState(values, Runner(History(values), FakeServer(), Settings(values)), { Nets.officeStatus }, { crowd }, cells = { Nets.sims })
        state.canName = true; state.canScan = true; state.canPhone = true; state.refresh()
        compose.setContent { RedesTheme(state.themeMode, state.accent) { RedesApp(state) } }
        compose.onNodeWithText("Factores de velocidad del Wi‑Fi").assertExists(); compose.onNodeWithText("Justo").assertExists()
        compose.onNodeWithText("SIM 2").assertExists()
        shot("factors")
        tab("Escanear")
        compose.onNodeWithText("5 GHz (7)").assertExists(); compose.onNodeWithText("CONECTADA").assertExists()
        shot("spectrum-5")
        compose.onNodeWithText("2,4 GHz (5)").performClick()
        compose.onNodeWithText("Canal 1 · 40 MHz · 2,4 GHz").assertExists(); compose.onNodeWithText("-66 dBm").assertExists()
        shot("spectrum-24")
        compose.onNodeWithText("6 GHz (0)").performClick()
        compose.onNodeWithText("No se ven redes en 6 GHz.").assertExists()
        shot("spectrum-6")
        // The access point's page: everything its beacon says, and «Editar» names it on this phone.
        state.openAp(crowd[0])
        compose.onNodeWithText("Wi‑Fi 5 (802.11ac) · 2x2 MIMO").assertExists(); compose.onNodeWithText("867 Mbps").assertExists()
        compose.onNodeWithText("31 %").assertExists(); compose.onNodeWithText("20 dBm").assertExists(); compose.onNodeWithText("157 · 5785 MHz").assertExists()
        compose.onNodeWithText("Editar").assertExists()
        shot("access-point")
        state.renameAp(crowd[0].bssid, "Router de la oficina")
        compose.onNodeWithText("Router de la oficina").assertExists()
        state.openAp(crowd[1])
        compose.onAllNodesWithText("No lo anuncia").onFirst().assertExists()
    }
}
