package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.redes.R
import com.zirakusa.redes.data.ApCompare
import com.zirakusa.redes.data.Chart
import com.zirakusa.redes.data.CheckRefusal
import com.zirakusa.redes.data.CommonPorts
import com.zirakusa.redes.data.DeviceKind
import com.zirakusa.redes.data.Distance
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.LatencyStats
import com.zirakusa.redes.data.Peer
import com.zirakusa.redes.data.PeerDoor
import com.zirakusa.redes.data.PeerEnd
import com.zirakusa.redes.data.Phase
import com.zirakusa.redes.data.Role
import com.zirakusa.redes.data.Source
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A kind's name for the screens. */
fun kindName(k: DeviceKind) = when (k) {
    DeviceKind.ROUTER -> R.string.kind_router; DeviceKind.PHONE -> R.string.kind_phone; DeviceKind.TABLET -> R.string.kind_tablet
    DeviceKind.COMPUTER -> R.string.kind_computer; DeviceKind.PRINTER -> R.string.kind_printer; DeviceKind.SCANNER -> R.string.kind_scanner
    DeviceKind.TV -> R.string.kind_tv; DeviceKind.SPEAKER -> R.string.kind_speaker; DeviceKind.CAMERA -> R.string.kind_camera
    DeviceKind.CONSOLE -> R.string.kind_console; DeviceKind.HOME -> R.string.kind_home; DeviceKind.STORAGE -> R.string.kind_storage
    DeviceKind.REDES -> R.string.kind_redes; DeviceKind.UNKNOWN -> R.string.role_other
}

private fun sourceName(s: Source) = when (s) { Source.DNS -> "DNS"; Source.MDNS -> "mDNS"; Source.SSDP -> "UPnP"; Source.NETBIOS -> "NetBIOS"; Source.SNMP -> "SNMP" }

@Composable private fun Line(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), color = RedesColors.Muted, fontSize = 15.sp)
    Text(value, Modifier.padding(start = 12.dp), color = RedesColors.Text, fontSize = 15.sp, maxLines = 2)
}

/**
 * «Ficha del dispositivo»: what the device said about itself (address, kind, name, each source), then «Ping» and
 * «Puertos comunes», each only when the person taps it (and only on the phone's own network, with a pause between checks).
 */
