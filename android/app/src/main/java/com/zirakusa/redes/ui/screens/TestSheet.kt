package com.zirakusa.redes.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.redes.R
import com.zirakusa.redes.data.LiveTest
import com.zirakusa.redes.data.Phase
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors

/** «Descargar» on the sheet and its chart. */
val DownLive = Color(0xFF00BCD4)

/**
 * «Probando velocidad de Internet…»: the sheet over the dimmed screen while a test runs. On top, the path (Internet ┄ this
 * phone) with ↓ and ↑ so far, latency and jitter; then the phase («Descargar» cyan, «Subir» purple), the speed now, big,
 * and its live chart filling the bottom; under it, Cloudflare's server. ✕ stops a test started here.
 */
@Composable fun TestSheet(state: RedesState) {
    val t = state.test
    BackHandler { state.closeTest() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
        .clickable(remember { MutableInteractionSource() }, indication = null) {}) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.9f)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(RedesColors.Card).navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.test_running), Modifier.align(Alignment.Center).padding(horizontal = 48.dp), fontSize = 17.sp,
                    fontWeight = FontWeight.Bold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(state::closeTest, Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.test_stop), tint = RedesColors.Muted)
                }
            }
            LivePath(t)
            PhaseNow(t, Modifier.fillMaxWidth().padding(top = 24.dp))
            LiveChart(t, Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp))
            val colo = state.origin?.colo.orEmpty()
            Text(if (colo.isBlank()) stringResource(R.string.server_auto) else stringResource(R.string.server_auto_at, colo),
                Modifier.fillMaxWidth().padding(16.dp), color = RedesColors.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

/** Internet ┄┄ phone, with ↓ ↑ so far and the latency and jitter once measured. */
@Composable private fun LivePath(t: LiveTest) = Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PathDot(Icons.Outlined.Public)
        Canvas(Modifier.weight(1f).height(4.dp).padding(horizontal = 8.dp)) {
            drawLine(RedesColors.Muted, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(),
                StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx())))
        }
        PathDot(Icons.Outlined.Smartphone)
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("↓ " + ((t.down ?: t.downSamples.lastOrNull())?.let(::num) ?: "---") + " Mbps", color = DownLive, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text("↑ " + (t.up ?: t.upSamples.lastOrNull())?.let(::num).orEmpty().ifBlank { "---" } + " Mbps", color = UpColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        val ping = t.ping ?: t.pings.lastOrNull()
        Text(stringResource(R.string.phase_ping) + " " + (ping?.let { "${Math.round(it)} ms" } ?: "--"), color = RedesColors.Text, fontSize = 14.sp)
        Text(stringResource(R.string.test_jitter) + " " + (t.jitter?.let { "${Math.round(it)} ms" } ?: "--"), color = RedesColors.Text, fontSize = 14.sp)
    }
}

@Composable private fun PathDot(icon: ImageVector) =
    Box(Modifier.size(44.dp).clip(CircleShape).background(Look.Blue.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = Look.Blue)
    }

/** The phase in its color and the number of now, big: ms while pinging, Mbps after. */
@Composable private fun PhaseNow(t: LiveTest, modifier: Modifier) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    val (label, color) = when (t.phase) {
        Phase.DOWNLOAD -> R.string.test_download to DownLive
        Phase.UPLOAD -> R.string.test_upload to UpColor
        else -> R.string.phase_ping to RedesColors.Muted
    }
    Text(stringResource(label), color = color, fontSize = 20.sp, fontWeight = FontWeight.Medium)
    val pinging = t.phase == Phase.PING || t.phase == null
    Text(if (pinging) t.pings.lastOrNull()?.let { "${Math.round(it)}" } ?: "--" else num(t.now), fontSize = 88.sp, fontWeight = FontWeight.Light,
        color = RedesColors.Text, maxLines = 1)
    Text(if (pinging) "ms" else "Mbps", color = RedesColors.Muted, fontSize = 18.sp)
}

/** The live speed as steps, filled below, in the phase's color; scaled to the fastest tick so far. */
@Composable private fun LiveChart(t: LiveTest, modifier: Modifier) = Canvas(modifier) {
    val v = t.samples
    if (v.isEmpty() || t.phase == Phase.PING) return@Canvas
    val color = if (t.phase == Phase.UPLOAD) UpColor else DownLive
    val top = (v.max() * 1.15).takeIf { it > 0 } ?: 1.0
    val step = size.width / maxOf(v.size, 30)
    val line = Path(); val fill = Path()
    fill.moveTo(0f, size.height)
    v.forEachIndexed { i, mbps ->
        val y = size.height - (mbps / top).toFloat() * size.height
        val x0 = i * step; val x1 = x0 + step
        if (i == 0) line.moveTo(x0, y) else line.lineTo(x0, y)
        line.lineTo(x1, y); fill.lineTo(x0, y); fill.lineTo(x1, y)
    }
    fill.lineTo(v.size * step, size.height); fill.close()
    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.45f), color.copy(alpha = 0.05f))))
    drawPath(line, color, style = Stroke(2.dp.toPx()))
}
