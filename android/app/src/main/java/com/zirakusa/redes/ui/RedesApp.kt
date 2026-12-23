package com.zirakusa.redes.ui


import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zirakusa.redes.R
import com.zirakusa.redes.ui.screens.AccessPointScreen
import com.zirakusa.redes.ui.screens.DiscoverScreen
import com.zirakusa.redes.ui.screens.HistoryScreen
import com.zirakusa.redes.ui.screens.LatencyScreen
import com.zirakusa.redes.ui.screens.Look
import com.zirakusa.redes.ui.screens.NearbyScreen
import com.zirakusa.redes.ui.screens.SettingsScreen
import com.zirakusa.redes.ui.screens.SignalScreen
import com.zirakusa.redes.ui.screens.SpeedScreen
import com.zirakusa.redes.ui.screens.SurveyScreen
import com.zirakusa.redes.ui.screens.TestSheet
import com.zirakusa.redes.ui.theme.RedesColors

/** What the screens ask of the phone (the activity gives the real ones; tests leave the defaults). */
class AppActions(
    /** Asks Android to let Redes see the Wi‑Fi's name and the networks nearby. */
    val allowWifi: () -> Unit = {},
    val scan: () -> Unit = {},
    val openArka: () -> Unit = {},
    /** Asks only for the phone permission (the SIMs), and opens the app's page in Android's settings if it was refused. */
    val allowPhone: () -> Unit = {},
    val appSettings: () -> Unit = {},
    /** «Descubrir › Bluetooth»: asks for the permission, starts and stops listening. */
    val allowBle: () -> Unit = {},
    val bleStart: () -> Unit = {},
    val bleStop: () -> Unit = {},
    /** «Descubrir › Movimiento (beta)»: starts and stops watching the Wi‑Fi signal (and the accelerometer). */
    val presenceStart: () -> Unit = {},
    val presenceStop: () -> Unit = {},
    /** «Crear nueva exploración»: the camera permission, the steps and the compass, and sharing its picture. */
    val allowCamera: () -> Unit = {},
    val startMotion: (onHeading: (Float) -> Unit, onStep: () -> Unit) -> Unit = { _, _ -> },
    val stopMotion: () -> Unit = {},
    val shareSurvey: (com.zirakusa.redes.data.Survey) -> Unit = {},
    /**
     * «Entre dispositivos»: looks for other Redes phones while that page is open (no port), and stops everything on
     * leaving it; opens the port on the phone's own address [own] only on the person's tap, and closes it.
     */
    val lanLook: (own: String) -> Unit = {},
    val lanStop: () -> Unit = {},
    val lanOpen: (own: String) -> Unit = {},
    val lanClose: () -> Unit = {},
    /** «Avisos de conexión»: turns them on (asking Android for the notifications permission) or off. */
    val notices: ((Boolean) -> Unit)? = null,
    /** «Compartir»: a result as plain text to the app the person picks. */
    val shareText: (String) -> Unit = {},
)

/** The whole app: the chosen tab over the bottom bar (Velocidad · Señal · Escanear · Descubrir), or a page over it. */
@Composable fun RedesApp(state: RedesState, actions: AppActions = AppActions()) {
    when (state.page) {
        Page.SETTINGS -> return SettingsScreen(state, actions.openArka, actions.notices ?: state::changeNotices)
        Page.DISCOVER -> return DiscoverScreen(state, actions)
        Page.HISTORY -> return HistoryScreen(state)
        Page.SURVEY -> return SurveyScreen(state, actions)
        Page.ACCESS_POINT -> return AccessPointScreen(state)
        Page.LATENCY -> return LatencyScreen(state)
        Page.DEVICE -> return com.zirakusa.redes.ui.screens.DeviceScreen(state)
        Page.LAN_SPEED -> return com.zirakusa.redes.ui.screens.LanSpeedScreen(state, actions)
        Page.AP_COMPARE -> return com.zirakusa.redes.ui.screens.CompareScreen(state)
        Page.CHANNEL -> return com.zirakusa.redes.ui.screens.ChannelScreen(state)
        Page.MAIN -> Unit
    }
    Box(Modifier.fillMaxSize()) { Column(Modifier.fillMaxSize().background(RedesColors.Background)) {
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars)) {
            when (state.tab) {
                Tab.SPEED -> SpeedScreen(state, actions)
                Tab.SIGNAL -> SignalScreen(state, actions)
                Tab.NEARBY -> NearbyScreen(state, actions)
                Tab.DISCOVER -> DiscoverScreen(state, actions, onBack = null)
            }
        }
        HorizontalDivider(color = RedesColors.Chip)
        NavigationBar(containerColor = RedesColors.Card, tonalElevation = 0.dp) {
            TabItem(state, Tab.SPEED, Icons.Outlined.Speed, R.string.tab_speed)
            TabItem(state, Tab.SIGNAL, Icons.Outlined.SignalCellularAlt, R.string.tab_signal)
            TabItem(state, Tab.NEARBY, Icons.Outlined.Radar, R.string.tab_scan)
            TabItem(state, Tab.DISCOVER, Icons.Outlined.TravelExplore, R.string.discover)
        }
    }
    // A test running (here or asked by the AI): its sheet over everything, until it ends or ✕.
    if (state.phase != null && !state.sheetClosed) TestSheet(state) }
}

@Composable private fun RowScope.TabItem(state: RedesState, tab: Tab, icon: ImageVector, label: Int) =
    NavigationBarItem(state.tab == tab, { state.tab = tab }, { Icon(icon, null) },
        label = { Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = NavigationBarItemDefaults.colors(selectedIconColor = Look.Blue, selectedTextColor = Look.Blue, indicatorColor = Look.Blue.copy(alpha = 0.12f),
            unselectedIconColor = RedesColors.Muted, unselectedTextColor = RedesColors.Muted))
