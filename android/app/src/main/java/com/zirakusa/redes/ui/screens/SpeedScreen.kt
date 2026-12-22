package com.zirakusa.redes.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.zirakusa.redes.ui.AppActions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Speed
import com.zirakusa.familia.ui.FamiliaEmptyState
import com.zirakusa.familia.ui.FamiliaOfflineBanner
import com.zirakusa.redes.R
import com.zirakusa.redes.data.HistoryView
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.Phase
import com.zirakusa.redes.data.Use
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors
import java.time.ZoneId
import java.util.Locale
import kotlin.math.ln

/**
 * «Velocidad», the first tab: the profile and the app's name; the connection in one line; «Prueba de velocidad» (the gauge
 * while it measures, the result, the blue «Iniciar», the server, the Wi‑Fi and cellular factors and the latency) and
 * «Todos los resultados».
 */
@Composable fun SpeedScreen(state: RedesState, actions: AppActions = AppActions(), zone: ZoneId = ZoneId.systemDefault()) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SpeedTopBar(state)
        // The speed test and the latency need the internet: «Sin conexión» while the phone has none.
        FamiliaOfflineBanner()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.status.link != Link.NONE) PathDiagram(state)
            SecondaryTabRow(page, containerColor = Color.Transparent, contentColor = RedesColors.Text, divider = {},
                indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(page), color = Look.Blue) }) {
                listOf(R.string.speed_title, R.string.all_results).forEachIndexed { i, label ->
                    Tab(page == i, { page = i }, text = { Text(stringResource(label), style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (page == i) FontWeight.Bold else FontWeight.Normal) },
                        selectedContentColor = if (i == 0) RedesColors.Text else Look.Blue, unselectedContentColor = if (i == 1) Look.Blue else RedesColors.Muted)
                }
            }
            if (page == 0) TestPage(state, actions) else ResultsPage(state, zone)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun TestPage(state: RedesState, actions: AppActions) {
    val running = state.phase != null
    if (running || state.last != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Gauge(if (running) state.live else state.last?.down ?: 0.0, when (state.phase) {
            Phase.PING -> stringResource(R.string.phase_ping); Phase.DOWNLOAD -> stringResource(R.string.download)
            Phase.UPLOAD -> stringResource(R.string.upload); else -> stringResource(R.string.download)
        })
    }
    if (!running) state.last?.let { r ->
        Group { Row(Modifier.padding(16.dp)) {
            Figure(stringResource(R.string.download), num(r.down), "Mbps"); Figure(stringResource(R.string.upload), num(r.up), "Mbps")
            Figure(stringResource(R.string.ping), "${r.ping.toInt()}", "ms"); Figure(stringResource(R.string.jitter), "${r.jitter.toInt()}", "ms")
        } }
        Text(stringResource(R.string.good_for), Modifier.fillMaxWidth().padding(start = 4.dp), color = RedesColors.Muted)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Use.entries.forEach { u ->
                val ok = u in r.uses
                Text((if (ok) "✓ " else "✗ ") + stringResource(useName(u)), Modifier.clip(CircleShape)
                    .background(if (ok) Look.Good.copy(alpha = 0.15f) else RedesColors.Chip).padding(horizontal = 12.dp, vertical = 7.dp),
                    color = if (ok) RedesColors.Text else RedesColors.Muted, fontSize = 14.sp)
            }
        }
    }
    if (!running) state.last?.let { r ->
        val es = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "es"
        OutlinedButton({ actions.shareText(com.zirakusa.redes.data.ShareText.of(r, r.network, java.time.ZoneId.systemDefault(), es)) }, Modifier.fillMaxWidth(), shape = Look.Rounded) {
            Icon(Icons.Outlined.Share, null, Modifier.size(18.dp)); Text(stringResource(R.string.share_result), Modifier.padding(start = 8.dp))
        }
    }
    if (state.failed) Text(stringResource(R.string.test_failed), color = Look.Bad, fontSize = 15.sp)
    StartButton(stringResource(if (running) R.string.measuring else R.string.start_test), enabled = state.canTest) { state.askTest() }
    if (state.meteredAsk) MeteredDialog(state)
    ServerPicker(state.last?.server.orEmpty())
    // «Entre dispositivos»: the local network's own speed, phone to phone (no internet).
    Group { Item(stringResource(R.string.lan_speed), stringResource(R.string.lan_speed_hint), onClick = { state.page = Page.LAN_SPEED }) }
    state.factors?.let { WifiFactorsSection(it) }
    CellFactorsSection(state, actions)
    if (state.status.link != Link.NONE) LatencySection(state)
}

