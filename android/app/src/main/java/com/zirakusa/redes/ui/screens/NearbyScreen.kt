package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.WifiFind
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.familia.ui.FamiliaEmptyState
import com.zirakusa.redes.R
import com.zirakusa.redes.data.AccessPoint
import com.zirakusa.redes.data.Band
import com.zirakusa.redes.data.ChannelGrade
import com.zirakusa.redes.data.ChannelHealth
import com.zirakusa.redes.data.ChannelHealthList
import com.zirakusa.redes.data.Radio
import com.zirakusa.redes.data.SignalLevel
import com.zirakusa.redes.data.Spectrum
import com.zirakusa.redes.ui.AppActions
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors

/** One colour per network on the chart and its dot in the list; yours is always the accent. */
private val NetColors = listOf(Color(0xFFF48FB1), Color(0xFF9FA8FF), Color(0xFFFFD54F), Color(0xFF80DEEA), Color(0xFFFFAB91),
    Color(0xFFCE93D8), Color(0xFFA5D6A7), Color(0xFF90CAF9), Color(0xFFFFCC80), Color(0xFFB0BEC5))

/** A network's colour: the accent for yours, else one of [NetColors] that stays the same for its MAC. */
fun netColor(ap: AccessPoint, ownBssid: String?) =
    if (ap.bssid.equals(ownBssid, true)) RedesColors.Accent else NetColors[Math.floorMod(ap.bssid.lowercase().hashCode(), NetColors.size)]

/**
 * «Escanear»: the Wi‑Fi networks around. Chips by band (with how many), your network on top, then «Escaneo de SSID»
 * (the spectrum of the band and every network, each opening its page) or «Salud del canal» (every channel graded by how
 * busy it is, yours and the advised one marked). The magnifier filters by name or MAC.
 */
@Composable fun NearbyScreen(state: RedesState, actions: AppActions) {
    var filter by rememberSaveable { mutableStateOf<Band?>(null) }
    var sub by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.tab_nearby), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = RedesColors.Text)
            if (state.canScan) {
                IconButton({ searching = !searching; if (!searching) query = "" }) {
                    Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, stringResource(R.string.search), tint = Look.Blue)
                }
                IconButton(actions.scan) { Icon(Icons.Outlined.Refresh, stringResource(R.string.scan_again), tint = Look.Blue) }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!state.canScan) {
                Card { Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.WifiFind, null, Modifier.size(48.dp), tint = Look.Blue)
                    Text(stringResource(R.string.allow_scan_text), color = RedesColors.Muted, textAlign = TextAlign.Center)
                    StartButton(stringResource(R.string.allow), enabled = true, onClick = actions.allowWifi)
                } }
                return@Column
            }
            if (searching) OutlinedTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text(stringResource(R.string.search_networks)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = Look.Rounded)
            val ownBssid = state.status.wifi?.bssid
            val counts = Spectrum.counts(state.nearby)
            BandChips(filter, state.nearby.size, counts) { filter = it }
            val shown = state.nearby.filter { ap -> (filter == null || ap.band == filter) && (query.isBlank() ||
                state.apName(ap).contains(query.trim(), true) || ap.ssid.contains(query.trim(), true) || ap.bssid.contains(query.trim(), true)) }
            val own = state.nearby.firstOrNull { it.bssid.equals(ownBssid, true) }
            own?.takeIf { filter == null || it.band == filter }?.let { ConnectedCard(state, it) { state.openAp(it) } }
            PillTabs(listOf(stringResource(R.string.ssid_scan), stringResource(R.string.channel_health)), sub) { sub = it }
            if (sub == 0) {
                val band = filter ?: own?.band ?: counts.maxByOrNull { it.value }?.key ?: Band.B24
                Card { Column(Modifier.padding(start = 8.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
                    Row(Modifier.padding(start = 12.dp, bottom = 8.dp)) {
                        Text(stringResource(R.string.spectrum), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = RedesColors.Text)
                        Text(band.label, color = RedesColors.Muted)
                    }
                    val inBand = shown.filter { it.band == band }
                    SpectrumChart(inBand, band, ownBssid, null)
                    if (inBand.isEmpty()) Text(stringResource(R.string.spectrum_empty, band.label), Modifier.padding(12.dp), color = RedesColors.Muted)
                } }
                SectionTitle(pluralStringResource(R.plurals.networks_found, shown.size, shown.size))
                when {
                    state.nearby.isEmpty() -> FamiliaEmptyState(Icons.Outlined.WifiFind, stringResource(R.string.empty_networks_title),
                        stringResource(R.string.no_networks), actionLabel = stringResource(R.string.scan_again), onAction = actions.scan)
                    shown.isEmpty() -> FamiliaEmptyState(Icons.Outlined.SearchOff, stringResource(R.string.empty_search_title),
                        stringResource(R.string.no_match), actionLabel = stringResource(R.string.clear_search).takeIf { query.isNotBlank() || filter != null },
                        onAction = { query = ""; filter = null })
                    else -> Card { shown.take(60).forEachIndexed { i, ap -> if (i > 0) Divider(); ApRow(state, ap, ap.bssid.equals(ownBssid, true)) { state.openAp(ap) } } }
                }
            } else {
                state.advice?.let { a ->
                    Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.your_channel, a.current, a.band.label), style = MaterialTheme.typography.titleMedium, color = RedesColors.Text)
                        Text(stringResource(if (a.worthChanging) R.string.advice_change else R.string.advice_ok, a.best), color = RedesColors.Muted)
                    } }
                }
                val bands = filter?.let { listOf(it) } ?: Band.entries.filter { (counts[it] ?: 0) > 0 || own?.band == it }.ifEmpty { listOf(Band.B24) }
                bands.forEach { b ->
                    SectionTitle(b.label)
                    Card { ChannelHealthList.of(state.nearby, b, own).forEachIndexed { i, h -> if (i > 0) Divider(); HealthRow(h) { state.openChannel(b, h.channel) } } }
                }
            }
        }
    }
}

