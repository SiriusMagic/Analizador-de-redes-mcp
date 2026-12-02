package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zirakusa.redes.R
import com.zirakusa.redes.mcp.McpMode
import com.zirakusa.redes.mcp.RelayLink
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
 * Pantalla inmersiva, Idioma, Modo MCP (opens Arka), Opiniones y sugerencias and Sobre Redes.
 */
@Composable fun SettingsScreen(state: RedesState, openArka: () -> Unit = {}) {
    var page by rememberSaveable { mutableStateOf<FamiliaPage?>(null) }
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
        val status = when {
            !McpMode.remote -> stringResource(R.string.mcp_status_off)
            McpMode.state == RelayLink.State.ONLINE -> stringResource(R.string.mcp_online)
            McpMode.state == RelayLink.State.CONNECTING -> stringResource(R.string.mcp_connecting)
            else -> stringResource(R.string.mcp_offline)
        }
        FamiliaSettingsRows({ page = it }, FamiliaMcp(McpMode.remote, status, openArka))
        Text("", Modifier.padding(bottom = 16.dp))
    }
}
