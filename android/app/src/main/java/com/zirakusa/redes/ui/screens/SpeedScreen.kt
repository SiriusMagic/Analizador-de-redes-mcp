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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

/**
 * «Velocidad», the first tab: the profile and the app's name; the connection in one line; «Prueba de velocidad» (the gauge
 * while it measures, the result, the blue «Iniciar», the server, the Wi‑Fi and cellular factors and the latency) and
 * «Todos los resultados».
 */
@Composable fun SpeedScreen(state: RedesState, actions: AppActions = AppActions(), zone: ZoneId = ZoneId.systemDefault()) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    // On the white theme the page darkens a little towards the bottom, so its white cards stand out.
    val backdrop = if (RedesColors.isLight) Brush.verticalGradient(listOf(RedesColors.Background, Color(0xFFF1F4F9))) else SolidColor(RedesColors.Background)
    Column(Modifier.fillMaxSize().background(backdrop).statusBarsPadding()) {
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
        }, when (state.phase) { Phase.PING -> null; Phase.UPLOAD -> Icons.Outlined.FileUpload; else -> Icons.Outlined.FileDownload })
    }
    if (!running) state.last?.let { r ->
        Row(Modifier.fillMaxWidth().raised(RoundedCornerShape(20.dp)).padding(horizontal = 8.dp, vertical = 16.dp).height(IntrinsicSize.Min)) {
            Figure(stringResource(R.string.download), num(r.down), "Mbps", Icons.Outlined.FileDownload, Look.Good); FigureLine()
            Figure(stringResource(R.string.upload), num(r.up), "Mbps", Icons.Outlined.FileUpload, Look.Warn); FigureLine()
            Figure(stringResource(R.string.ping), "${r.ping.toInt()}", "ms", Icons.Outlined.Commit, RedesColors.Muted); FigureLine()
            Figure(stringResource(R.string.jitter), "${r.jitter.toInt()}", "ms", Icons.Outlined.GraphicEq, RedesColors.Muted)
        }
        Text(stringResource(R.string.good_for), Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.titleMedium, color = RedesColors.Muted)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Use.entries.forEach { u ->
                val ok = u in r.uses
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(color = if (ok) Look.Good else Look.Bad, fontWeight = FontWeight.Bold)) { append(if (ok) "✓ " else "✗ ") }
                    append(stringResource(useName(u)))
                }, Modifier.clip(CircleShape).background(if (ok) RedesColors.Card else RedesColors.Chip).border(1.dp, RedesColors.Chip, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 9.dp), color = if (ok) RedesColors.Text else RedesColors.Muted, fontSize = 15.sp)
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

@Composable private fun RowScope.Figure(label: String, value: String, unit: String, icon: ImageVector, tone: Color) =
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = RedesColors.Muted, fontSize = snug(13), maxLines = 1)
        Text(value, color = RedesColors.Text, fontSize = snug(24), fontWeight = FontWeight.Bold, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(16.dp), tint = tone)
            Text(unit, Modifier.padding(start = 4.dp), color = RedesColors.Muted, fontSize = snug(13), maxLines = 1)
        }
    }

@Composable private fun FigureLine() = Box(Modifier.width(1.dp).fillMaxHeight().background(RedesColors.Chip))

/**
 * A dial from 0 to 1000 Mbps on a log scale (slow links still move it): a thick ring from teal to green with a soft glow and
 * a bright dot at its end, fine ticks inside, and the number big in the middle.
 */
@Composable private fun Gauge(mbps: Double, label: String, icon: ImageVector?) {
    val f by animateFloatAsState((ln(1 + mbps) / ln(1001.0)).toFloat().coerceIn(0f, 1f), tween(400), label = "gauge")
    val track = if (RedesColors.isLight) Color(0xFFDDE2EA) else RedesColors.Chip; val face = RedesColors.Card; val light = RedesColors.isLight
    val start = Look.Teal; val end = Look.Mint
    Box(Modifier.size(280.dp, 262.dp), contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.size(280.dp)) {
            val w = 16.dp.toPx(); val c = center; val r = size.minDimension / 2 - 22.dp.toPx()
            val at = Offset(c.x - r, c.y - r); val box = Size(r * 2, r * 2)
            fun point(angle: Float, radius: Float) = Math.toRadians(angle.toDouble()).let { Offset(c.x + radius * cos(it).toFloat(), c.y + radius * sin(it).toFloat()) }
            // The halo: green light around the ring, fading out.
            if (f > 0f) drawCircle(Brush.radialGradient(0.70f to end.copy(alpha = 0f), 0.80f to end.copy(alpha = if (light) 0.22f else 0.16f), 1f to end.copy(alpha = 0f), center = c, radius = size.minDimension / 2), size.minDimension / 2)
            drawArc(track, FROM, SWEEP, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
            // The colours turn with the ring, so its first point (at the lower left) is teal and its last one green.
            if (f > 0f) rotate(FROM - SEAM, c) {
                drawArc(Brush.sweepGradient(0f to start, SEAM / 360f to start, (SEAM + SWEEP * 0.6f) / 360f to end, 1f to end, center = c),
                    SEAM, SWEEP * f, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
            }
            val inner = r - w / 2 - 8.dp.toPx()
            drawCircle(face, inner, c)
            for (i in 0..TICKS) {
                val main = i % 6 == 0; val angle = FROM + SWEEP * i / TICKS
                val on = i <= f * TICKS
                drawLine((if (on) end else track).copy(alpha = if (main) 1f else 0.6f), point(angle, inner - 4.dp.toPx()), point(angle, inner - (if (main) 16 else 11).dp.toPx()),
                    (if (main) 2.5f else 1.2f).dp.toPx(), StrokeCap.Round)
            }
            if (f > 0f) point(FROM + SWEEP * f, r).let { drawCircle(end.copy(alpha = 0.35f), w * 0.75f, it); drawCircle(Color.White, w * 0.32f, it) }
        }
        Column(Modifier.height(280.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(num(mbps), color = RedesColors.Text, fontSize = snug(54), lineHeight = snug(58), fontWeight = FontWeight.Bold, maxLines = 1)
            Text("Mbps", color = RedesColors.Muted, fontSize = snug(16))
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = RedesColors.Muted)
                Text(label, Modifier.padding(start = 4.dp), color = RedesColors.Muted, fontSize = snug(15))
            }
        }
    }
}
/** Where the ring starts (lower left), how far it goes, its ticks, and room before the seam of the gradient for its round end. */
private const val FROM = 140f
private const val SWEEP = 260f
private const val TICKS = 48
private const val SEAM = 20f

fun useName(u: Use) = when (u) {
    Use.BROWSE -> R.string.use_browse; Use.MUSIC -> R.string.use_music; Use.VIDEO_HD -> R.string.use_hd; Use.VIDEO_4K -> R.string.use_4k
    Use.CALLS -> R.string.use_calls; Use.GAMING -> R.string.use_gaming; Use.UPLOADS -> R.string.use_uploads
}

fun linkName(l: com.zirakusa.redes.data.Link) = when (l) {
    com.zirakusa.redes.data.Link.WIFI -> R.string.wifi; com.zirakusa.redes.data.Link.CELLULAR -> R.string.mobile_data
    com.zirakusa.redes.data.Link.ETHERNET -> R.string.ethernet; com.zirakusa.redes.data.Link.VPN -> R.string.vpn
    com.zirakusa.redes.data.Link.NONE -> R.string.no_connection
}
