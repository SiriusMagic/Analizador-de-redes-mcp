package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.zirakusa.redes.R
import com.zirakusa.redes.data.Band
import com.zirakusa.redes.data.Hosts
import com.zirakusa.redes.data.LatencyStats
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.Ping
import com.zirakusa.redes.data.Sim
import com.zirakusa.redes.data.SignalLevel
import com.zirakusa.redes.data.Verdict
import com.zirakusa.redes.data.WifiFactors
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.Tab
import com.zirakusa.redes.ui.theme.RedesColors

/** The colours of «Velocidad»: the blue of the test, and warning, error and fine for the factors. */
object Look {
    val Blue = Color(0xFF1976D2)
    val Warn = Color(0xFFFF9800)
    val Bad = Color(0xFFE53935)
    val Good = Color(0xFF4CAF50)
    /** The two ends of the dial's ring. */
    val Teal = Color(0xFF2BB9C0)
    val Mint = Color(0xFF45DC82)
    val Rounded = RoundedCornerShape(12.dp)
}

/** A size in sp that grows with the phone's letters only up to 1.2 times: for the few texts in a narrow, fixed place. */
@Composable fun snug(sp: Int) = LocalDensity.current.fontScale.let { (sp * minOf(it, 1.2f) / it).sp }

/** A card that stands out of the page: a soft shadow on the white theme, a thin edge on all. */
@Composable fun Modifier.raised(shape: RoundedCornerShape) = this.then(if (RedesColors.isLight) Modifier.shadow(6.dp, shape, ambientColor = Color(0x33405070), spotColor = Color(0x33405070)) else Modifier)
    .clip(shape).background(RedesColors.Card).border(1.dp, RedesColors.Chip, shape)

/** The top of «Velocidad»: the profile circle (Ajustes) on the left, the app's name with the Wi‑Fi in the middle. */
@Composable fun SpeedTopBar(state: RedesState, action: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(RedesColors.Chip).clickable(onClickLabel = stringResource(R.string.settings)) { state.page = Page.SETTINGS },
        contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Person, stringResource(R.string.profile), Modifier.size(26.dp), tint = RedesColors.Muted)
    }
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        val online = state.status.online
        Icon(if (state.status.link == Link.NONE) Icons.Outlined.WifiOff else Icons.Outlined.Wifi, null, Modifier.size(26.dp),
            tint = if (online) Look.Good else RedesColors.Muted)
        Text(stringResource(R.string.app_name), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Box(Modifier.widthIn(min = 40.dp), contentAlignment = Alignment.CenterEnd) { action?.invoke() }
}

/** «Iniciar prueba de velocidad»: wide, blue, 12 dp corners. */
@Composable fun StartButton(text: String, enabled: Boolean, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled, shape = Look.Rounded,
        colors = ButtonDefaults.buttonColors(containerColor = Look.Blue, contentColor = Color.White,
            disabledContainerColor = Look.Blue.copy(alpha = 0.4f), disabledContentColor = Color.White)) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }

/** The server: Cloudflare picks the nearest one by itself; after a test, the place it was. */
@Composable fun ServerPicker(server: String) = Row(Modifier.fillMaxWidth().clip(Look.Rounded).background(RedesColors.Chip).padding(vertical = 14.dp, horizontal = 16.dp),
    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Outlined.GpsFixed, null, Modifier.size(24.dp), tint = Look.Blue)
    Text(if (server.isBlank()) stringResource(R.string.server_auto) else stringResource(R.string.server_auto_at, server), Modifier.padding(start = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = RedesColors.Text)
}

/** A section's title with what goes on its right (the verdict, an arrow…). */
@Composable fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = 16.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = RedesColors.Text)
        trailing()
    }

/** «Banda Wi‑Fi 2.4 GHz»: a label and its value; [tone] paints the value when it matters. */
data class FactorValue(val label: String, val value: String, val tone: Color? = null)

