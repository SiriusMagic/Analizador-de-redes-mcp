package com.zirakusa.redes.ui.screens

import androidx.activity.compose.BackHandler
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zirakusa.redes.R
import com.zirakusa.redes.data.Heat
import com.zirakusa.redes.data.Light
import com.zirakusa.redes.data.SurveyPoint
import com.zirakusa.redes.data.SurveyStore
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val Dark = Color(0xFF0B0F14)
private val Panel = Color(0xCC111821)
private val OnDark = Color(0xFFF2F4F7)
private val DimText = Color(0xFFA9B4C2)
private val LightBlue = Color(0xFF64B5F6)

/** A dBm's colour for Compose. */
fun heatColor(dbm: Int) = Color(Heat.color(dbm))

/**
 * «Crear nueva exploración», full screen and dark: what the camera sees (or the map, without camera) with the signal
 * of now as a coloured hexagon, the route so far, the dBm legend, a warning when it is too dark, and the access point
 * with its dBm at the bottom. «Hecho» keeps it. Before, the camera permission is explained (or «Seguir sin cámara»).
 */
@Composable fun SurveyScreen(state: RedesState, actions: AppActions) {
    var leaving by rememberSaveable { mutableStateOf(false) }
    val name = stringResource(R.string.survey_name, state.surveys.size + 1)
    fun close() { if (state.walkPoints.size < SurveyStore.MIN_POINTS) state.cancelSurvey() else leaving = true }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().background(Dark)) {
        if (!state.canCamera && !state.noCamera) return@Box CameraPermission(state, actions)
        // Steps and compass only while this screen is in front.
        LifecycleResumeEffect(Unit) {
            actions.startMotion({ state.heading = it }, { state.stepTaken() })
            onPauseOrDispose { actions.stopMotion() }
        }
        if (state.canCamera && !state.noCamera) CameraPreview { state.lowLight = Light.isLow(it) }
        else HeatMap(state.walkPoints, Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(1f).padding(24.dp), live = true, heading = state.heading, dark = true)
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(::close) { Icon(Icons.Outlined.Close, stringResource(R.string.close), tint = OnDark) }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.survey_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = OnDark)
                    Text(pluralStringResource(R.plurals.survey_steps, state.walkSteps, state.walkSteps, distance(state.walkPoints)),
                        style = MaterialTheme.typography.bodySmall, color = DimText)
                }
                TextButton({ state.finishSurvey(name) }, enabled = state.walkPoints.size >= SurveyStore.MIN_POINTS) {
                    Text(stringResource(R.string.survey_done), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        color = if (state.walkPoints.size >= SurveyStore.MIN_POINTS) LightBlue else DimText)
                }
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.lowLight) Notice(Icons.Outlined.WarningAmber, stringResource(R.string.low_light), Look.Warn)
                if (state.status.wifi == null) Notice(Icons.Outlined.WarningAmber, stringResource(R.string.survey_no_wifi), Look.Warn)
                else if (state.walkSteps == 0) Notice(null, stringResource(R.string.survey_hint), OnDark)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (state.canCamera && !state.noCamera) HeatMap(state.walkPoints, Modifier.align(Alignment.TopEnd).padding(12.dp).size(132.dp),
                    live = true, heading = state.heading, dark = true)
                state.status.wifi?.let { Hexagon(it.dbm, Modifier.align(if (state.canCamera && !state.noCamera) Alignment.Center else Alignment.TopCenter)) }
            }
            Legend(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            ApBar(state)
        }
    }
    if (leaving) AlertDialog({ leaving = false }, title = { Text(stringResource(R.string.survey_discard_title)) },
        confirmButton = { TextButton({ leaving = false; state.finishSurvey(name) }) { Text(stringResource(R.string.survey_done)) } },
        dismissButton = { TextButton({ leaving = false; state.cancelSurvey() }) { Text(stringResource(R.string.survey_discard), color = Look.Bad) } })
}

private fun distance(p: List<SurveyPoint>) = p.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }.sum().toInt()

@Composable private fun Notice(icon: androidx.compose.ui.graphics.vector.ImageVector?, text: String, tint: Color) =
    Row(Modifier.clip(Look.Rounded).background(Panel).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { Icon(it, null, Modifier.padding(end = 8.dp).size(20.dp), tint = tint) }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (icon == null) OnDark else tint)
    }

/** The signal of now in the space in front: a hexagon of its colour with the dBm in the middle. */
@Composable private fun Hexagon(dbm: Int, modifier: Modifier) = Box(modifier.size(170.dp), contentAlignment = Alignment.Center) {
    val c = heatColor(dbm)
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2 - 6.dp.toPx(); val cx = size.width / 2; val cy = size.height / 2
        val hex = Path().apply {
            for (i in 0 until 6) {
                val a = Math.toRadians(60.0 * i - 90).toFloat()
                if (i == 0) moveTo(cx + r * cos(a), cy + r * sin(a)) else lineTo(cx + r * cos(a), cy + r * sin(a))
            }
            close()
        }
        drawPath(hex, c.copy(alpha = 0.32f)); drawPath(hex, c, style = Stroke(4.dp.toPx()))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$dbm", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = OnDark)
        Text("dBm", style = MaterialTheme.typography.bodyMedium, color = OnDark)
    }
}

