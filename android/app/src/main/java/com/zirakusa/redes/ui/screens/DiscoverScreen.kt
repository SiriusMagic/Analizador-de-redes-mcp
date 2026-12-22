package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.redes.BleState
import com.zirakusa.familia.ui.FamiliaSkeletonList
import com.zirakusa.redes.R
import com.zirakusa.redes.data.BleDevice
import com.zirakusa.redes.data.Device
import com.zirakusa.redes.data.DeviceSort
import com.zirakusa.redes.data.Devices
import com.zirakusa.redes.data.Lan
import com.zirakusa.redes.data.Role
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors

/**
 * «Descubrir»: the devices on your own network (Wi‑Fi tab: the router is «Portal», this phone «Yo») and the Bluetooth
 * LE ones nearby (listened to only after «Buscar», until «Detener» or leaving the tab), and «Movimiento (beta)» ([MotionTab]).
 * Nothing leaves the phone and nothing is kept.
 */
@Composable fun DiscoverScreen(state: RedesState, actions: AppActions, onBack: (() -> Unit)? = { state.page = Page.MAIN }) = Sheet(stringResource(R.string.discover), onBack = onBack) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segmented(listOf(stringResource(R.string.wifi), stringResource(R.string.bluetooth), stringResource(R.string.motion)), tab, Modifier.fillMaxWidth()) { tab = it }
        when (tab) { 0 -> LanTab(state); 1 -> BleTab(state, actions); else -> MotionTab(state, actions) }
    }
}

@Composable private fun Header(count: Int, sort: (() -> Unit)?) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(R.string.devices_n, count), Modifier.weight(1f).padding(start = 4.dp), fontSize = 20.sp)
    if (sort != null) RoundButton(Icons.AutoMirrored.Outlined.Sort, stringResource(R.string.sort), onClick = sort)
}

/** «Buscar» / «Detener»: the person starts and stops every search; nothing starts on its own when the tab opens. */
@Composable fun SearchButton(running: Boolean, onStart: () -> Unit, onStop: () -> Unit, start: Int = R.string.discover_start) =
    if (running) StopButton(stringResource(R.string.discover_stop), onStop)
    else StartButton(stringResource(start), enabled = true, onClick = onStart)

@Composable private fun StopButton(text: String, onClick: () -> Unit) =
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = Look.Rounded, border = BorderStroke(1.dp, Look.Bad)) {
        Icon(Icons.Outlined.Stop, null, Modifier.size(20.dp), tint = Look.Bad)
        Text(text, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Look.Bad)
    }

@Composable private fun LanTab(state: RedesState) {
    val can = Devices.canLook(state.status)
    Header(state.devices.size, if (state.devices.isNotEmpty() && !state.looking) state::sortDevices else null)
    if (!can) return Group { Text(stringResource(R.string.discover_no_lan), Modifier.padding(20.dp), color = RedesColors.Muted) }
    SearchButton(state.looking, state::discover, state::stopDiscover)
    if (!state.looking && state.devices.isEmpty()) Group { Text(stringResource(R.string.discover_idle), Modifier.padding(20.dp), color = RedesColors.Muted) }
    if (!state.looking && state.devices.isNotEmpty()) Text(stringResource(if (state.deviceSort == DeviceSort.IP) R.string.sorted_ip else R.string.sorted_name), Modifier.padding(start = 4.dp),
        color = RedesColors.Muted, fontSize = 14.sp)
    // The first look takes a few seconds: the shape of the list while it comes.
    if (state.devices.isNotEmpty()) Group { state.devices.forEachIndexed { i, d -> if (i > 0) Divider(); DeviceRow(d, state.model) { state.openDevice(d.ip) } } }
    else if (state.looking) Group { FamiliaSkeletonList(rows = 4, avatar = 28.dp) }
    if (state.looking) {
        val total = Lan.hosts(state.status.addresses.firstOrNull { Lan.parts(it) != null }.orEmpty()).size
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Look.Blue, strokeWidth = 2.dp)
            Text(stringResource(R.string.discover_looking, state.looked, total), Modifier.padding(start = 12.dp), color = RedesColors.Muted, fontSize = 14.sp)
        }
        LinearProgressIndicator({ if (total == 0) 0f else state.looked / total.toFloat() }, Modifier.fillMaxWidth().padding(horizontal = 4.dp), color = Look.Blue, trackColor = RedesColors.Chip)
    }
    Text(stringResource(R.string.discover_lan_note), Modifier.padding(horizontal = 4.dp), color = RedesColors.Muted, fontSize = 13.sp)
}

