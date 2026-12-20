package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.tr

/** Hot or cold on the phone: the picture as clear as the backpack is near, and how the signal is read. */
@Composable
internal fun HotColdPad() = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val s by store.flow.collectAsState()
    val phone by BackpackService.livePhone.collectAsState()
    val news by BackpackService.liveFeedback.collectAsState()
    val signal by BackpackService.signal.collectAsState()
    val near = news.firstOrNull()?.score ?: 0
    // A buzz each time it gets a step warmer.
    val haptic = LocalHapticFeedback.current
    var last by remember { mutableIntStateOf(0) }
    LaunchedEffect(near / 10) { if (near / 10 > last) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); last = near / 10 }
    val image = remember(phone) { phone?.let { frameImage(it.rgb, it.width, it.height) } }
    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), filterQuality = FilterQuality.None) }
    }
    Text(when { near >= 90 -> tr(R.string.hot_hot); near >= 60 -> tr(R.string.hot_warm); near >= 30 -> tr(R.string.hot_cool); else -> tr(R.string.hot_cold) },
        color = Color.White, style = MaterialTheme.typography.headlineSmall)
    LinearProgressIndicator({ near / 100f }, Modifier.fillMaxWidth())
    val white = Color.White
    Text(tr(R.string.hot_steady), color = white)
    Slider(1f - (s.hotSteady - 0.08f) / 0.52f, { v -> store.update { it.copy(hotSteady = 0.6f - v * 0.52f) } })
    Text(tr(R.string.hot_range), color = white)
    Slider(s.hotRange.toFloat(), { v -> store.update { it.copy(hotRange = v.toInt()) } }, valueRange = 15f..55f)
    OutlinedButton({ signal?.let { now -> store.update { it.copy(hotNear = now) } } }, enabled = signal != null) { Text(tr(R.string.hot_here_is_close)) }
}