/** The colours from −30 (strong) to −90 dBm (weak). */
@Composable fun Legend(modifier: Modifier = Modifier, dark: Boolean = true) = Column(modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Brush.horizontalGradient(Heat.legend.map(::heatColor))))
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Heat.legend.forEach { Text("$it", style = MaterialTheme.typography.labelSmall, color = if (dark) DimText else RedesColors.Muted) }
    }
}

/** The access point now: name, band and address, and its dBm in its colour. */
@Composable private fun ApBar(state: RedesState) = Row(Modifier.fillMaxWidth().background(Panel).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
    val w = state.status.wifi
    Icon(Icons.Outlined.Router, null, Modifier.size(32.dp), tint = OnDark)
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
        Text(w?.ssid ?: stringResource(if (w == null) R.string.no_wifi_short else R.string.wifi_hidden_name), style = MaterialTheme.typography.titleMedium,
            color = OnDark, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (w != null) Text(listOfNotNull(w.band?.label, w.bssid?.uppercase()).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = DimText)
    }
    Text(w?.let { "${it.dbm} dBm" } ?: "—", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
        color = w?.let { heatColor(it.dbm) } ?: DimText)
}

/** What the camera sees, and its brightness about once a second. No frame is kept. */
@Composable private fun CameraPreview(onBrightness: (Int) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val controller = remember {
        var last = 0L
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            setImageAnalysisAnalyzer(ContextCompat.getMainExecutor(context)) { frame ->
                val now = System.currentTimeMillis()
                if (now - last >= 1_000) {
                    last = now
                    val buffer = frame.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                    onBrightness(Light.average(bytes))
                }
                frame.close()
            }
        }
    }
    DisposableEffect(owner) { controller.bindToLifecycle(owner); onDispose { controller.unbind() } }
    AndroidView({ PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER } }, Modifier.fillMaxSize())
}

/** Why the camera is asked for; without it the exploration works the same, with the map instead. */
@Composable private fun CameraPermission(state: RedesState, actions: AppActions) =
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Box(Modifier.size(96.dp).clip(CircleShape).background(Panel), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(48.dp), tint = LightBlue)
        }
        Text(stringResource(R.string.camera_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = OnDark)
        Text(stringResource(if (state.cameraAsked) R.string.camera_denied else R.string.camera_why), style = MaterialTheme.typography.bodyLarge,
            color = DimText, textAlign = TextAlign.Center)
        StartButton(stringResource(if (state.cameraAsked) R.string.open_app_settings else R.string.allow_camera), enabled = true,
            onClick = if (state.cameraAsked) actions.appSettings else actions.allowCamera)
        OutlinedButton({ state.noCamera = true }, Modifier.fillMaxWidth(), shape = Look.Rounded) {
            Text(stringResource(R.string.without_camera), color = OnDark)
        }
        TextButton({ state.cancelSurvey() }) { Text(stringResource(R.string.cancel), color = DimText) }
    }

/**
 * The heat map of a walk: squares of 1 m in the colour of their signal, the route in blue, where it started and (while
 * walking) where you are and which way you face. North up.
 */
@Composable fun HeatMap(points: List<SurveyPoint>, modifier: Modifier = Modifier, live: Boolean = false, heading: Float = 0f, dark: Boolean = false) {
    val bg = if (dark) Color(0x99000000) else RedesColors.Chip
    Canvas(modifier.clip(RoundedCornerShape(12.dp)).background(bg).then(if (dark) Modifier.border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp)) else Modifier)) {
        val box = Heat.box(points)
        val side = size.minDimension
        val ox = (size.width - side) / 2; val oy = (size.height - side) / 2
        fun px(x: Float) = ox + box.fx(x) * side
        fun py(y: Float) = oy + box.fy(y) * side
        val cell = side / box.side
        Heat.grid(points).forEach { g -> drawCircle(heatColor(g.dbm).copy(alpha = 0.6f), cell * 0.95f, Offset(px(g.col + 0.5f), py(g.row + 0.5f))) }
        val stroke = (side / 70).coerceIn(2f, 6f)
        points.zipWithNext { a, b -> drawLine(Color(0xFF1976D2), Offset(px(a.x), py(a.y)), Offset(px(b.x), py(b.y)), stroke, StrokeCap.Round) }
        points.firstOrNull()?.let { drawCircle(Color.White, stroke * 1.6f, Offset(px(it.x), py(it.y))); drawCircle(Color(0xFF1976D2), stroke * 1.1f, Offset(px(it.x), py(it.y))) }
        if (live) points.lastOrNull()?.let { p ->
            val at = Offset(px(p.x), py(p.y)); val len = stroke * 5
            drawLine(Color.White, at, Offset(at.x + len * sin(heading), at.y - len * cos(heading)), stroke, StrokeCap.Round)
            drawCircle(Color.White, stroke * 1.8f, at)
        }
    }
}
