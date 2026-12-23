package com.zirakusa.redes.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zirakusa.redes.data.AccessPoint
import com.zirakusa.redes.data.Hosts
import com.zirakusa.redes.data.LatencyHosts
import com.zirakusa.redes.data.ApNames
import com.zirakusa.redes.data.BleDevice
import com.zirakusa.redes.data.LiveTest
import com.zirakusa.redes.data.BleList
import com.zirakusa.redes.data.Device
import com.zirakusa.redes.data.DeviceSort
import com.zirakusa.redes.data.Devices
import com.zirakusa.redes.data.HistoryView
import com.zirakusa.redes.data.LatencyMeter
import com.zirakusa.redes.data.Reach
import com.zirakusa.redes.data.Roaming
import com.zirakusa.redes.data.Sample
import com.zirakusa.redes.data.SimSample
import com.zirakusa.redes.data.CellLog
import com.zirakusa.redes.data.Places
import com.zirakusa.redes.data.Survey
import com.zirakusa.redes.data.SurveyPoint
import com.zirakusa.redes.data.SurveyStore
import com.zirakusa.redes.data.Walk
import com.zirakusa.redes.data.SignalLog
import com.zirakusa.redes.data.Busy
import com.zirakusa.redes.data.Channels
import com.zirakusa.redes.data.History
import com.zirakusa.redes.data.KeyValues
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.Phase
import com.zirakusa.redes.data.Result
import com.zirakusa.redes.data.Runner
import com.zirakusa.redes.data.Settings
import com.zirakusa.redes.data.Sim
import com.zirakusa.redes.data.Status
import com.zirakusa.redes.data.WifiFactors
import com.zirakusa.redes.data.ApCompare
import com.zirakusa.redes.data.ApRow
import com.zirakusa.redes.data.ApTrack
import com.zirakusa.redes.data.CheckRefused
import com.zirakusa.redes.data.DeviceCheck
import com.zirakusa.redes.data.DevicePinger
import com.zirakusa.redes.data.LanHistory
import com.zirakusa.redes.data.LanMemory
import com.zirakusa.redes.data.LanResult
import com.zirakusa.redes.data.LanSpeedTest
import com.zirakusa.redes.data.LanVoices
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.Peer
import com.zirakusa.redes.data.PeerDial
import com.zirakusa.redes.data.PeerDoor
import com.zirakusa.redes.data.Ping
import com.zirakusa.redes.data.PortProbe
import com.zirakusa.redes.ui.theme.Accent
import com.zirakusa.redes.ui.theme.ThemeMode
import androidx.compose.runtime.mutableDoubleStateOf

/** The four tabs at the bottom. */
enum class Tab { SPEED, SIGNAL, NEARBY, DISCOVER }

/** What covers the tabs: nothing, Ajustes, Modo MCP, Descubrir or the whole speed history. */
enum class Page { MAIN, SETTINGS, DISCOVER, HISTORY, SURVEY, ACCESS_POINT, LATENCY, DEVICE, LAN_SPEED, AP_COMPARE, CHANNEL }

/**
 * The only owner of Redes' state: the connection now, the networks nearby, the speed test running (phase, live speed,
 * how far) and the history, and the settings. [read] and [look] ask Android; [launch] runs the test. Screens only paint.
 */
