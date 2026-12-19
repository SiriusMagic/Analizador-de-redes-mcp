package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.redes.R
import com.zirakusa.redes.data.Chart
import com.zirakusa.redes.data.Link
import com.zirakusa.redes.data.Stir
import com.zirakusa.redes.data.StirChart
import com.zirakusa.redes.data.StirEvent
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * «Descubrir › Movimiento (beta)»: watches the wobble of the connected Wi‑Fi's signal between «Empezar» and «Detener» and
 * says when it moves like it does when someone walks between the phone and the router. It never sees people or animals.
 */
@Composable fun MotionTab(state: RedesState, actions: AppActions) {
    val onWifi = state.status.link == Link.WIFI
    val on = state.motionOn && onWifi
    DisposableEffect(on) {
        if (on) actions.presenceStart()
        onDispose { if (on) actions.presenceStop() }
    }
    // Leaving the tab (or Descubrir) stops it: the next visit starts with «Empezar» again.
    DisposableEffect(Unit) { onDispose { state.motionOn = false } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.motion), Modifier.padding(start = 4.dp), fontSize = 20.sp)
        Badge(stringResource(R.string.beta), Look.Warn)
    }
    if (!onWifi) return Group { Text(stringResource(R.string.motion_no_wifi), Modifier.padding(20.dp), color = RedesColors.Muted) }
    SearchButton(on, { state.motionOn = true }, { state.motionOn = false }, start = R.string.motion_start)
    if (!on && state.stirHistory.isEmpty()) Group { Text(stringResource(R.string.motion_idle), Modifier.padding(20.dp), color = RedesColors.Muted) }
    else {
        StirCard(state, on)
        if (state.stirHistory.size > 1) Group {
            val now = state.stirHistory.last().at
            val range = StirChart.range(state.stirHistory.map { it.dbm })
            Text(stringResource(R.string.motion_chart), Modifier.padding(start = 20.dp, top = 16.dp), color = RedesColors.Text, fontSize = 16.sp)
            LineChart(listOf(Chart.points(state.stirHistory.map { it.at to it.dbm.toDouble() }, now, StirChart.WINDOW_MS, range) to Look.Blue), range, "dBm",
                Modifier.padding(16.dp), fill = true)
        }
        if (state.stirEvents.isNotEmpty()) {
            Text(stringResource(R.string.motion_events, state.stirEvents.size), Modifier.padding(start = 4.dp, top = 4.dp), fontSize = 18.sp)
            Group { state.stirEvents.forEachIndexed { i, e -> if (i > 0) Divider(); EventRow(e) } }
        }
    }
    Text(stringResource(R.string.motion_note), Modifier.padding(horizontal = 4.dp), color = RedesColors.Muted, fontSize = 13.sp)
}

/** The big answer: a round icon, what it means and, once it has learned the signal, the movement level and wobble. */
@Composable private fun StirCard(state: RedesState, on: Boolean) = Card {
    val r = state.stir
    val (icon, color, title, hint) = when {
        !on -> Look4(Icons.Outlined.SelfImprovement, RedesColors.Muted, R.string.motion_stopped, R.string.motion_stopped_hint)
        else -> when (r.stir) {
            Stir.CALIBRATING -> Look4(Icons.Outlined.HourglassTop, Look.Blue, R.string.motion_calibrating, R.string.motion_calibrating_hint)
            Stir.STILL -> Look4(Icons.Outlined.SelfImprovement, Look.Good, R.string.motion_still, R.string.motion_still_hint)
            Stir.MAYBE -> Look4(Icons.AutoMirrored.Outlined.DirectionsWalk, Look.Warn, R.string.motion_maybe, R.string.motion_maybe_hint)
            Stir.MOTION -> Look4(Icons.AutoMirrored.Outlined.DirectionsWalk, Look.Bad, R.string.motion_detected, R.string.motion_detected_hint)
            Stir.PHONE_MOVED -> Look4(Icons.Outlined.PhoneAndroid, Look.Warn, R.string.motion_phone_moved, R.string.motion_phone_moved_hint)
            Stir.NO_WIFI -> Look4(Icons.Outlined.WifiOff, RedesColors.Muted, R.string.motion_lost_wifi, R.string.motion_no_wifi)
        }
    }
    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(30.dp), tint = color)
            }
            Column(Modifier.padding(start = 16.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = RedesColors.Text)
                Text(stringResource(hint), color = RedesColors.Muted, fontSize = 14.sp)
            }
        }
        if (on && r.stir in setOf(Stir.STILL, Stir.MAYBE, Stir.MOTION)) {
            Text(stringResource(R.string.motion_level, r.score), color = RedesColors.Text, fontSize = 15.sp)
            LinearProgressIndicator({ r.score / 100f }, Modifier.fillMaxWidth(), color = color, trackColor = RedesColors.Chip)
            Text(stringResource(R.string.motion_wobble, db(r.spreadDb), db(r.noiseDb)), color = RedesColors.Muted, fontSize = 13.sp)
        }
    }
}

private data class Look4(val icon: ImageVector, val color: Color, val title: Int, val hint: Int)

private fun db(v: Double) = String.format(Locale.getDefault(), "%.1f", v)

private val clock = DateTimeFormatter.ofPattern("HH:mm:ss")

@Composable private fun EventRow(e: StirEvent) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.AutoMirrored.Outlined.DirectionsWalk, null, Modifier.size(24.dp), tint = Look.Bad)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Text(Instant.ofEpochMilli(e.start).atZone(ZoneId.systemDefault()).format(clock), fontSize = 16.sp, color = RedesColors.Text)
        Text(if (e.end == null) stringResource(R.string.motion_event_now) else stringResource(R.string.motion_event_seconds, ((e.end - e.start) / 1000).coerceAtLeast(1)),
            color = RedesColors.Muted, fontSize = 14.sp)
    }
    Text("${e.peak} %", fontSize = 15.sp, color = RedesColors.Text)
}