/** «Todos (12)», «2,4 GHz (8)»… */
@Composable private fun BandChips(selected: Band?, all: Int, counts: Map<Band, Int>, onSelect: (Band?) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Look.Blue, selectedLabelColor = Color.White)
        FilterChip(selected == null, { onSelect(null) }, { Text(stringResource(R.string.all_n, all)) }, colors = colors, shape = CircleShape)
        Band.entries.forEach { b -> FilterChip(selected == b, { onSelect(b) }, { Text("${b.label} (${counts[b] ?: 0})") }, colors = colors, shape = CircleShape) }
    }

/** Your network: name, «CONECTADA», channel and band, and its dBm. */
@Composable private fun ConnectedCard(state: RedesState, ap: AccessPoint, onOpen: () -> Unit) = Card(Modifier.clickable(role = Role.Button, onClick = onOpen)) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(RedesColors.Accent)
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.apName(ap).ifEmpty { stringResource(R.string.hidden_network) }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Badge(stringResource(R.string.connected_badge), Look.Good)
            }
            Text("${stringResource(R.string.channel_is, Spectrum.channels(ap))} · ${ap.band?.label.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
        }
        Text("${ap.dbm} dBm", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = levelTone(SignalLevel.of(ap.dbm)))
    }
}

/** A small coloured label («CONECTADA», «Tu canal», «Recomendado»). */
@Composable fun Badge(text: String, color: Color, modifier: Modifier = Modifier) = Text(text, modifier.padding(start = 8.dp).clip(CircleShape)
    .background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp), color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)

/** A network: its colour, name (yours or its own), MAC, channel and band, padlock, dBm; opens its page. */
@Composable private fun ApRow(state: RedesState, ap: AccessPoint, yours: Boolean, onOpen: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(netColor(ap, if (yours) ap.bssid else null))
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.apName(ap).ifEmpty { stringResource(R.string.hidden_network) }, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge,
                    color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (yours) Badge(stringResource(R.string.yours), Look.Good)
                Icon(if (ap.security.weak) Icons.Outlined.LockOpen else Icons.Outlined.Lock, ap.security.label, Modifier.padding(start = 6.dp).size(14.dp),
                    tint = if (ap.security.weak) Look.Bad else RedesColors.Muted)
            }
            Text(ap.bssid.uppercase(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = RedesColors.Muted)
            Text("${stringResource(R.string.channel_is, Spectrum.channels(ap))} · ${ap.band?.label.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${ap.dbm} dBm", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = levelTone(SignalLevel.of(ap.dbm)))
            Bars(Radio.bars(ap.dbm), Modifier.padding(top = 2.dp))
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = RedesColors.Muted)
    }

/** «Canal 6 · 3 redes», its load as a bar and its grade («Excelente»…). */
@Composable private fun HealthRow(h: ChannelHealth, open: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.width(92.dp)) {
        Text(stringResource(R.string.channel_is, "${h.channel}"), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = RedesColors.Text)
        Text(pluralStringResource(R.plurals.channel_networks, h.networks, h.networks), style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
    }
    Column(Modifier.weight(1f).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            if (h.yours) Badge(stringResource(R.string.your_channel_badge), Look.Blue, Modifier.padding(end = 4.dp))
            if (h.advised) Badge(stringResource(R.string.advised_badge), Look.Good)
        }
        LoadBar(h.load / 100f, gradeTone(h.grade))
    }
    Text(stringResource(gradeName(h.grade)), Modifier.width(76.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold, color = gradeTone(h.grade))
}