/** One factor: its title, «1 ⚠» or ✓, and its values in a row. A tap shows what to do when something is off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun FactorCard(title: String, values: List<FactorValue>, warnings: Int, hint: String) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(Look.Rounded).border(1.dp, RedesColors.Chip, Look.Rounded).background(RedesColors.Card)
        .clickable(enabled = warnings > 0) { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = RedesColors.Text)
            StatusMark(warnings)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            values.forEach { v ->
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(color = RedesColors.Text.copy(alpha = 0.8f))) { append(v.label) }
                    append(" ")
                    withStyle(SpanStyle(color = v.tone ?: RedesColors.Muted)) { append(v.value) }
                }, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (open && hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.bodyMedium, color = Look.Warn)
    }
}

/** «1 ⚠» when something is off, ✓ when all is fine. */
@Composable fun StatusMark(warnings: Int) {
    if (warnings > 0) Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$warnings", style = MaterialTheme.typography.bodyLarge, color = RedesColors.Text)
        Icon(Icons.Outlined.WarningAmber, stringResource(R.string.check_warn), Modifier.padding(start = 4.dp).size(26.dp), tint = Look.Warn)
    } else Icon(Icons.Outlined.CheckCircle, stringResource(R.string.check_ok), Modifier.size(26.dp), tint = Look.Good)
}

/** A signal's colour: fine in green, weak in orange. */
private fun signalTone(weak: Boolean) = if (weak) Look.Warn else Look.Good

/** «Factores de velocidad del Wi‑Fi»: the verdict with (i), then spectrum, radio and channel. */
@Composable fun WifiFactorsSection(f: WifiFactors) {
    var info by rememberSaveable { mutableStateOf(false) }
    SectionTitle(stringResource(R.string.wifi_factors)) {
        Text(stringResource(when (f.verdict) { Verdict.GOOD -> R.string.verdict_good; Verdict.FAIR -> R.string.verdict_fair; Verdict.BAD -> R.string.verdict_bad }),
            style = MaterialTheme.typography.titleMedium, color = when (f.verdict) { Verdict.GOOD -> Look.Good; Verdict.FAIR -> Look.Warn; Verdict.BAD -> Look.Bad })
        IconButton({ info = true }, Modifier.size(40.dp)) { Icon(Icons.Outlined.Info, stringResource(R.string.factors_info), tint = Look.Blue) }
    }
    FactorCard(stringResource(R.string.spectrum), listOf(
        FactorValue(stringResource(R.string.l_band), f.band?.label ?: "—", if (f.band == null || f.band == Band.B24) Look.Warn else null),
        FactorValue(stringResource(R.string.l_width), if (f.widthMhz > 0) "${f.widthMhz} MHz" else "—", if (f.widthMhz == 20) Look.Warn else null),
    ), if (f.spectrumOk) 0 else 1, stringResource(R.string.f_spectrum_warn))
    FactorCard(stringResource(R.string.f_radio), listOfNotNull(
        FactorValue(stringResource(R.string.standard), if (f.generation > 0) "Wi‑Fi ${f.generation}" else "—", if (f.oldStandard) Look.Bad else null),
        FactorValue(stringResource(R.string.l_signal), "${f.dbm} dBm", signalTone(f.weakSignal)),
        if (f.maxRxMbps > 0) FactorValue(stringResource(R.string.l_max), "↓ ${f.maxRxMbps} · ↑ ${f.maxTxMbps} Mbps") else null,
    ), listOf(f.weakSignal, f.oldStandard).count { it },
        listOfNotNull(if (f.weakSignal) stringResource(R.string.f_radio_weak) else null, if (f.oldStandard) stringResource(R.string.f_radio_old) else null).joinToString(" "))
    FactorCard(stringResource(R.string.f_channel), listOf(
        FactorValue(stringResource(R.string.l_channel), "${f.channel}"),
        FactorValue(stringResource(R.string.l_load), "${f.load} %", if (f.channelOk) null else Look.Warn),
    ), if (f.channelOk) 0 else 1, stringResource(R.string.f_channel_warn))
    if (info) AlertDialog({ info = false }, confirmButton = { TextButton({ info = false }) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.factors_info)) },
        text = { Text(stringResource(R.string.factors_info_text)) })
}