class RedesState(kv: KeyValues, private val runner: Runner, private val read: () -> Status = { Status.NONE },
    private val look: () -> List<AccessPoint> = { emptyList() }, private val launch: (suspend () -> Unit) -> Unit = {},
    private val cells: () -> List<Sim> = { emptyList() }, private val signalLog: SignalLog = SignalLog(),
    private val roaming: Roaming = Roaming(kv), private val meter: LatencyMeter? = null, private val reach: Reach? = null,
    /** «Pixel 8»: this phone, for «Yo» and the path diagram. */
    val model: String = "", private val clock: () -> Long = System::currentTimeMillis, private val surveyStore: SurveyStore = SurveyStore(null),
    /** «Descubrir › Movimiento (beta)»: the sensor the activity feeds (shared with MCP). */
    val presence: com.zirakusa.redes.data.PresenceSensor = com.zirakusa.redes.data.PresenceSensor(),
    /** «Descubrir»: mDNS, SSDP, NetBIOS and SNMP; the device page's ping and common ports; the search and checks kept for MCP. */
    private val voices: LanVoices = object : LanVoices {}, private val probe: PortProbe? = null, private val devicePinger: DevicePinger? = null,
    val lan: LanMemory = LanMemory(),
    /** «Entre dispositivos»: a connection maker to the other phone (the app's [com.zirakusa.redes.Peers.dial]). */
    private val dial: ((Peer, String) -> PeerDial)? = null) {
    private val settings = Settings(kv)
    private val latencyHosts = LatencyHosts(kv)
    private val history = History(kv)

    /** «Señal»: the readings of the last 5 minutes, the latency ones, and the access point changes. */
    var signal by mutableStateOf(emptyList<Sample>()); private set
    /** Each SIM's signal over the last minutes («Señal › Celular»). */
    var cellSignal by mutableStateOf(emptyList<SimSample>()); private set
    private val cellLog = CellLog()
    private val placeBook = Places(kv)
    private val apNames = ApNames(kv)
    /** «Escanear»: the access point whose page is open (by MAC), and the names you gave them («Editar»). */
    var apOpen by mutableStateOf<String?>(null); private set
    private var nameStamp by mutableIntStateOf(0)
    /** «Plano de planta»: the explorations kept, newest first. */
    var surveys by mutableStateOf(surveyStore.list()); private set
    /** «Señal» shows «Plano de planta» (kept here so it is still open when an exploration ends). */
    var floorPlan by mutableStateOf(false)
    private val walk = Walk()
    /** The exploration under way: its readings, the way the phone faces (radians from north) and whether it is too dark. */
    var walkPoints by mutableStateOf(emptyList<SurveyPoint>()); private set
    var walkSteps by mutableIntStateOf(0); private set
    var heading by mutableFloatStateOf(0f)
    var lowLight by mutableStateOf(false)
    private var walkStart = 0L
    /** Camera: allowed, or «Seguir sin cámara» chosen for this exploration. */
    var canCamera by mutableStateOf(false)
    var noCamera by mutableStateOf(false)
    /** The camera was asked for once and refused: the button opens the app's settings. */
    var cameraAsked by mutableStateOf(false)
    /** «Plano de planta»: the places measured, strongest first. */
    var places by mutableStateOf(placeBook.list()); private set
    var roams by mutableStateOf(roaming.list()); private set
    var gatewayPings by mutableStateOf(meter?.log?.gateway?.list().orEmpty()); private set
    var internetPings by mutableStateOf(meter?.log?.internet?.list().orEmpty()); private set
    /** «Latencia › DNS»: the phone's DNS server, when it is local. */
    var dnsPings by mutableStateOf(meter?.log?.dns?.list().orEmpty()); private set
    /** «Latencia de red»: its rows in order ([Hosts.PORTAL], [Hosts.CLOUDFLARE] and the typed hosts), their readings and addresses. */
    var hosts by mutableStateOf(latencyHosts.list()); private set
    var hostPings by mutableStateOf(meter?.log?.hostPings().orEmpty()); private set
    var hostAddresses by mutableStateOf(meter?.log?.addresses().orEmpty()); private set
    /** «Editar lista»: ⊖ to remove a typed host, ≡ to reorder, «Hecho» to finish. */
    var editingHosts by mutableStateOf(false)
    /** What Cloudflare said of you in the last test (only in memory). */
    var origin by mutableStateOf(runner.origin); private set
    /** The phone permission was asked (and maybe refused) in this run. */
    var phoneAsked by mutableStateOf(false)

    /** «Descubrir»: devices on your network and Bluetooth LE ones nearby, only in memory. */
    var devices by mutableStateOf(emptyList<Device>()); private set
    var looking by mutableStateOf(false); private set
    var looked by mutableIntStateOf(0); private set
    var deviceSort by mutableStateOf(DeviceSort.IP); private set
    var ble by mutableStateOf(emptyList<BleDevice>()); private set
    /** Whether Bluetooth can be listened to now (the activity tells). */
    var bleState by mutableStateOf(com.zirakusa.redes.BleState.UNSUPPORTED)
    /** «Descubrir › Bluetooth» listens only after the person taps «Buscar», until «Detener», leaving the tab or the app. */
    var bleListening by mutableStateOf(false)
    private var discoverJob: kotlinx.coroutines.Job? = null
    /** «Descubrir › Movimiento (beta)»: watching only after «Empezar», until «Detener», leaving the tab or the app. */
    var motionOn by mutableStateOf(false)
    var stir by mutableStateOf(presence.reading); private set
    var stirHistory by mutableStateOf(emptyList<com.zirakusa.redes.data.Rssi>()); private set
    var stirEvents by mutableStateOf(emptyList<com.zirakusa.redes.data.StirEvent>()); private set
    /** Copies what the sensor says now for the screen (after each reading). */
    fun presenceTick() { stir = presence.reading; stirHistory = presence.history; stirEvents = presence.events }
    /** «Historial de prueba de velocidad»: the search. */
    var query by mutableStateOf("")
    val found get() = HistoryView.search(results, query)

    var tab by mutableStateOf(Tab.SPEED)
    /** What Arka asks and only the person does: a speed test where data may cost money. */
    val asks = AskDesk(kv) { com.zirakusa.redes.mcp.NetTools.still(it, read()) }
    /** The person's answer to what was on the screen. */
    fun answer(ask: com.zirakusa.redes.data.Ask, yes: Boolean) = asks.decide(ask, yes) { (canTest && !runner.running).also { if (it) startTest() } }
    /** «Ajustes» opens on «Conexión IPC con Gateway Hub» (from its notification). */
    var openHub by mutableStateOf(false)

    var page by mutableStateOf(Page.MAIN)
    var status by mutableStateOf(Status.NONE); private set
    var nearby by mutableStateOf(emptyList<AccessPoint>()); private set
    /** The active SIMs, for «Factores de velocidad celular». */
    var sims by mutableStateOf(emptyList<Sim>()); private set
    var results by mutableStateOf(history.list()); private set
    /** The phase of the test running, or null. */
    var phase by mutableStateOf<Phase?>(null); private set
    var live by mutableDoubleStateOf(0.0); private set
    var fraction by mutableFloatStateOf(0f); private set
    var last by mutableStateOf<Result?>(null); private set
    /** The test running, as its sheet draws it (pings, live chart, the download once it is done). */
    var test by mutableStateOf(LiveTest()); private set
    /** «✕» on the sheet of a test the AI started (it can't be stopped from here): the sheet stays closed until the next one. */
    var sheetClosed by mutableStateOf(false)
    private var testJob: kotlinx.coroutines.Job? = null
    var failed by mutableStateOf(false); private set
    /** Android lets Redes see the Wi‑Fi's name (location) and the networks nearby. */
    var canName by mutableStateOf(false)
    var canScan by mutableStateOf(false)
    /** Android lets Redes read the SIMs (phone permission). */
    var canPhone by mutableStateOf(false)

    var saver by mutableStateOf(settings.saver); private set
    var themeMode by mutableStateOf(settings.theme?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.LIGHT); private set
    var accent by mutableStateOf(settings.accent?.let { runCatching { Accent.valueOf(it) }.getOrNull() } ?: Accent.VERDE); private set

    val advice get() = status.wifi?.let { Channels.advice(it.asAccessPoint(), nearby) }
    val factors get() = status.wifi?.let { WifiFactors.of(it, nearby) }
    val canTest get() = status.link != Link.NONE && phase == null

    fun refresh() {
        status = read(); nearby = look(); sims = cells()
        apOpen?.let { b -> nearby.firstOrNull { it.bssid.equals(b, true) }?.let { apSeen = it } }
        val now = clock()
        signalLog.add(now, status.wifi)
        signal = signalLog.recent(now, SIGNAL_WINDOW)
        cellLog.add(now, sims); cellSignal = cellLog.recent(now, SIGNAL_WINDOW)
        if (roaming.observe(status.wifi, now) != null) roams = roaming.list()
        if (apChosen != null) { apTrack.observe(now, apRows); apStamp++ }
    }

    /** One latency round, all at once (router and Internet; the typed hosts too while «Latencia de red» is open). */
    suspend fun measureLatency() {
        val m = meter ?: return
        val typed = if (page == Page.LATENCY) hosts.filterNot(Hosts::fixed) else emptyList()
        // Each answer shows as soon as it comes: the router does not wait for Cloudflare or the hosts.
        m.once(status, runner.running, settings.saver, typed) {
            gatewayPings = m.log.gateway.list(); internetPings = m.log.internet.list(); dnsPings = m.log.dns.list()
            hostPings = m.log.hostPings(); hostAddresses = m.log.addresses()
        }
    }

    /** A tap on «Latencia de red»: its page opens and a round starts right away (then one each second while it is open). */
    fun openLatency() { editingHosts = false; page = Page.LATENCY; launch { measureLatency() } }

    /** «Agregar nuevo host»: what the person typed, cleaned; a new one is knocked at once. */
    fun addHost(typed: String): Hosts.Added {
        val (added, list) = Hosts.add(hosts, typed)
        if (added == Hosts.Added.ADDED) { saveHosts(list); launch { measureLatency() } }
        return added
    }

    fun removeHost(id: String) = saveHosts(Hosts.remove(hosts, id))
    fun moveHost(from: Int, to: Int) = saveHosts(Hosts.move(hosts, from, to))

    private fun saveHosts(list: List<String>) {
        if (list == hosts) return
        hosts = list; latencyHosts.save(list)
        meter?.log?.keep(list); hostPings = meter?.log?.hostPings().orEmpty(); hostAddresses = meter?.log?.addresses().orEmpty()
    }

    /** The time on the state's clock (the screens draw the charts up to it). */
    fun now() = clock()

    /** «Agregar lugar»: the Wi‑Fi's signal here, under [name]; false when there is no name or no Wi‑Fi. */
    fun addPlace(name: String): Boolean = (placeBook.add(name, status.wifi, clock()) != null).also { places = placeBook.list() }
    fun removePlace(name: String) { placeBook.remove(name); places = placeBook.list() }

    /** Your name for an access point, or its own («Red oculta» is the screen's). */
    fun apName(ap: AccessPoint): String { nameStamp; return apNames.of(ap.bssid) ?: ap.ssid }
    fun renameAp(bssid: String, name: String) { apNames.set(bssid, name); nameStamp++ }
    fun openAp(ap: AccessPoint) { apOpen = ap.bssid; apSeen = ap; page = Page.ACCESS_POINT }
    /** The open access point as last seen (it stays even if the next scan misses it). */
    var apSeen by mutableStateOf<AccessPoint?>(null); private set

    /** «Crear nueva exploración»: a walk from here, with the signal of now as its first reading. */
    fun startSurvey() {
        walk.start(status.wifi?.dbm); walkPoints = walk.points; walkSteps = 0; walkStart = clock(); lowLight = false; noCamera = false
        page = Page.SURVEY
    }

    /** One step the way the phone faces now. */
    fun stepTaken() { walk.step(heading, status.wifi?.dbm); walkPoints = walk.points; walkSteps = walk.steps }

    /** «Hecho»: kept as [name] («Exploración 3») when it has at least two readings; false when it had too few (nothing is kept). */
    fun finishSurvey(name: String): Boolean {
        page = Page.MAIN
        if (walkPoints.size < SurveyStore.MIN_POINTS) return false
        surveyStore.save(Survey(walkStart, name, status.wifi?.ssid.orEmpty(), walkStart, walkPoints))
        surveys = surveyStore.list(); walkPoints = emptyList()
        return true
    }

    fun cancelSurvey() { page = Page.MAIN; walkPoints = emptyList() }
    fun removeSurvey(id: Long) { surveyStore.remove(id); surveys = surveyStore.list() }

    fun clearRoaming() { roaming.clear(); roams = emptyList() }

    /**
     * «Descubrir › Wi‑Fi»: knocks the /24 of your network (once at a time). Only when the person taps «Buscar»; never on
     * its own. [stopDiscover] cancels it and keeps the list of the last finished search.
     */
    fun discover() {
        val r = reach ?: return
        if (looking || !Devices.canLook(status)) return
        looking = true; looked = 0
        val now = status
        launch {
            discoverJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            try {
                val all = Devices.lookAll(now, r, voices) { looked = it }
                lan.found(all, clock()); devices = Devices.sort(all, deviceSort)
            } finally { looking = false; discoverJob = null }
        }
    }
    // ——— «Ficha del dispositivo» ———
    private val check = DeviceCheck(clock)
    /** The device whose page is open (its address), its live pings, the checks running and why one could not start. */
    var deviceOpen by mutableStateOf<String?>(null); private set
    var devicePings by mutableStateOf(emptyList<Ping>()); private set
    var pinging by mutableStateOf(false); private set
    var portsDone by mutableIntStateOf(-1); private set
    var checkRefused by mutableStateOf<CheckRefused?>(null); private set
    private var noteStamp by mutableIntStateOf(0)
    val shownDevice get() = devices.firstOrNull { it.ip == deviceOpen }
    fun note(ip: String) = noteStamp.let { lan.note(ip) }

    fun openDevice(ip: String) { deviceOpen = ip; devicePings = emptyList(); checkRefused = null; page = Page.DEVICE }

    /** «Ping»: 10 pings to the open device, only on a tap. */
    fun pingDevice() {
        val ip = deviceOpen ?: return; val own = Lan.own(status) ?: return; val p = devicePinger ?: return
        if (pinging || portsDone >= 0) return
        pinging = true; devicePings = emptyList(); checkRefused = null
        launch {
            try {
                val stats = check.ping(ip, own, p) { devicePings = devicePings + it }
                lan.update(ip) { it.copy(ping = stats, pingAt = clock()) }; noteStamp++
            } catch (e: CheckRefused) { checkRefused = e } finally { pinging = false }
        }
    }

    /** «Puertos comunes»: the short list of [com.zirakusa.redes.data.CommonPorts] of the open device, only on a tap. */
    fun checkPorts() {
        val ip = deviceOpen ?: return; val own = Lan.own(status) ?: return; val p = probe ?: return
        if (pinging || portsDone >= 0) return
        portsDone = 0; checkRefused = null
        launch {
            try {
                val r = check.ports(ip, own, p) { portsDone = it }
                lan.update(ip) { it.copy(ports = r) }; noteStamp++
            } catch (e: CheckRefused) { checkRefused = e } finally { portsDone = -1 }
        }
    }

    // ——— «Velocidad › Entre dispositivos» ———
    private val lanHistory = LanHistory(kv)
    var lanResults by mutableStateOf(lanHistory.list()); private set
    var peers by mutableStateOf(emptyList<Peer>()); private set
    /** This phone's port: closed until the person allows a test ([com.zirakusa.redes.data.PeerWindow]). */
    var door by mutableStateOf(PeerDoor())
    var lanPhase by mutableStateOf<Phase?>(null); private set
    var lanLive by mutableDoubleStateOf(0.0); private set
    var lanFraction by mutableFloatStateOf(0f); private set
    var lanLast by mutableStateOf<LanResult?>(null); private set
    var lanFailed by mutableStateOf(false); private set

    /** A phone waiting for a test: one row per address, with its last port (each opening has a new one). */
    fun peerFound(p: Peer) {
        val at = peers.indexOfFirst { it.ip == p.ip }
        peers = if (at < 0) (peers + p).take(10) else peers.toMutableList().also { it[at] = p }
    }
    fun peerLost(name: String) { peers = peers.filterNot { it.name == name } }
    fun clearPeers() { peers = emptyList() }

    /** Runs the test against [peer] (found or typed), only on a tap and one at a time. */
    fun testPeer(peer: Peer) {
        val own = Lan.own(status) ?: return; val d = dial ?: return
        if (lanPhase != null || !Lan.sameNet(peer.ip, own)) return
        lanPhase = Phase.PING; lanLive = 0.0; lanFraction = 0f; lanFailed = false; lanLast = null
        launch {
            try {
                val r = LanSpeedTest(d(peer, own), clock = clock).run(peer.name, peer.ip) { p, v, f -> lanPhase = if (p == Phase.DONE) null else p; if (p != Phase.PING) lanLive = v; lanFraction = f }
                lanLast = lanHistory.add(r); lanResults = lanHistory.list()
            } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; lanFailed = true } finally { lanPhase = null }
        }
    }
    fun clearLan() { lanHistory.clear(); lanResults = emptyList(); lanLast = null }

    // ——— «Señal › Comparar puntos de acceso» ———
    private val apTrack = ApTrack()
    /** The access points chosen (by MAC, only on the phone); null until the page first opens. */
    var apChosen by mutableStateOf<List<String>?>(null); private set
    var apStamp by mutableIntStateOf(0); private set
    val apRows: List<ApRow> get() = ApCompare.rows(nearby, apChosen.orEmpty(), status.wifi)
    fun apSeries(bssid: String) = apStamp.let { apTrack.of(bssid) }
    fun openCompare() { if (apChosen == null) apChosen = ApCompare.start(nearby, status.wifi); page = Page.AP_COMPARE }
    fun toggleAp(bssid: String) { apChosen = ApCompare.toggle(apChosen.orEmpty(), bssid); apTrack.observe(clock(), apRows); apStamp++ }

    fun stopDiscover() { discoverJob?.cancel(); discoverJob = null; looking = false }
    fun sortDevices() { deviceSort = if (deviceSort == DeviceSort.IP) DeviceSort.NAME else DeviceSort.IP; devices = Devices.sort(devices, deviceSort) }
    fun bleSeen(d: BleDevice) { ble = BleList.fresh(BleList.add(ble, d), clock()) }
    fun bleClear() { ble = emptyList() }
    fun reload() { results = history.list() }

    /** Progress of a test (also one the AI started). */
    fun progress(p: Phase, value: Double, f: Float) {
        if (phase == null && p == Phase.PING) { test = LiveTest(); sheetClosed = false }
        phase = if (p == Phase.DONE) null else p
        test = test.next(p, value, f)
        if (p != Phase.PING) live = value
        fraction = f
    }

    /** «Red con datos limitados»: the warning shown before a test the person starts on a metered network. */
    var meteredAsk by mutableStateOf(false); private set

    /** «Iniciar»: on a network with limited data it first asks (unless «No volver a preguntar» was chosen). */
    fun askTest() {
        if (!canTest || runner.running) return
        if (status.metered && !settings.meteredOk) { meteredAsk = true; return }
        startTest()
    }
    fun meteredAnswer(go: Boolean, dontAsk: Boolean) {
        meteredAsk = false
        if (go && dontAsk) settings.meteredOk = true
        if (go) startTest()
    }
    /** How many MB the test may use now (for the warning). */
    val budgetMb get() = (settings.budget(status.metered) shr 20).toInt()

    // ——— «Salud del canal › canal» ———
    var channelOpen by mutableStateOf<Pair<com.zirakusa.redes.data.Band, Int>?>(null); private set
    fun openChannel(band: com.zirakusa.redes.data.Band, channel: Int) { channelOpen = band to channel; page = Page.CHANNEL }

    fun startTest() {
        if (!canTest || runner.running) return
        failed = false; last = null; live = 0.0; fraction = 0f; phase = Phase.PING; test = LiveTest(Phase.PING); sheetClosed = false
        val now = status
        launch {
            testJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            try { last = runner.run(now); results = history.list(); origin = runner.origin }
            catch (_: Busy) { }
            catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; failed = true }
            finally { phase = null; testJob = null }
        }
    }

    /** «✕» on the test's sheet: stops the test started here (nothing is saved); one the AI started only hides its sheet. */
    fun closeTest() {
        val job = testJob
        if (job != null && job.isActive) job.cancel() else sheetClosed = true
    }

    fun clearHistory() { history.clear(); results = emptyList(); last = null }
    fun changeSaver(on: Boolean) { saver = on; settings.saver = on }
    /** «Avisos de conexión» (off by default). */
    var notices by mutableStateOf(settings.notices); private set
    fun changeNotices(on: Boolean) { notices = on; settings.notices = on }
    fun changeTheme(mode: ThemeMode) { themeMode = mode; settings.theme = mode.name }
    fun changeAccent(next: Accent) { accent = next; settings.accent = next.name }

    companion object { const val SIGNAL_WINDOW = 5 * 60_000L }
}
