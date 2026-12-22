package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.remember
import com.zirakusa.redes.data.Survey
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.Places
import com.zirakusa.redes.data.Radio
import com.zirakusa.redes.data.SignalLevel
import com.zirakusa.redes.data.Use
import com.zirakusa.redes.ui.Tab
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.ui.FamiliaEmptyState
import com.zirakusa.familia.ui.FamiliaFieldError
import com.zirakusa.redes.R
import com.zirakusa.redes.data.Chart
import com.zirakusa.redes.data.ChartPoint
import com.zirakusa.redes.data.ChartRange
import com.zirakusa.redes.data.LatencyStats
import com.zirakusa.redes.data.Ping
import com.zirakusa.redes.data.RoamEvent
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Internet's line on the latency charts; the router's (and the first SIM's) is a lighter blue. */
val InternetColor = Look.Blue
private val NearColor = Color(0xFF4FC3F7)
private val DnsColor = Color(0xFFFFB74D)

/**
 * «Señal»: «Agregar lugar» at the top; «Intensidad de señal» (Wi‑Fi: band, signal and PHY speed, then Señal ·
 * Rendimiento · Latencia; Celular: each SIM's signal and the latency) or «Plano de planta» (the places measured); and the
 * access point changes of your own network at the end.
 */
@Composable fun SignalScreen(state: RedesState, actions: AppActions, zone: ZoneId = ZoneId.systemDefault(), now: Long = state.now()) {
    var cell by rememberSaveable { mutableStateOf(state.status.link == Link.CELLULAR) }
    var sub by rememberSaveable { mutableIntStateOf(0) }
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SpeedTopBar(state) {
            Text(stringResource(R.string.add_place), Modifier.clip(Look.Rounded).clickable(role = Role.Button) { adding = true }.padding(8.dp),
                style = MaterialTheme.typography.titleMedium, color = Look.Blue, maxLines = 1)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ViewPicker(if (state.floorPlan) 1 else 0) { state.floorPlan = it == 1 }
            if (!state.floorPlan) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Toggle(stringResource(R.string.wifi), !cell) { cell = false; sub = 0 }
                    Toggle(stringResource(R.string.cellular), cell) { cell = true; sub = 0 }
                }
                if (cell) CellPart(state, actions, sub, now) { sub = it } else WifiPart(state, sub, now, zone) { sub = it }
            } else { FloorPlan(state, actions, zone); if (state.places.isNotEmpty()) PlacesPart(state, zone) }
            RoamingCard(state, actions, zone)
        }
    }
    if (adding) AddPlace(state, onDone = { saved -> adding = false; if (saved) state.floorPlan = true })
}

private const val WINDOW = 5 * 60_000L
private const val LATENCY_WINDOW = 3 * 60_000L