fun gradeTone(g: ChannelGrade) = when (g) { ChannelGrade.EXCELLENT, ChannelGrade.GOOD -> Look.Good; ChannelGrade.FAIR -> Look.Warn; ChannelGrade.POOR -> Look.Bad }
fun gradeName(g: ChannelGrade) = when (g) {
    ChannelGrade.EXCELLENT -> R.string.sig_excellent; ChannelGrade.GOOD -> R.string.sig_good; ChannelGrade.FAIR -> R.string.sig_fair; ChannelGrade.POOR -> R.string.grade_poor
}

@Composable private fun LoadBar(f: Float, color: Color) {
    val track = RedesColors.Chip
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        drawRoundRect(track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
        drawRoundRect(color, size = size.copy(width = size.width * f.coerceIn(0.02f, 1f)), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
    }
}

/**
 * The chart: dBm up the side (−95 … −30), channels along the bottom, one trapezoid per network. With [highlight], that
 * network is drawn strong and the rest faint (the access point's page).
 */
@Composable fun SpectrumChart(aps: List<AccessPoint>, band: Band, ownBssid: String?, highlight: String?) {
    val measurer = rememberTextMeasurer()
    val label = TextStyle(color = RedesColors.Muted, fontSize = 11.sp)
    val lines = RedesColors.Chip
    val axis = Spectrum.axis(band)
    val bells = Spectrum.bells(aps, band).sortedBy { it.ap.bssid.equals(highlight ?: ownBssid, true) } // the chosen one on top
    Canvas(Modifier.fillMaxWidth().height(220.dp)) {
        val left = 34.dp.toPx(); val bottom = 22.dp.toPx(); val top = 6.dp.toPx()
        val w = size.width - left; val h = size.height - bottom - top
        fun x(mhz: Double) = left + (axis.x(mhz) * w).toFloat()
        fun y(dbm: Int) = top + ((1 - Spectrum.y(dbm)) * h).toFloat()
        Spectrum.gridDbm.forEach { d ->
            drawLine(lines, Offset(left, y(d)), Offset(size.width, y(d)), 1.dp.toPx())
            val t = measurer.measure("$d", label)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y(d) - t.size.height / 2f))
        }
        drawLine(lines, Offset(left, y(Spectrum.FLOOR)), Offset(size.width, y(Spectrum.FLOOR)), 1.dp.toPx())
        axis.ticks.forEach { (ch, mhz) ->
            val px = x(mhz.toDouble())
            drawLine(lines.copy(alpha = 0.6f), Offset(px, top), Offset(px, y(Spectrum.FLOOR)), 1.dp.toPx())
            val t = measurer.measure("$ch", label)
            drawText(t, topLeft = Offset((px - t.size.width / 2f).coerceIn(left - 6.dp.toPx(), size.width - t.size.width), size.height - t.size.height))
        }
        clipRect(left, 0f, size.width, y(Spectrum.FLOOR)) {
            bells.forEach { b ->
                val strong = if (highlight != null) b.ap.bssid.equals(highlight, true) else b.ap.bssid.equals(ownBssid, true)
                val faint = highlight != null && !strong
                val c = if (faint) lines else netColor(b.ap, ownBssid)
                val path = Path().apply {
                    moveTo(x(b.lo), y(Spectrum.FLOOR)); lineTo(x(b.topLo), y(b.dbm)); lineTo(x(b.topHi), y(b.dbm)); lineTo(x(b.hi), y(Spectrum.FLOOR)); close()
                }
                drawPath(path, c.copy(alpha = if (strong) 0.30f else if (faint) 0.25f else 0.16f))
                drawPath(path, if (faint) c.copy(alpha = 0.8f) else c, style = Stroke((if (strong) 3.dp else 1.5.dp).toPx()))
            }
        }
    }
}

@Composable private fun Dot(color: Color) = Box(Modifier.size(10.dp).clip(CircleShape).background(color))

/** Four little bars, the lit ones in the accent. */
@Composable fun Bars(lit: Int, modifier: Modifier = Modifier) {
    val on = RedesColors.AccentText; val off = RedesColors.Chip
    Canvas(modifier.size(22.dp, 16.dp)) {
        val w = size.width / 4
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4
            drawRoundRect(if (i < lit.coerceAtLeast(1)) on else off, Offset(i * w, size.height - h),
                androidx.compose.ui.geometry.Size(w * 0.7f, h), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
        }
    }
}