/** «Factores de velocidad celular»: one card per active SIM, or why there is none. */
@Composable fun CellFactorsSection(state: RedesState, actions: AppActions) {
    SectionTitle(stringResource(R.string.cell_factors))
    when {
        !state.canPhone -> PhonePermission(state, actions)
        state.sims.isEmpty() -> Text(stringResource(R.string.no_sim), Modifier.padding(start = 4.dp), color = RedesColors.Muted)
        else -> state.sims.forEach { SimCard(it) }
    }
}

/** Why Redes asks for the phone permission (only to see the SIMs), or how to give it after a «no». */
@Composable fun PhonePermission(state: RedesState, actions: AppActions) = Column(Modifier.fillMaxWidth().clip(Look.Rounded)
    .border(1.dp, RedesColors.Chip, Look.Rounded).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(stringResource(if (state.phoneAsked) R.string.phone_denied else R.string.phone_why), style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted)
    if (state.phoneAsked) MainButton(stringResource(R.string.open_app_settings), onClick = actions.appSettings)
    else MainButton(stringResource(R.string.allow_phone), onClick = actions.allowPhone)
}

/** A signal level's colour: green when good, orange when fair, red when weak. */
fun levelTone(l: SignalLevel) = when (l) {
    SignalLevel.EXCELLENT, SignalLevel.GOOD -> Look.Good; SignalLevel.FAIR -> Look.Warn; SignalLevel.WEAK, SignalLevel.POOR -> Look.Bad
}

/** A bordered white card, as on «Velocidad». */
@Composable fun Card(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(Look.Rounded).border(1.dp, RedesColors.Chip, Look.Rounded).background(RedesColors.Card), content = content)

/** A few choices in a grey pill; the chosen one is white with blue letters. */
@Composable fun PillTabs(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) =
    Row(modifier.fillMaxWidth().clip(Look.Rounded).background(RedesColors.Chip).padding(4.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Text(label, Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) RedesColors.Card else Color.Transparent)
                .clickable(role = Role.Tab) { onSelect(i) }.padding(vertical = 10.dp), style = MaterialTheme.typography.bodyLarge,
                color = if (on) Look.Blue else RedesColors.Muted, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

@Composable private fun SimCard(sim: Sim) = FactorCard(stringResource(R.string.sim_n, sim.slot), listOf(
    FactorValue(stringResource(R.string.l_carrier), sim.carrier.ifBlank { "—" }),
    FactorValue(stringResource(R.string.standard), sim.tech.label, if (sim.tech.old) Look.Bad else null),
    FactorValue(stringResource(R.string.l_signal), sim.dbm?.let { "$it dBm" } ?: "—", sim.dbm?.let { signalTone(sim.weak) }),
), sim.warnings, listOfNotNull(if (sim.weak) stringResource(R.string.sim_weak) else null, if (sim.tech.old) stringResource(R.string.sim_old) else null).joinToString(" "))

/** «Latencia de red ›»: the router («Portal») and the Internet (Cloudflare), the last few measures; the arrow opens Señal. */
@Composable fun LatencySection(state: RedesState) {
    val open = stringResource(R.string.latency_open)
    SectionTitle(stringResource(R.string.latency_title), Modifier.clickable(onClickLabel = open) { state.openLatency() }) {
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(28.dp), tint = RedesColors.Muted)
    }
    // A tap anywhere measures again now and opens «Latencia de red» (each row with its line, ⋮ to add or edit).
    Row(Modifier.fillMaxWidth().clip(Look.Rounded).clickable(onClickLabel = open) { state.openLatency() }.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        state.hosts.forEach { id ->
            when (id) {
                Hosts.PORTAL -> if (state.status.gateway.isNotBlank()) LatencyItem(Icons.Outlined.Router, stringResource(R.string.latency_portal), recent(state.gatewayPings))
                Hosts.CLOUDFLARE -> LatencyItem(Icons.Outlined.Cloud, stringResource(R.string.latency_cloudflare), recent(state.internetPings))
                else -> LatencyItem(null, id, recent(state.hostPings[id].orEmpty()))
            }
        }
    }
}