/** «Intensidad de señal» or «Plano de planta», as two big buttons in a white card. */
@Composable private fun ViewPicker(view: Int, onSelect: (Int) -> Unit) = Card {
    Row(Modifier.padding(6.dp)) {
        listOf(Icons.AutoMirrored.Outlined.ShowChart to R.string.signal_strength, Icons.Outlined.Layers to R.string.floor_plan).forEachIndexed { i, (icon, label) ->
            val on = view == i
            Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) RedesColors.Chip.copy(alpha = 0.6f) else Color.Transparent)
                .clickable(role = Role.Tab) { onSelect(i) }.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, Modifier.size(28.dp), tint = if (on) Look.Blue else RedesColors.Muted)
                Text(stringResource(label), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge,
                    color = if (on) Look.Blue else RedesColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** «Wi‑Fi» / «Celular»: the chosen one outlined in blue. */
@Composable private fun Toggle(label: String, on: Boolean, onClick: () -> Unit) =
    Text(label, Modifier.clip(Look.Rounded).then(if (on) Modifier.border(1.5.dp, Look.Blue, Look.Rounded) else Modifier)
        .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyLarge, color = if (on) Look.Blue else RedesColors.Muted)

// ——— Wi‑Fi ———

@Composable private fun WifiPart(state: RedesState, sub: Int, now: Long, zone: ZoneId, onSub: (Int) -> Unit) {
    val w = state.status.wifi
    if (w == null) {
        Card { Text(stringResource(R.string.signal_no_wifi), Modifier.padding(16.dp), color = RedesColors.Muted) }
        Card(Modifier) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { LatencyPart(state, now, gateway = true) } }
        return
    }
    Card {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Summary(stringResource(R.string.l_band_short), Modifier.weight(1.1f)) { Text(w.bandWidth, color = RedesColors.Text) }
            Summary(stringResource(R.string.l_signal), Modifier.weight(0.8f)) { Text("${w.dbm} dBm", color = levelTone(w.level)) }
            Summary(stringResource(R.string.phy_speed), Modifier.weight(1.3f)) {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(color = NearColor)) { append("↓ ${w.downMbps}") }
                    append(" "); withStyle(SpanStyle(color = UpColor)) { append("↑ ${w.upMbps}") }
                })
            }
        }
    }
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PillTabs(listOf(stringResource(R.string.l_signal), stringResource(R.string.performance), stringResource(R.string.latency)), sub, onSelect = onSub)
            when (sub) {
                0 -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Router, null, Modifier.size(36.dp), tint = RedesColors.Muted)
                        Text(stringResource(R.string.path_ap), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = RedesColors.Text)
                        w.bssid?.let { Text(it.uppercase(), style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Look.Blue))
                        Text(w.band?.label ?: "—", Modifier.padding(start = 8.dp), color = RedesColors.Muted)
                        Text(stringResource(R.string.connected).uppercase(), Modifier.padding(start = 10.dp).border(1.5.dp, Look.Good, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Look.Good)
                        Text("${w.dbm} dBm", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                            color = levelTone(w.level), textAlign = TextAlign.End)
                    }
                    val range = Chart.dbm(state.signal.map { it.dbm })
                    LineChart(listOf(Chart.points(state.signal.map { it.at to it.dbm.toDouble() }, now, WINDOW, range) to Look.Blue), range, "dBm", fill = true)
                    if (state.signal.isEmpty()) Text(stringResource(R.string.signal_wait), color = RedesColors.Muted, fontSize = 14.sp)
                }
                1 -> Performance(state, w.ssid.orEmpty(), zone)
                else -> LatencyPart(state, now, gateway = true)
            }
        }
    }
    Group { Item(stringResource(R.string.compare), stringResource(R.string.compare_hint), onClick = { state.openCompare() }) }
}

@Composable private fun Summary(label: String, modifier: Modifier, value: @Composable () -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted)
    value()
}

