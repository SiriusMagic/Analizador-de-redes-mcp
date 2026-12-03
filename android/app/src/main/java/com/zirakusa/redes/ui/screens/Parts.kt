package com.zirakusa.redes.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.redes.R
import com.zirakusa.redes.ui.theme.RedesColors

@Composable fun PageTop(title: String, onBack: () -> Unit) = Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    RoundButton(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), size = 52.dp, onClick = onBack)
    Text(title, Modifier.padding(start = 16.dp), fontSize = 22.sp)
}

@Composable fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = RedesColors.Chip)

/** A signal level's name («Excelente», «Buena»…), for Señal, Escanear, the access point and Inicio's summary. */
fun levelName(l: com.zirakusa.redes.data.SignalLevel) = when (l) {
    com.zirakusa.redes.data.SignalLevel.EXCELLENT -> R.string.sig_excellent; com.zirakusa.redes.data.SignalLevel.GOOD -> R.string.sig_good
    com.zirakusa.redes.data.SignalLevel.FAIR -> R.string.sig_fair; com.zirakusa.redes.data.SignalLevel.WEAK -> R.string.sig_weak
    com.zirakusa.redes.data.SignalLevel.POOR -> R.string.sig_poor
}