/** The average of the last few answers, or null before any. */
fun recent(pings: List<Ping>) = LatencyStats.of(pings.takeLast(5)).average

/** A service's latency: its icon in a rounded square, its name and the milliseconds (green when quick). */
@Composable fun LatencyItem(icon: ImageVector?, name: String, ms: Double?) = Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    HostBadge(icon, name, 60.dp)
    Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(ms?.let { "${Math.round(it)} ms" } ?: "…", style = MaterialTheme.typography.bodyMedium,
        color = msTone(ms))
}

/** Green when quick, orange when slow, red when very slow (grey before any answer). */
fun msTone(ms: Double?) = when { ms == null -> RedesColors.Muted; ms < 100 -> Look.Good; ms < 200 -> Look.Warn; else -> Look.Bad }

/** A row's picture: the router's or Cloudflare's icon, or a typed host's first letter, in a rounded square. */
@Composable fun HostBadge(icon: ImageVector?, name: String, size: androidx.compose.ui.unit.Dp) =
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.24f)).background(RedesColors.Chip), contentAlignment = Alignment.Center) {
        if (icon != null) Icon(icon, null, Modifier.size(size / 2), tint = RedesColors.Text)
        else Text(name.removePrefix("www.").take(1).uppercase(), fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold, color = Look.Blue)
    }

/**
 * The connection in one line: your provider (its network number and public address, only if Cloudflare said them in the
 * last test) and whether Internet answers → the access point (or the mobile network) → this phone with its address.
 */
@Composable fun PathDiagram(state: RedesState) {
    val s = state.status
    val o = state.origin
    val cell = s.link == Link.CELLULAR
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Top) {
        PathNode(Icons.Outlined.Public, o?.asn?.takeIf { it.isNotBlank() } ?: stringResource(R.string.path_internet), o?.ip.orEmpty(),
            stringResource(if (s.online) R.string.path_available else R.string.no_internet), if (s.online) Look.Good else Look.Bad)
        Connector(solid = s.online, chevron = true)
        PathNode(if (cell) Icons.Outlined.CellTower else Icons.Outlined.Router, stringResource(if (cell) R.string.path_cell else R.string.path_ap),
            if (cell) s.networkName() else s.wifi?.ssid.orEmpty())
        Connector(solid = s.link != Link.WIFI, chevron = false)
        PathNode(Icons.Outlined.Smartphone, state.model.ifBlank { stringResource(R.string.this_phone) }, s.addresses.firstOrNull().orEmpty())
    }
}

@Composable private fun RowScope.PathNode(icon: ImageVector, title: String, detail: String, status: String? = null, tone: Color = Look.Good) =
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).raised(RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(34.dp), tint = RedesColors.Muted)
        }
        Text(title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge.copy(fontSize = snug(16), lineHeight = snug(22)), color = RedesColors.Text, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall.copy(fontSize = snug(12), lineHeight = snug(16)), color = RedesColors.Muted, textAlign = TextAlign.Center)
        if (status != null) Text(status, style = MaterialTheme.typography.bodyMedium.copy(fontSize = snug(14)), color = tone, textAlign = TextAlign.Center)
    }

/** The line between two nodes, at the height of their icons: an arrow or a line, green, or dashed (Wi‑Fi, or no Internet). */
@Composable private fun Connector(solid: Boolean, chevron: Boolean) = Canvas(Modifier.width(48.dp).height(64.dp).padding(horizontal = 2.dp)) {
    val y = size.height / 2; val line = 2.5.dp.toPx()
    drawLine(Brush.horizontalGradient(listOf(Look.Teal, Look.Mint)), Offset(line, y), Offset(size.width - line, y), line, StrokeCap.Round,
        if (solid) null else PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
    if (chevron) 6.dp.toPx().let { a ->
        val tip = Offset(size.width - line, y)
        drawLine(Look.Mint, tip, Offset(tip.x - a, y - a), line, StrokeCap.Round); drawLine(Look.Mint, tip, Offset(tip.x - a, y + a), line, StrokeCap.Round)
    }
}
