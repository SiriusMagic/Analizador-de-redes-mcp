package com.zirakusa.redes.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.zirakusa.familia.ui.FamiliaFieldError
import com.zirakusa.familia.ui.FamiliaOfflineBanner
import com.zirakusa.redes.R
import com.zirakusa.redes.data.Hosts
import com.zirakusa.redes.data.Ping
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors

/**
 * «Latencia de red»: the router, Cloudflare and the hosts the person added, each with its address, a small line of its last
 * answers and the milliseconds now (measured each second while open). ⋮ → «Agregar nuevo» (a sheet to type a name or an
 * address) or «Editar lista» (⊖ removes a typed host, ≡ drags to reorder, «Hecho» finishes).
 */
@Composable fun LatencyScreen(state: RedesState) {
    var adding by rememberSaveable { mutableStateOf(false) }
    BackHandler(state.editingHosts && !adding) { state.editingHosts = false }
    Box(Modifier.fillMaxSize().background(RedesColors.Background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            LatencyTopBar(state) { adding = true }
            // Cloudflare and the typed hosts need the internet: «Sin conexión» while the phone has none (the router still answers).
            FamiliaOfflineBanner()
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding()) {
                Group(Modifier.padding(top = 8.dp)) { HostRows(state) }
                Text(stringResource(R.string.latency_page_hint), Modifier.padding(12.dp), color = RedesColors.Muted, fontSize = 13.sp)
            }
        }
        if (adding) AddHostSheet(state) { adding = false }
    }
}

@Composable private fun LatencyTopBar(state: RedesState, onAdd: () -> Unit) =
    Box(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp)) {
        IconButton({ state.editingHosts = false; state.page = Page.MAIN }, Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = RedesColors.Muted)
        }
        Text(stringResource(R.string.latency_title), Modifier.align(Alignment.Center).padding(horizontal = 96.dp), fontSize = 20.sp,
            fontWeight = FontWeight.Bold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.align(Alignment.CenterEnd)) {
            if (state.editingHosts) TextButton({ state.editingHosts = false }) {
                Text(stringResource(R.string.latency_done), color = Look.Blue, fontSize = 18.sp)
            } else {
                var menu by remember { mutableStateOf(false) }
                IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.latency_more), tint = RedesColors.Muted) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(stringResource(R.string.latency_add)) }, { menu = false; onAdd() },
                        trailingIcon = { Icon(Icons.Outlined.Add, null, tint = Look.Blue) })
                    HorizontalDivider(color = RedesColors.Chip)
                    DropdownMenuItem({ Text(stringResource(R.string.latency_edit)) }, { menu = false; state.editingHosts = true },
                        trailingIcon = { Icon(Icons.Outlined.Edit, null, tint = Look.Blue) })
                }
            }
        }
    }

/** What a row shows: its picture, name, the address under it and its readings. */
private class HostRow(val id: String, val icon: ImageVector?, val name: String, val address: String, val pings: List<Ping>)

@Composable private fun rowOf(state: RedesState, id: String) = when (id) {
    Hosts.PORTAL -> HostRow(id, Icons.Outlined.Router, stringResource(R.string.latency_portal), state.status.gateway.ifBlank { "—" }, state.gatewayPings)
    Hosts.CLOUDFLARE -> HostRow(id, Icons.Outlined.Cloud, stringResource(R.string.latency_cloudflare), "speed.cloudflare.com", state.internetPings)
    else -> HostRow(id, null, id, state.hostAddresses[id]?.takeIf { it != id }.orEmpty(), state.hostPings[id].orEmpty())
}