@Composable fun DeviceScreen(state: RedesState) {
    val d = state.shownDevice
    Sheet(d?.name?.ifBlank { null } ?: stringResource(d?.kind?.let(::kindName) ?: R.string.role_other), onBack = { state.page = Page.MAIN }) {
        if (d == null) { Text(stringResource(R.string.device_gone), Modifier.padding(20.dp), color = RedesColors.Muted); return@Sheet }
        val note = state.note(d.ip)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Group {
                Line(stringResource(R.string.l_ip), d.ip); Divider()
                Line(stringResource(R.string.device_kind), stringResource(when (d.role) { Role.GATEWAY -> R.string.kind_router; Role.ME -> R.string.this_phone; Role.OTHER -> kindName(d.kind) }))
                if (d.redes) { Divider(); Line(stringResource(R.string.kind_redes), stringResource(R.string.device_redes)) }
            }
            if (d.hints.isNotEmpty()) {
                SectionTitle(stringResource(R.string.device_said))
                Group { d.hints.forEachIndexed { i, h ->
                    if (i > 0) Divider()
                    Line(sourceName(h.source), listOf(h.name, h.detail).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "—" })
                } }
            }
            SectionTitle(stringResource(R.string.ping))
            Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val live = LatencyStats.of(state.devicePings)
                val shown = if (state.pinging || state.devicePings.isNotEmpty()) live else note?.ping
                if (shown != null) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column { Text(stringResource(R.string.average), color = RedesColors.Muted, fontSize = 13.sp)
                        Text(shown.average?.let { "${num(it)} ms" } ?: "—", style = MaterialTheme.typography.titleLarge, color = msTone(shown.average)) }
                    Column { Text(stringResource(R.string.loss), color = RedesColors.Muted, fontSize = 13.sp)
                        Text("${shown.lossPercent} %", style = MaterialTheme.typography.titleLarge, color = if (shown.lossPercent <= 1) Look.Good else if (shown.lossPercent <= 10) Look.Warn else Look.Bad) }
                    Column { Text(stringResource(R.string.readings), color = RedesColors.Muted, fontSize = 13.sp)
                        Text("${shown.count}", style = MaterialTheme.typography.titleLarge, color = RedesColors.Text) }
                }
                if (state.pinging) LinearProgressIndicator({ state.devicePings.size / 10f }, Modifier.fillMaxWidth(), color = Look.Blue, trackColor = RedesColors.Chip)
                StartButton(stringResource(if (state.pinging) R.string.measuring else R.string.ping_start), enabled = !state.pinging && state.portsDone < 0) { state.pingDevice() }
            } }
            SectionTitle(stringResource(R.string.ports_common))
            Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val total = CommonPorts.list.size
                if (state.portsDone >= 0) {
                    Text(stringResource(R.string.ports_checking, state.portsDone, total), color = RedesColors.Muted, fontSize = 14.sp)
                    LinearProgressIndicator({ state.portsDone / total.toFloat() }, Modifier.fillMaxWidth(), color = Look.Blue, trackColor = RedesColors.Chip)
                } else note?.ports?.let { r ->
                    if (r.open.isEmpty()) Text(stringResource(R.string.ports_none), color = RedesColors.Muted)
                    else r.open.forEach { p -> Row { Text("$p", Modifier.padding(end = 12.dp), fontWeight = FontWeight.Bold, color = RedesColors.Text); Text(CommonPorts.name(p), color = RedesColors.Muted) } }
                    if (r.silent == r.checked) Text(stringResource(R.string.ports_silent), color = RedesColors.Muted, fontSize = 13.sp)
                }
                StartButton(stringResource(R.string.ports_start, total), enabled = state.portsDone < 0 && !state.pinging) { state.checkPorts() }
                Text(stringResource(R.string.ports_note), color = RedesColors.Muted, fontSize = 13.sp)
            } }
            state.checkRefused?.let { r ->
                Text(when (r.why) {
                    CheckRefusal.TOO_SOON -> stringResource(R.string.check_wait, ((r.waitMs + 999) / 1000).toInt())
                    CheckRefusal.BUSY -> stringResource(R.string.check_busy)
                    CheckRefusal.NOT_LOCAL -> stringResource(R.string.check_not_local)
                }, color = Look.Warn, fontSize = 14.sp)
            }
        }
    }
}

/**
 * «Velocidad › Entre dispositivos»: while this page is open it looks for other phones with Redes (no port); a tap on
 * one measures ping, download and upload. The phone's own port is closed until «Permitir que otro teléfono mida».
 */
@Composable fun LanSpeedScreen(state: RedesState, actions: AppActions, zone: ZoneId = ZoneId.systemDefault()) {
    val own = Lan.own(state.status)
    DisposableEffect(own) {
        if (own != null) actions.lanLook(own)
        onDispose { actions.lanStop(); state.clearPeers() }
    }
    var typed by rememberSaveable { mutableStateOf("") }
    Sheet(stringResource(R.string.lan_speed), onBack = { state.page = Page.MAIN }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (own == null) { Group { Text(stringResource(R.string.discover_no_lan), Modifier.padding(20.dp), color = RedesColors.Muted) }; return@Column }
            DoorCard(state.door, own, actions)
            val running = state.lanPhase != null
            if (running || state.lanLast != null) Group { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (running) {
                    Text(stringResource(when (state.lanPhase) { Phase.PING -> R.string.phase_ping; Phase.UPLOAD -> R.string.upload; else -> R.string.download }),
                        color = RedesColors.Muted)
                    Text(if (state.lanPhase == Phase.PING) "—" else "${num(state.lanLive)} Mbps", style = MaterialTheme.typography.headlineMedium, color = RedesColors.Text)
                    LinearProgressIndicator({ state.lanFraction }, Modifier.fillMaxWidth(), color = Look.Blue, trackColor = RedesColors.Chip)
                } else state.lanLast?.let { r ->
                    Text(r.peer, color = RedesColors.Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("↓ ${num(r.down)}", style = MaterialTheme.typography.headlineSmall, color = DownColor)
                        Text("↑ ${num(r.up)}", style = MaterialTheme.typography.headlineSmall, color = UpColor)
                        Text("Mbps · ${num(r.ping)} ms", Modifier.padding(top = 6.dp), color = RedesColors.Muted)
                    }
                }
            } }
            if (state.lanFailed) Text(stringResource(R.string.lan_failed), color = Look.Bad, fontSize = 15.sp)
            SectionTitle(stringResource(R.string.lan_peers))
            Group {
                if (state.peers.isEmpty()) Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Look.Blue, strokeWidth = 2.dp)
                    Text(stringResource(R.string.lan_peers_none), Modifier.padding(start = 12.dp), color = RedesColors.Muted)
                }
                state.peers.forEachIndexed { i, p ->
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().clickable(enabled = !running) { state.testPeer(p) }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Smartphone, null, Modifier.size(26.dp), tint = Look.Blue)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(p.name, color = RedesColors.Text); Text("${p.ip}:${p.port}", color = RedesColors.Muted, fontSize = 13.sp) }
                        Text(stringResource(R.string.lan_test), color = Look.Blue)
                    }
                }
            }
            OutlinedTextField(typed, { typed = it.take(21) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.lan_typed)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = { if (typed.isNotBlank() && Peer.typed(typed, own) == null) Text(stringResource(R.string.lan_typed_bad)) })
            StartButton(stringResource(R.string.lan_test), enabled = !running && Peer.typed(typed, own) != null) { Peer.typed(typed, own)?.let(state::testPeer) }
            Text(stringResource(R.string.lan_half), color = RedesColors.Muted, fontSize = 13.sp)
            if (state.lanResults.isNotEmpty()) {
                SectionTitle(stringResource(R.string.all_results))
                Group { state.lanResults.take(20).forEachIndexed { i, r ->
                    if (i > 0) Divider()
                    Line("${DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(r.at).atZone(zone))} · ${r.peer}",
                        "↓ ${num(r.down)} ↑ ${num(r.up)} Mbps")
                } }
                Group { Item(stringResource(R.string.clear_history), null, onClick = { state.clearLan() }) }
            }
        }
    }
}