/** «Rendimiento»: the last speed test on this Wi‑Fi and what it is good for, or how to get one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Performance(state: RedesState, ssid: String, zone: ZoneId) {
    val mine = state.results.filter { it.link == Link.WIFI && ssid.isNotBlank() && it.network == ssid }
    val r = mine.firstOrNull()
    if (r == null) {
        Text(stringResource(R.string.performance_none), Modifier.fillMaxWidth(), color = RedesColors.Muted, textAlign = TextAlign.Center)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { MainButton(stringResource(R.string.performance_go)) { state.tab = Tab.SPEED } }
        return
    }
    Text(pluralStringResource(R.plurals.performance_last, mine.size, mine.size, DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(r.at).atZone(zone))),
        color = RedesColors.Muted, style = MaterialTheme.typography.bodyMedium)
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("↓ ${num(r.down)}", style = MaterialTheme.typography.headlineSmall, color = NearColor)
        Text("↑ ${num(r.up)}", style = MaterialTheme.typography.headlineSmall, color = UpColor)
        Text("Mbps · ${r.ping.toInt()} ms", Modifier.padding(bottom = 3.dp), color = RedesColors.Muted)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Use.entries.forEach { u ->
            val ok = u in r.uses
            Text((if (ok) "✓ " else "✗ ") + stringResource(useName(u)), Modifier.clip(CircleShape)
                .background(if (ok) Look.Good.copy(alpha = 0.15f) else RedesColors.Chip).padding(horizontal = 12.dp, vertical = 7.dp),
                color = if (ok) RedesColors.Text else RedesColors.Muted, fontSize = 14.sp)
        }
    }
}

/** «Latencia»: the router (only on Wi‑Fi) and Internet with their last values, then the chart with the loss and jitter. */
@Composable private fun LatencyPart(state: RedesState, now: Long, gateway: Boolean) {
    val showGateway = gateway && state.status.gateway.isNotBlank()
    val g = LatencyStats.of(state.gatewayPings); val i = LatencyStats.of(state.internetPings)
    if (showGateway) { LatencyRow(Icons.Outlined.Router, stringResource(R.string.gateway), state.status.gateway, g, NearColor); Divider() }
    LatencyRow(Icons.Outlined.Language, stringResource(R.string.latency_internet), "speed.cloudflare.com", i, InternetColor)
    // «Servidor DNS»: only a DNS server of the local network (and without private DNS) is asked.
    if (gateway) {
        Divider()
        val dns = com.zirakusa.redes.data.DnsPacket.server(state.status)
        if (dns != null) {
            val d = LatencyStats.of(state.dnsPings)
            LatencyRow(Icons.Outlined.Dns, stringResource(R.string.latency_dns), dns + if (d.count > 0) " · " + stringResource(R.string.loss) + " ${d.lossPercent} %" else "", d, DnsColor)
        } else Text(stringResource(R.string.dns_not_local), color = RedesColors.Muted, fontSize = 13.sp)
    }
    val shown = if (showGateway) state.gatewayPings + state.internetPings else state.internetPings
    val range = Chart.ms(shown.mapNotNull { it.ms })
    fun pts(p: List<Ping>) = Chart.points(p.map { it.at to it.ms }, now, LATENCY_WINDOW, range)
    Text(stringResource(R.string.loss_jitter, i.lossPercent, i.jitter?.let(::ms) ?: "—"), style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted)
    LineChart(listOfNotNull(if (showGateway) pts(state.gatewayPings) to NearColor else null, pts(state.internetPings) to InternetColor), range, "ms", fill = true)
    Text(stringResource(if (state.gatewayPings.isEmpty() && state.internetPings.isEmpty()) R.string.latency_wait else R.string.latency_hint),
        color = RedesColors.Muted, fontSize = 13.sp)
}

@Composable private fun LatencyRow(icon: ImageVector, title: String, where: String, s: LatencyStats, color: Color) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Icon(icon, null, Modifier.padding(start = 10.dp).size(32.dp), tint = RedesColors.Muted)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = RedesColors.Text)
            Text(where, style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
        }
        Text(s.average?.let { "${ms(it)} ms" } ?: "—", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = s.average?.let { if (it < 100) Look.Good else if (it < 200) Look.Warn else Look.Bad } ?: RedesColors.Muted)
    }

// ——— Celular ———

private val simColors = listOf(NearColor, Look.Blue, UpColor)

@Composable private fun CellPart(state: RedesState, actions: AppActions, sub: Int, now: Long, onSub: (Int) -> Unit) = Card {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PillTabs(listOf(stringResource(R.string.l_signal), stringResource(R.string.latency)), sub, onSelect = onSub)
        if (sub == 1) return@Column LatencyPart(state, now, gateway = false)
        when {
            !state.canPhone -> PhonePermission(state, actions)
            state.sims.isEmpty() -> Text(stringResource(R.string.no_sim), color = RedesColors.Muted)
            else -> {
                val range = Chart.dbm(state.cellSignal.map { it.dbm })
                LineChart(state.sims.mapIndexed { i, sim ->
                    Chart.points(state.cellSignal.filter { it.slot == sim.slot }.map { it.at to it.dbm.toDouble() }, now, WINDOW, range) to simColors[i % simColors.size]
                }, range, "dBm", fill = true)
                state.sims.forEachIndexed { i, sim ->
                    if (i > 0) Divider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(simColors[i % simColors.size]))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(sim.carrier.ifBlank { stringResource(R.string.sim_n, sim.slot) }, style = MaterialTheme.typography.titleMedium, color = RedesColors.Text)
                            Text(sim.tech.label, style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val level = sim.level
                            Text(sim.dbm?.let { "$it dBm" } ?: "—", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                color = level?.let(::levelTone) ?: RedesColors.Muted)
                            level?.let { Text(stringResource(levelName(it)), style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted) }
                        }
                    }
                }
            }
        }
    }
}