@Composable private fun ResultsPage(state: RedesState, zone: ZoneId) {
    if (state.results.isEmpty()) return FamiliaEmptyState(Icons.Outlined.Speed, stringResource(R.string.empty_tests_title),
        stringResource(R.string.no_results), actionLabel = stringResource(R.string.start_test).takeIf { state.canTest },
        onAction = { state.askTest() })
    val top = HistoryView.top(state.results)
    state.results.take(10).forEach { TestCard(it, top, state.model, zone) }
    Group { Item(stringResource(R.string.history_all, state.results.size), null, onClick = { state.query = ""; state.page = Page.HISTORY }) }
}

/** «Red con datos limitados»: how much the test may use, «Probar igual» or «Cancelar», and «No volver a preguntar». */
@Composable private fun MeteredDialog(state: RedesState) {
    var dontAsk by rememberSaveable { mutableStateOf(false) }
    AlertDialog({ state.meteredAnswer(false, false) },
        confirmButton = { TextButton({ state.meteredAnswer(true, dontAsk) }) { Text(stringResource(R.string.metered_go)) } },
        dismissButton = { TextButton({ state.meteredAnswer(false, false) }) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.metered_title)) },
        text = { Column {
            Text(stringResource(R.string.metered_text, state.budgetMb))
            Row(Modifier.padding(top = 12.dp).clickable { dontAsk = !dontAsk }, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(dontAsk, { dontAsk = it }); Text(stringResource(R.string.metered_dont_ask))
            }
        } })
}

fun num(v: Double) = if (v < 100) String.format(Locale.ROOT, "%.1f", v).replace('.', ',') else v.toInt().toString()

@Composable private fun androidx.compose.foundation.layout.RowScope.Figure(label: String, value: String, unit: String) =
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = RedesColors.Muted, fontSize = 12.sp)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        Text(unit, color = RedesColors.Muted, fontSize = 12.sp)
    }

/** A half ring from 0 to 1000 Mbps on a log scale (slow links still move it), with the number big in the middle. */
@Composable private fun Gauge(mbps: Double, label: String) {
    val f by animateFloatAsState((ln(1 + mbps) / ln(1001.0)).toFloat().coerceIn(0f, 1f), tween(400), label = "gauge")
    val track = RedesColors.Chip; val fill = RedesColors.Accent
    Box(Modifier.size(260.dp, 180.dp), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.size(240.dp)) {
            val w = 18.dp.toPx()
            val box = Size(size.width - w, size.height - w)
            drawArc(track, 150f, 240f, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
            drawArc(fill, 150f, 240f * f, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(Modifier.padding(bottom = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(num(mbps), fontSize = 52.sp, fontWeight = FontWeight.Light)
            Text("Mbps · $label", color = RedesColors.Muted, fontSize = 14.sp)
        }
    }
}

fun useName(u: Use) = when (u) {
    Use.BROWSE -> R.string.use_browse; Use.MUSIC -> R.string.use_music; Use.VIDEO_HD -> R.string.use_hd; Use.VIDEO_4K -> R.string.use_4k
    Use.CALLS -> R.string.use_calls; Use.GAMING -> R.string.use_gaming; Use.UPLOADS -> R.string.use_uploads
}

fun linkName(l: com.zirakusa.redes.data.Link) = when (l) {
    com.zirakusa.redes.data.Link.WIFI -> R.string.wifi; com.zirakusa.redes.data.Link.CELLULAR -> R.string.mobile_data
    com.zirakusa.redes.data.Link.ETHERNET -> R.string.ethernet; com.zirakusa.redes.data.Link.VPN -> R.string.vpn
    com.zirakusa.redes.data.Link.NONE -> R.string.no_connection
}
