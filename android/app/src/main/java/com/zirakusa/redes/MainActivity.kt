package com.zirakusa.redes

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.IntentFilter
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.SideEffect
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.zirakusa.redes.data.SharedValues
import com.zirakusa.redes.mcp.McpMode
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.data.SurveyStore
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesApp
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.Tab
import com.zirakusa.redes.ui.theme.RedesColors
import com.zirakusa.redes.ui.theme.RedesTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.zirakusa.familia.Languages
import com.zirakusa.familia.hub.HubAsk
import com.zirakusa.familia.hub.HubIpc
import com.zirakusa.redes.ui.AskEnd
import androidx.compose.runtime.snapshotFlow

/** Creates the state, reads the connection every 2 s while open, asks for the Wi‑Fi permissions and does what the screens ask. */
class MainActivity : ComponentActivity() {
    /** Ajustes › Idioma (family module, as in Stone). */
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(Languages.wrap(newBase))

    private lateinit var state: RedesState
    private lateinit var phone: Phone
    private val allow = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions(); phone.scan(); state.refresh() }
    private val askPhone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { state.phoneAsked = !it; permissions(); state.refresh() }
    private val askBle = registerForActivityResult(ActivityResultContracts.RequestPermission()) { permissions() }
    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { state.cameraAsked = !it; permissions() }
    private lateinit var motion: Motion
    private lateinit var ble: Ble
    private lateinit var presence: PresenceWatch
    private lateinit var peers: Peers
    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(this, R.string.notices_permission, Toast.LENGTH_LONG).show()
        state.changeNotices(granted); Notices.apply(this)
    }
    private val askAsks = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val scans = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = state.refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppIcon.load(this)
        enableEdgeToEdge()
        phone = Phone(this)
        val values = SharedValues(this)
        val runner = Tests.runner(values)
        ble = Ble(this)
        motion = Motion(this)
        state = RedesState(values, runner, phone::status, phone::lastScan, launch = { block -> lifecycleScope.launch { block() } }, cells = phone::sims,
            signalLog = Live.signal, roaming = Live.roaming(values), meter = Live.latency, reach = Local, model = phone.model(),
            surveyStore = SurveyStore(java.io.File(filesDir, "surveys")), presence = Live.presence,
            voices = Voices(this), probe = Local, devicePinger = Local, lan = Live.lan, dial = Peers::dial)
        peers = Peers(this, phone.model()) { runOnUiThread(::door) }
        Notices.apply(this)
        presence = PresenceWatch(this, phone, Live.presence)
        runner.listener = { p, v, f -> runOnUiThread { state.progress(p, v, f) } }
        McpMode.onChanged = { state.reload() }
        McpMode.load(this)
        HubIpc.load(this)
        state.asks.onDecided = { AskNotes.cancel(this, it) }
        state.asks.onEnd = { if (it != AskEnd.DONE) Toast.makeText(this, if (it == AskEnd.CHANGED) R.string.ask_changed else R.string.ask_gone, Toast.LENGTH_LONG).show() }
        lifecycleScope.launch { snapshotFlow { HubIpc.enabled }.collect { if (it) askNotifications() } }
        val actions = AppActions(allowWifi = ::askWifi, scan = { if (!phone.scan()) Toast.makeText(this, R.string.scan_later, Toast.LENGTH_SHORT).show() },
            allowPhone = { askPhone.launch(Manifest.permission.READ_PHONE_STATE) },
            appSettings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) },
            allowBle = { askBle.launch(ble.permission) },
            bleStart = { state.bleClear(); ble.start { d -> runOnUiThread { state.bleSeen(d) } } }, bleStop = { ble.stop() },
            presenceStart = { Live.presenceRunning = true; presence.start { state.presenceTick() } },
            presenceStop = { presence.stop(); Live.presenceRunning = false; state.presenceTick() },
            allowCamera = { askCamera.launch(Manifest.permission.CAMERA) },
            startMotion = { heading, step -> motion.start(heading, step) }, stopMotion = { motion.stop() },
            shareSurvey = { SurveyShare.share(this, it) },
            lanLook = { look(it, fresh = true) },
            lanStop = { peers.leave(); door() },
            lanOpen = { peers.open(it); door() },
            lanClose = { peers.close(); door() },
            notices = ::setNotices,
            shareText = { text -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) })
        ContextCompat.registerReceiver(this, scans, IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        // Every 2 s while open: the connection (and the signal and roaming readings); latency only while «Velocidad» or «Señal» is
        // shown, and each second on «Latencia de red» (with the hosts the person added).
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) {
            state.refresh(); state.bleState = ble.state()
            if (((state.tab == Tab.SIGNAL || state.tab == Tab.SPEED) && state.page == Page.MAIN) || state.page == Page.LATENCY) launch { state.measureLatency() }
            // While exploring, every second: each step notes the signal of that moment.
            delay(if (state.page == Page.SURVEY || state.page == Page.LATENCY) 1_000 else 2_000)
        } } }
        if (savedInstanceState == null) handle(intent)
        setContent {
            RedesTheme(state.themeMode, state.accent) {
                val light = RedesColors.isLight
                SideEffect { WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } }
                BackHandler(state.page != Page.MAIN || state.tab != Tab.SPEED) {
                    when (state.page) { Page.SETTINGS, Page.DISCOVER, Page.HISTORY, Page.SURVEY, Page.ACCESS_POINT, Page.LATENCY, Page.DEVICE, Page.LAN_SPEED,
                        Page.AP_COMPARE, Page.CHANNEL -> state.page = Page.MAIN
                        Page.MAIN -> state.tab = Tab.SPEED }
                }
                RedesApp(state, actions)
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    /**
     * Any app can open this screen with whatever it likes in its [intent]. Only two things are read, and both just show
     * something: a request of Arka's by its number, and the page of the connection. Nothing here opens a port, looks for
     * devices, tests or answers. An order opened again from the recent apps is an old one.
     */
    private fun handle(intent: Intent?) {
        if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra(ASK)?.let { intent.removeExtra(ASK); state.asks.review(it); return }
        // Never away from a walk: its points would be lost.
        if (HubAsk.opens(intent)) { intent.removeExtra(HubAsk.OPEN); if (state.page != Page.SURVEY) { state.openHub = true; state.page = Page.SETTINGS } }
    }

    /** Arka's questions need notifications (Android 13+): asked once, when the person turns the connection on. */
    private fun askNotifications() {
        val values = SharedValues(this)
        if (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || values.get(ASKED) != null) return
        values.put(ASKED, "1")
        askAsks.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onResume() {
        super.onResume(); HubIpc.refresh(); permissions(); state.reload(); phone.scan()
        // Only the search for other phones comes back; the port of «Entre dispositivos» stays closed until a new tap.
        if (state.page == Page.LAN_SPEED) com.zirakusa.redes.data.Lan.own(phone.status())?.let { look(it, fresh = false) }
    }
    // Leaving the app closes the port of «Entre dispositivos», if it was open, and stops the search.
    override fun onPause() { peers.leave(); state.clearPeers(); door(); ble.stop(); state.bleListening = false; presence.stop(); Live.presenceRunning = false; state.motionOn = false; super.onPause() }
    override fun onDestroy() { unregisterReceiver(scans); peers.leave(); super.onDestroy() }

    /** «Entre dispositivos»: looks for other phones (no port), and copies what the port is doing for the screen. */
    private fun look(own: String, fresh: Boolean) {
        peers.look(own, fresh, { p -> runOnUiThread { state.peerFound(p) } }, { name -> runOnUiThread { state.peerLost(name) } }); door()
    }
    private fun door() { state.door = peers.door() }

    /**
     * «Avisos de conexión»: on Android 13+ they need the notifications permission, asked only when the person turns
     * them on here (never at start).
     */
    private fun setNotices(on: Boolean) {
        if (on && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS); return
        }
        state.changeNotices(on); Notices.apply(this)
    }

    private fun permissions() {
        state.canName = phone.canName(); state.canScan = phone.canScan(); state.canPhone = phone.canPhone()
        state.canCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED; state.bleState = ble.state()
    }

    private fun askWifi() = allow.launch(buildList {
        add(Manifest.permission.ACCESS_COARSE_LOCATION); add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    }.toTypedArray())

    companion object {
        /** The number of a request of Arka's, from its notification. */
        const val ASK = "ask"
        private const val ASKED = "asked_notifications"
    }
}