/** Icon, name (the router, this phone's model, or what the local DNS calls it), «Portal» / «Yo» badge, and the address. */
@Composable private fun DeviceRow(d: Device, model: String, open: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(when (d.role) { Role.GATEWAY -> Icons.Outlined.Router; Role.ME -> Icons.Outlined.Smartphone; Role.OTHER -> Icons.Outlined.Devices }, null,
        Modifier.size(28.dp), tint = if (d.role == Role.OTHER) RedesColors.Muted else Look.Blue)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when (d.role) { Role.GATEWAY -> d.name.ifBlank { stringResource(R.string.router) }; Role.ME -> model.ifBlank { stringResource(R.string.this_phone) }
                Role.OTHER -> d.name.ifBlank { stringResource(kindName(d.kind)) } }, Modifier.weight(1f, fill = false), fontSize = 16.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = RedesColors.Text)
            when (d.role) {
                Role.GATEWAY -> Badge(stringResource(R.string.role_gateway), Look.Blue)
                Role.ME -> Badge(stringResource(R.string.badge_me), Look.Good)
                Role.OTHER -> Unit
            }
        }
        Text(if (d.role == Role.OTHER && d.kind != com.zirakusa.redes.data.DeviceKind.UNKNOWN && d.name.isNotBlank()) "${d.ip} · ${stringResource(kindName(d.kind))}" else d.ip,
            color = RedesColors.Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable private fun BleTab(state: RedesState, actions: AppActions) {
    val ble = state.bleState
    val listening = state.bleListening && ble == BleState.READY
    DisposableEffect(listening) {
        if (listening) actions.bleStart()
        onDispose { if (listening) actions.bleStop() }
    }
    // Leaving the tab (or Descubrir) ends the listening: the next visit starts with «Buscar» again.
    DisposableEffect(Unit) { onDispose { state.bleListening = false } }
    Header(state.ble.size, null)
    when (ble) {
        BleState.UNSUPPORTED -> Group { Text(stringResource(R.string.ble_unsupported), Modifier.padding(20.dp), color = RedesColors.Muted) }
        BleState.OFF -> Group { Text(stringResource(R.string.ble_off), Modifier.padding(20.dp), color = RedesColors.Muted) }
        BleState.NO_PERMISSION -> Card {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(Look.Blue.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.BluetoothSearching, null, Modifier.size(36.dp), tint = Look.Blue)
                }
                Text(stringResource(R.string.nearby_access), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = RedesColors.Text, textAlign = TextAlign.Center)
                Text(stringResource(R.string.ble_permission), color = RedesColors.Muted, textAlign = TextAlign.Center)
                StartButton(stringResource(R.string.ask_access), enabled = true, onClick = actions.allowBle)
            }
        }
        BleState.READY -> {
            SearchButton(listening, { state.bleListening = true }, { state.bleListening = false })
            if (state.ble.isEmpty()) Group { Text(stringResource(if (listening) R.string.ble_looking else R.string.ble_idle), Modifier.padding(20.dp), color = RedesColors.Muted) }
            else Group { state.ble.take(80).forEachIndexed { i, d -> if (i > 0) Divider(); BleRow(d) } }
        }
    }
}

@Composable private fun BleRow(d: BleDevice) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Outlined.Bluetooth, null, Modifier.size(26.dp), tint = RedesColors.AccentText)
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(d.name.ifBlank { stringResource(R.string.role_other) }, Modifier.weight(1f, fill = false), fontSize = 16.sp, maxLines = 1)
            Text("LE", Modifier.padding(start = 8.dp).clip(CircleShape).background(RedesColors.Chip).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 11.sp)
        }
        Text(d.address, color = RedesColors.Muted, fontSize = 13.sp)
    }
    Text("${d.dbm} dBm", Modifier.padding(start = 8.dp), fontSize = 15.sp)
}