/** Whether this phone's port is open: closed, with the button that opens it; open, its address, for whom and until when. */
@Composable private fun DoorCard(door: PeerDoor, own: String, actions: AppActions) = Group {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (door.open) {
            Text(stringResource(R.string.lan_listening), style = MaterialTheme.typography.titleMedium, color = Look.Warn)
            Text("$own:${door.port}", style = MaterialTheme.typography.headlineSmall, color = Look.Blue)
            Text(if (door.measuring) stringResource(R.string.lan_door_measuring, door.peer.orEmpty(), door.clock) else stringResource(R.string.lan_door_left, door.clock),
                color = RedesColors.Text, fontSize = 15.sp)
            if (door.peer != null && !door.measuring) Text(stringResource(R.string.lan_door_peer, door.peer), color = RedesColors.Text, fontSize = 15.sp)
            Text(stringResource(R.string.lan_listening_hint), color = RedesColors.Muted, fontSize = 13.sp)
            StartButton(stringResource(R.string.lan_door_close), enabled = true, onClick = actions.lanClose)
        } else {
            Text(stringResource(R.string.lan_door_closed), style = MaterialTheme.typography.titleMedium, color = RedesColors.Text)
            when (door.end) {
                PeerEnd.DONE -> R.string.lan_end_done; PeerEnd.LIMIT -> R.string.lan_end_limit; PeerEnd.CAP -> R.string.lan_end_cap
                PeerEnd.LEFT -> R.string.lan_end_left; PeerEnd.FAILED -> R.string.lan_end_failed
                PeerEnd.PERSON, null -> null
            }?.let { Text(stringResource(it), color = RedesColors.Text, fontSize = 15.sp) }
            Text(stringResource(R.string.lan_door_closed_hint), color = RedesColors.Muted, fontSize = 13.sp)
            StartButton(stringResource(R.string.lan_door_allow), enabled = true) { actions.lanOpen(own) }
        }
    }
}

private val compareColors = listOf(Look.Blue, Color(0xFFB07CFF), Color(0xFF4FC3F7), Color(0xFFFFB74D))

/**
 * «Señal › Comparar puntos de acceso»: up to four access points (first, those of your own network in every band) with
 * their signal over time, distance and channel load; the best one marked. Tap a network below to add or take it out.
 */
