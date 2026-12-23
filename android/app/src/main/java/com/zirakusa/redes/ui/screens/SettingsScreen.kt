package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.background
import com.zirakusa.familia.hub.HubIpc
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zirakusa.redes.R
import com.zirakusa.redes.ui.Page
import com.zirakusa.redes.ui.RedesState
import com.zirakusa.redes.ui.theme.RedesColors
import androidx.compose.runtime.saveable.rememberSaveable
import com.zirakusa.familia.ui.FamiliaPage
import com.zirakusa.familia.ui.FamiliaPageScreen
import com.zirakusa.familia.ui.FamiliaSettingsRows
import com.zirakusa.familia.ui.FamiliaMcp

/**
 * «Ajustes»: the app's own options, then the family's settings from Stone (module `familia`): Temas y personalización,
 * Pantalla inmersiva, Idioma, Conexión IPC con Gateway Hub, Opiniones y sugerencias and Sobre Redes.
 */
@Composable fun SettingsScreen(state: RedesState, notices: (Boolean) -> Unit = state::changeNotices) {
    var page by rememberSaveable { mutableStateOf<FamiliaPage?>(null) }
    // Arka asked for the connection: its page, where only the person turns it on.
    LaunchedEffect(state.openHub) { if (state.openHub) { page = FamiliaPage.HUB; state.openHub = false } }
    page?.let { shown ->
        FamiliaPageScreen(shown, { page = it }) { AppLook(state.themeMode, state.accent, state::changeTheme, state::changeAccent) }
        return
    }
    Column(Modifier.fillMaxSize().background(RedesColors.Background).systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageTop(stringResource(R.string.settings)) { state.page = Page.MAIN }
        Caption(stringResource(R.string.tab_speed))
        Group {
            SwitchItem(stringResource(R.string.saver), stringResource(R.string.saver_hint), state.saver, onChange = state::changeSaver)
            Divider()
            Item(stringResource(R.string.clear_history), null, onClick = { state.clearHistory() })
        }
        Caption(stringResource(R.string.tab_signal))
        Group { SwitchItem(stringResource(R.string.notices), stringResource(R.string.notices_hint), state.notices, onChange = notices) }
        val status = stringResource(if (HubIpc.enabled) com.zirakusa.familia.R.string.familia_hub_status_on else R.string.mcp_status_off)
        FamiliaSettingsRows({ page = it }, FamiliaMcp(HubIpc.enabled, status, ipc = true) { page = FamiliaPage.HUB })
        Text("", Modifier.padding(bottom = 16.dp))
    }
}