// ——— Plano de planta ———

/** «Crear nueva exploración» and the explorations kept, each with its heat map, network, date, and Eliminar / Compartir. */
@Composable private fun FloorPlan(state: RedesState, actions: AppActions, zone: ZoneId) {
    StartButton(stringResource(R.string.create_survey), enabled = true) { state.startSurvey() }
    if (state.surveys.isEmpty()) Text(stringResource(R.string.surveys_empty), Modifier.fillMaxWidth().padding(8.dp), color = RedesColors.Muted, textAlign = TextAlign.Center)
    var deleting by remember { mutableStateOf<Survey?>(null) }
    state.surveys.forEach { s ->
        Card {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                HeatMap(s.points, Modifier.size(96.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.ssid.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(Instant.ofEpochMilli(s.at).atZone(zone)),
                        style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
                    s.average?.let { Text(stringResource(R.string.survey_summary, "${s.distance.toInt()}", "$it"), style = MaterialTheme.typography.bodySmall, color = heatColor(it)) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ deleting = s }, Modifier.weight(1f), shape = Look.Rounded, border = BorderStroke(1.dp, Look.Bad)) {
                    Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp), tint = Look.Bad); Text(stringResource(R.string.survey_delete), Modifier.padding(start = 6.dp), color = Look.Bad)
                }
                Button({ actions.shareSurvey(s) }, Modifier.weight(1f), shape = Look.Rounded, colors = ButtonDefaults.buttonColors(containerColor = Look.Blue, contentColor = Color.White)) {
                    Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Text(stringResource(R.string.survey_share), Modifier.padding(start = 6.dp))
                }
            }
        }
    }
    if (state.surveys.isNotEmpty()) Legend(Modifier.padding(horizontal = 4.dp), dark = false)
    deleting?.let { s ->
        AlertDialog({ deleting = null }, title = { Text(stringResource(R.string.survey_delete_title, s.name)) },
            confirmButton = { TextButton({ state.removeSurvey(s.id); deleting = null }) { Text(stringResource(R.string.survey_delete), color = Look.Bad) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** «Lugares medidos» (from «Agregar lugar»), strongest first, each with its bar; where the signal is weak, what to do. */
@Composable private fun PlacesPart(state: RedesState, zone: ZoneId) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    SectionTitle(stringResource(R.string.places_title))
    Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        state.places.forEachIndexed { i, p ->
            if (i > 0) Divider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = RedesColors.Text)
                    Text(listOf(p.ssid, p.band, DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(p.at).atZone(zone)))
                        .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
                    Bar(Radio.quality(p.dbm) / 100f, levelTone(p.level))
                }
                Column(Modifier.padding(start = 12.dp), horizontalAlignment = Alignment.End) {
                    Text("${p.dbm} dBm", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = levelTone(p.level))
                    Text(stringResource(levelName(p.level)), style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
                }
                IconButton({ state.removePlace(p.name) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_place, p.name), tint = RedesColors.Muted) }
            }
        }
        val weak = state.places.filter { it.level == SignalLevel.WEAK || it.level == SignalLevel.POOR }
        if (weak.isNotEmpty()) Text(stringResource(R.string.places_weak, weak.joinToString(", ") { it.name }), style = MaterialTheme.typography.bodyMedium, color = Look.Warn)
    } }
}

@Composable private fun Bar(f: Float, color: Color) {
    val track = RedesColors.Chip
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
        drawRoundRect(color, Offset.Zero, Size(size.width * f.coerceIn(0f, 1f), size.height), CornerRadius(size.height / 2))
    }
}

/** «Agregar lugar»: a name for where you are; the Wi‑Fi's signal now is kept under it. */
@Composable private fun AddPlace(state: RedesState, onDone: (Boolean) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val w = state.status.wifi
    AlertDialog({ onDone(false) }, title = { Text(stringResource(R.string.add_place)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (w == null) stringResource(R.string.place_no_wifi) else stringResource(R.string.place_hint, w.dbm, w.ssid ?: stringResource(R.string.wifi_hidden_name)))
                if (w != null) Column {
                    OutlinedTextField(name, { name = it.take(Places.NAME_MAX) }, label = { Text(stringResource(R.string.place_name)) }, singleLine = true,
                        isError = Places.blankName(name))
                    FamiliaFieldError(if (Places.blankName(name)) stringResource(R.string.place_name_blank) else null)
                }
            }
        },
        confirmButton = { if (w != null) TextButton({ onDone(state.addPlace(name)) }, enabled = Places.clean(name) != null) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton({ onDone(false) }) { Text(stringResource(R.string.cancel)) } })
}