@Composable fun CompareScreen(state: RedesState, now: Long = state.now()) = Sheet(stringResource(R.string.compare_title), onBack = { state.page = Page.MAIN }) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val rows = state.apRows
        val chosen = state.apChosen.orEmpty()
        val best = ApCompare.best(rows)
        if (rows.isEmpty()) Group { Text(stringResource(if (state.nearby.isEmpty()) R.string.compare_no_scan else R.string.compare_pick), Modifier.padding(20.dp), color = RedesColors.Muted) }
        else {
            Card { Column(Modifier.padding(16.dp)) {
                val all = rows.flatMap { r -> state.apSeries(r.ap.bssid).map { it.dbm } }
                val range = Chart.dbm(all)
                LineChart(rows.mapIndexed { i, r -> Chart.points(state.apSeries(r.ap.bssid).map { it.at to it.dbm.toDouble() }, now, 5 * 60_000L, range) to compareColors[i % compareColors.size] }, range, "dBm")
            } }
            Group { rows.forEachIndexed { i, r ->
                if (i > 0) Divider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(compareColors[i % compareColors.size]))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(state.apName(r.ap).ifBlank { stringResource(R.string.hidden_network) }, Modifier.weight(1f, fill = false), maxLines = 1, color = RedesColors.Text)
                            if (r.connected) Badge(stringResource(R.string.connected), Look.Good)
                            if (r === best && rows.size > 1) Badge(stringResource(R.string.compare_best), Look.Blue)
                        }
                        Text("${r.ap.band?.label ?: "—"} · ${stringResource(R.string.channel_is, "${r.ap.channel}")} · ${r.ap.widthMhz} MHz · ${Distance.label(r.metres)} · " +
                            stringResource(R.string.compare_load, r.load), color = RedesColors.Muted, fontSize = 13.sp)
                    }
                    Text("${r.ap.dbm} dBm", Modifier.padding(start = 8.dp), color = levelTone(r.level))
                }
            } }
        }
        SectionTitle(stringResource(R.string.compare_choose, ApCompare.MAX))
        Group { state.nearby.sortedByDescending { it.dbm }.take(30).forEachIndexed { i, ap ->
            if (i > 0) Divider()
            val on = ap.bssid.lowercase() in chosen
            Row(Modifier.fillMaxWidth().clickable { state.toggleAp(ap.bssid) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (on) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null, Modifier.size(24.dp), tint = if (on) Look.Blue else RedesColors.Muted)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(state.apName(ap).ifBlank { stringResource(R.string.hidden_network) }, maxLines = 1, color = RedesColors.Text)
                    Text("${ap.band?.label ?: "—"} · ${stringResource(R.string.channel_is, "${ap.channel}")}", color = RedesColors.Muted, fontSize = 13.sp)
                }
                Text("${ap.dbm} dBm", color = RedesColors.Muted)
            }
        } }
        Text(stringResource(R.string.compare_note), color = RedesColors.Muted, fontSize = 13.sp)
    }
}

/** «Salud del canal › Canal N»: the networks on that channel and those of nearby channels whose width spills over it. */
@Composable fun ChannelScreen(state: RedesState) {
    val (band, ch) = state.channelOpen ?: (com.zirakusa.redes.data.Band.B24 to 1)
    val d = com.zirakusa.redes.data.ChannelDetail.of(state.nearby, band, ch)
    val own = state.status.wifi?.bssid
    Sheet("${band.label} · " + stringResource(R.string.channel_is, "$ch"), onBack = { state.page = Page.MAIN }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            @Composable fun list(title: Int, aps: List<com.zirakusa.redes.data.AccessPoint>) {
                SectionTitle(stringResource(title) + " (${aps.size})")
                Group {
                    if (aps.isEmpty()) Text(stringResource(R.string.channel_none), Modifier.padding(20.dp), color = RedesColors.Muted)
                    aps.forEachIndexed { i, ap ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().clickable { state.openAp(ap) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(state.apName(ap).ifBlank { stringResource(R.string.hidden_network) }, Modifier.weight(1f, fill = false), maxLines = 1, color = RedesColors.Text)
                                    if (own != null && ap.bssid.equals(own, true)) Badge(stringResource(R.string.connected), Look.Good)
                                }
                                Text(stringResource(R.string.channel_is, "${ap.channel}") + " · ${ap.widthMhz} MHz", color = RedesColors.Muted, fontSize = 13.sp)
                            }
                            Text("${ap.dbm} dBm", color = levelTone(com.zirakusa.redes.data.SignalLevel.of(ap.dbm)))
                        }
                    }
                }
            }
            list(R.string.channel_on, d.on)
            list(R.string.channel_interfering, d.interfering)
            Text(stringResource(R.string.channel_note), color = RedesColors.Muted, fontSize = 13.sp)
        }
    }
}
