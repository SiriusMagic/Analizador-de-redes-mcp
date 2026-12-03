package com.zirakusa.redes.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zirakusa.redes.R
import com.zirakusa.redes.data.AccessPoint
import com.zirakusa.redes.data.ApNames
import com.zirakusa.redes.data.Distance
import com.zirakusa.redes.data.PhyRate
import com.zirakusa.redes.data.SignalLevel
import com.zirakusa.redes.data.Spectrum
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors

/**
 * An access point's page (from «Escanear»): its signal, channel and security, the spectrum with it highlighted, and
 * everything its beacon says (generation and MIMO, top PHY speed, power, channel use, clients) with a rough distance.
 * «Editar» gives it a name of your own, kept on the phone.
 */
@Composable fun AccessPointScreen(state: RedesState) {
    val ap = state.apSeen
    if (ap == null) { LaunchedEffect(Unit) { state.page = Page.MAIN }; return }
    var editing by rememberSaveable { mutableStateOf(false) }
    BackHandler { state.page = Page.MAIN }
    val own = state.status.wifi?.bssid
    val yours = ap.bssid.equals(own, true)
    Column(Modifier.fillMaxSize().background(RedesColors.Background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ state.page = Page.MAIN }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), tint = RedesColors.Text) }
            Text(state.apName(ap).ifEmpty { stringResource(R.string.hidden_network) }, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, color = RedesColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton({ editing = true }) { Text(stringResource(R.string.edit), color = Look.Blue, style = MaterialTheme.typography.titleMedium) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card { Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (yours) Badge(stringResource(R.string.connected_badge), Look.Good)
                Text("${ap.dbm} dBm", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = levelTone(SignalLevel.of(ap.dbm)))
                Text(stringResource(levelName(SignalLevel.of(ap.dbm))), color = RedesColors.Muted)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Tile(stringResource(R.string.channel_title), "${Spectrum.channels(ap)} · ${ap.band?.label.orEmpty()}", Modifier.weight(1f))
                    Tile(stringResource(R.string.security), ap.security.label, Modifier.weight(1f))
                }
            } }
            ap.band?.let { band ->
                Card { Column(Modifier.padding(start = 8.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)) {
                    Text(stringResource(R.string.spectrum), Modifier.padding(start = 12.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, color = RedesColors.Text)
                    SpectrumChart(state.nearby.filter { it.band == band }.ifEmpty { listOf(ap) }, band, own, ap.bssid)
                } }
            }
            SectionTitle(stringResource(R.string.ap_details))
            Card { Column(Modifier.padding(vertical = 4.dp)) { rows(ap).forEachIndexed { i, (k, v) -> if (i > 0) Divider(); Line(k, v) } } }
            Text(stringResource(R.string.ap_note), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
        }
    }
    if (editing) {
        var name by rememberSaveable { mutableStateOf(state.apName(ap)) }
        AlertDialog({ editing = false }, title = { Text(stringResource(R.string.ap_rename)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ap_rename_text), color = RedesColors.Muted)
                OutlinedTextField(name, { name = it.take(ApNames.NAME_MAX) }, singleLine = true, placeholder = { Text(ap.ssid) })
            } },
            confirmButton = { TextButton({ state.renameAp(ap.bssid, if (name.trim() == ap.ssid) "" else name); editing = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ editing = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** The table: label to value, «No lo anuncia» when the beacon does not say. */
@Composable private fun rows(ap: AccessPoint): List<Pair<String, String>> {
    val none = stringResource(R.string.not_announced)
    val i = ap.info
    return listOf(
        stringResource(R.string.ssid) to ap.ssid.ifEmpty { stringResource(R.string.hidden_network) },
        stringResource(R.string.mac) to ap.bssid.uppercase(),
        stringResource(R.string.security) to ap.security.label,
        stringResource(R.string.channel_title) to "${ap.channel} · ${ap.mhz} MHz",
        stringResource(R.string.channel_width) to "${ap.widthMhz} MHz",
        stringResource(R.string.phy_mode) to (listOfNotNull(i.generation, i.mimo).joinToString(" · ").ifEmpty { none }),
        stringResource(R.string.phy_capacity) to (PhyRate.max(i.standard, ap.widthMhz, i.streams)?.let { "$it Mbps" } ?: none),
        stringResource(R.string.tx_power) to (i.txDbm?.let { "$it dBm" } ?: none),
        stringResource(R.string.channel_use) to (i.utilization?.let { "$it %" } ?: none),
        stringResource(R.string.clients) to (i.clients?.toString() ?: none),
        stringResource(R.string.distance) to Distance.label(Distance.metres(ap.dbm, ap.mhz)),
    )
}

@Composable private fun Tile(label: String, value: String, modifier: Modifier) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = RedesColors.Muted)
    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = RedesColors.Text, textAlign = TextAlign.Center)
}

@Composable private fun Line(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = RedesColors.Muted)
    Text(value, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = RedesColors.Text,
        textAlign = TextAlign.End, fontFamily = if (value.count { it == ':' } == 5) FontFamily.Monospace else null)
}