private fun ms(v: Double) = if (v < 10) String.format(Locale.ROOT, "%.1f", v).replace('.', ',') else v.toInt().toString()

/** «Roaming de punto de acceso»: each change of access point of your own Wi‑Fi, newest first. */
@Composable private fun RoamingCard(state: RedesState, actions: AppActions, zone: ZoneId) {
    SectionTitle(stringResource(R.string.roaming))
    Card {
        if (state.roams.isEmpty()) {
            FamiliaEmptyState(Icons.Outlined.SwapHoriz, stringResource(R.string.roaming_empty), stringResource(R.string.roaming_empty_text))
            if (!state.canName) Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.roaming_needs_permission), color = RedesColors.Muted, fontSize = 13.sp)
                MainButton(stringResource(R.string.allow), onClick = actions.allowWifi)
            }
        } else state.roams.take(30).forEachIndexed { i, e -> if (i > 0) Divider(); RoamRow(e, zone) }
    }
}

@Composable private fun RoamRow(e: RoamEvent, zone: ZoneId) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${e.from} → ${e.to}", fontSize = 15.sp)
            Text("${DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(e.at).atZone(zone))} · ${e.ssid} · " +
                stringResource(R.string.roaming_channels, e.fromChannel, e.toChannel), color = RedesColors.Muted, fontSize = 13.sp)
        }
        Text("${e.dbmBefore} → ${e.dbmAfter} dBm", Modifier.padding(start = 8.dp), fontSize = 14.sp)
    }

/** A line chart of a few series on [range] with its grid and labels; a null point breaks the line (a lost ping). */
@Composable fun LineChart(series: List<Pair<List<ChartPoint>, Color>>, range: ChartRange, unit: String, modifier: Modifier = Modifier, fill: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val label = TextStyle(color = RedesColors.Muted, fontSize = 11.sp)
    val grid = RedesColors.Chip
    Canvas(modifier.fillMaxWidth().height(150.dp)) {
        val left = 44.dp.toPx(); val bottom = size.height - 4.dp.toPx(); val top = 8.dp.toPx()
        fun y(f: Float) = bottom - f * (bottom - top)
        range.lines.forEach { v ->
            val py = y(range.y(v))
            drawLine(grid, Offset(left, py), Offset(size.width, py), 1.dp.toPx())
            val t = measurer.measure(if (v % 1.0 == 0.0) "${v.toInt()}" else String.format(Locale.ROOT, "%.1f", v).replace('.', ','), label)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), py - t.size.height / 2f))
        }
        val u = measurer.measure(unit, label)
        drawText(u, topLeft = Offset(size.width - u.size.width, 0f))
        series.forEach { (points, color) ->
            val path = Path(); var open = false
            points.forEach { p ->
                val py = p.y
                if (py == null) { open = false; return@forEach }
                val px = left + p.x * (size.width - left)
                if (open) path.lineTo(px, y(py)) else path.moveTo(px, y(py))
                open = true
            }
            if (fill) {
                // The area under each run of points, fading down.
                val area = Path(); var first: Float? = null; var lastX = 0f
                fun close() { first?.let { f -> area.lineTo(lastX, bottom); area.lineTo(f, bottom); area.close() }; first = null }
                points.forEach { p ->
                    val py = p.y ?: return@forEach close()
                    val px = left + p.x * (size.width - left)
                    if (first == null) { area.moveTo(px, bottom); area.lineTo(px, y(py)); first = px } else area.lineTo(px, y(py))
                    lastX = px
                }
                close()
                drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), color.copy(alpha = 0.02f)), top, bottom))
            }
            drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            points.lastOrNull { it.y != null }?.let { p -> drawCircle(color, 4.dp.toPx(), Offset(left + p.x * (size.width - left), y(p.y!!))) }
        }
    }
}