@Composable private fun HostRows(state: RedesState) {
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowPx by remember { mutableIntStateOf(1) }
    state.hosts.forEachIndexed { i, id ->
        val row = rowOf(state, id)
        if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = RedesColors.Chip)
        val up = stringResource(R.string.latency_move_up, row.name)
        val down = stringResource(R.string.latency_move_down, row.name)
        Row(Modifier.fillMaxWidth().onSizeChanged { rowPx = maxOf(1, it.height) }.zIndex(if (dragging == id) 1f else 0f)
            .graphicsLayer { translationY = if (dragging == id) offset else 0f }
            .background(if (dragging == id) RedesColors.Chip else Color.Transparent)
            .then(if (state.editingHosts) Modifier.semantics { customActions = listOf(
                CustomAccessibilityAction(up) { state.moveHost(i, i - 1); true }, CustomAccessibilityAction(down) { state.moveHost(i, i + 1); true }) }
                else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.editingHosts && !Hosts.fixed(id)) {
                val remove = stringResource(R.string.latency_remove, row.name)
                Icon(Icons.Filled.RemoveCircle, remove, Modifier.padding(end = 12.dp).size(28.dp).clip(RoundedCornerShape(50))
                    .clickable(onClickLabel = remove) { state.removeHost(id) }, tint = Look.Bad)
            }
            HostBadge(row.icon, row.name, 44.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 6.dp)) {
                Text(row.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (row.address.isNotBlank()) Text(row.address, fontSize = 13.sp, color = RedesColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (state.editingHosts) {
                Icon(Icons.Outlined.DragHandle, stringResource(R.string.latency_reorder), Modifier.size(36.dp).pointerInput(id) {
                    detectVerticalDragGestures(onDragStart = { dragging = id; offset = 0f }, onDragEnd = { dragging = null; offset = 0f },
                        onDragCancel = { dragging = null; offset = 0f }) { change, dy ->
                        change.consume()
                        offset += dy
                        val at = state.hosts.indexOf(id)
                        if (offset > rowPx / 2f && at < state.hosts.lastIndex) { state.moveHost(at, at + 1); offset -= rowPx }
                        else if (offset < -rowPx / 2f && at > 0) { state.moveHost(at, at - 1); offset += rowPx }
                    }
                }, tint = RedesColors.Muted)
            } else {
                Sparkline(row.pings, Modifier.width(52.dp).height(26.dp))
                val ms = recent(row.pings)
                Text(ms?.let { "${Math.round(it)} ms" } ?: if (row.pings.isEmpty()) "…" else "—", Modifier.width(68.dp),
                    fontSize = 18.sp, color = msTone(ms), textAlign = TextAlign.End, maxLines = 1)
            }
        }
    }
}

/** The last answers as a thin grey line (lost ones are skipped); flat until there are two. */
@Composable fun Sparkline(pings: List<Ping>, modifier: Modifier) = Canvas(modifier) {
    val v = pings.takeLast(20).mapNotNull { it.ms }
    val color = RedesColors.Muted.copy(alpha = 0.6f)
    if (v.size < 2) { drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), StrokeCap.Round); return@Canvas }
    val lo = v.min(); val span = (v.max() - lo).takeIf { it > 0.5 } ?: 1.0
    val path = Path()
    v.forEachIndexed { i, ms ->
        val x = size.width * i / (v.size - 1)
        val y = size.height - 2.dp.toPx() - ((ms - lo) / span).toFloat() * (size.height - 4.dp.toPx())
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
}

/** «Agregar nuevo host»: a sheet from the bottom over the dimmed page, ✕ · title · «Guardar», and the box to type in. */
@Composable private fun AddHostSheet(state: RedesState, onClose: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    BackHandler { onClose() }
    // Checked as the person types: a bad name, one already in the list or a full list shows under the box at once.
    val problem = Hosts.check(state.hosts, typed)
    val valid = Hosts.clean(typed) != null && problem == null
    fun save() { if (state.addHost(typed) == Hosts.Added.ADDED) onClose() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable(onClickLabel = stringResource(R.string.close), onClick = onClose)) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(RedesColors.Background).clickable(enabled = false) {}.navigationBarsPadding().imePadding().padding(bottom = 16.dp)) {
            Box(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp)) {
                IconButton(onClose, Modifier.align(Alignment.CenterStart)) { Icon(Icons.Outlined.Close, stringResource(R.string.close), tint = RedesColors.Muted) }
                Text(stringResource(R.string.latency_add_title), Modifier.align(Alignment.Center).padding(horizontal = 96.dp), fontSize = 19.sp,
                    fontWeight = FontWeight.Bold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(::save, Modifier.align(Alignment.CenterEnd), enabled = valid) {
                    Text(stringResource(R.string.save), fontSize = 18.sp, color = if (valid) Look.Blue else Look.Blue.copy(alpha = 0.4f))
                }
            }
            Text(stringResource(R.string.latency_add_hint), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = RedesColors.Text, fontSize = 15.sp)
            OutlinedTextField(typed, { typed = it.take(260).replace("\n", "") }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                singleLine = true, placeholder = { Text(stringResource(R.string.latency_host_name)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { if (valid) save() }),
                isError = problem != null, shape = RoundedCornerShape(16.dp))
            FamiliaFieldError(when (problem) {
                Hosts.Added.REPEATED -> stringResource(R.string.latency_repeated)
                Hosts.Added.FULL -> stringResource(R.string.latency_full)
                Hosts.Added.INVALID -> stringResource(R.string.latency_bad_host)
                else -> null
            }, Modifier.padding(horizontal = 20.dp))
        }
    }
}
