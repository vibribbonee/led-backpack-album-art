package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.image.Scaling

/** How covers are drawn. */
@Composable
internal fun PictureLook(s: Settings, status: Status, store: SettingsStore) {
    var gamma by remember(s.gamma) { mutableFloatStateOf(s.gamma) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Changes show here as soon as the backpack has them.
        status.picture?.let { PanelPreview(it, status.progress, 200.dp) }
        Toggle("Keep showing while paused", null, s.showWhilePaused) { on -> store.update { it.copy(showWhilePaused = on) } }
        Toggle("Fill the panel", "Cuts off the edges of covers that are not square", s.crop) { on -> store.update { it.copy(crop = on) } }
        Column {
            Text("Picture style")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Scaling.entries.forEachIndexed { i, style ->
                    SegmentedButton(s.scaling == style, { store.update { it.copy(scaling = style) } }, SegmentedButtonDefaults.itemShape(i, Scaling.entries.size)) {
                        Text(when (style) { Scaling.SMOOTH -> "Smooth"; Scaling.SHARP -> "Sharp"; Scaling.PIXEL -> "Pixel" })
                    }
                }
            }
            Text(
                when (s.scaling) {
                    Scaling.SMOOTH -> "Soft and even. Good for photos."
                    Scaling.SHARP -> "Crisper edges, faces and text."
                    Scaling.PIXEL -> "Keeps hard edges. Best for pixel art."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column {
            Text("Contrast")
            Slider(gamma, { gamma = it }, valueRange = 1f..2.6f, onValueChangeFinished = { store.update { it.copy(gamma = gamma) } })
        }
    }
}

@Composable
internal fun OnlineCovers(s: Settings, status: Status, store: SettingsStore) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Hint("Covers normally come from your music app. These look further, and are off unless you turn them on.")
        Toggle("Find missing covers online", "Sends the song and artist to Deezer, TheAudioDB and MusicBrainz", s.findMissing) { on -> store.update { it.copy(findMissing = on) } }
        Toggle("Look for animated covers", "Sends every song to Last.fm. Needs an API key from a paid Last.fm Pro account", s.findAnimated) { on -> store.update { it.copy(findAnimated = on) } }
        if (s.findAnimated || s.lastFmKey.isNotEmpty()) {
            var key by remember { mutableStateOf(s.lastFmKey) }
            OutlinedTextField(key, { key = it.trim(); store.update { o -> o.copy(lastFmKey = key) } }, Modifier.fillMaxWidth(),
                label = { Text("Last.fm API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                supportingText = { Text("Create one at last.fm/api/account/create") })
            val answer = status.lastFm?.takeIf { it.key == s.lastFmKey }
            when {
                s.lastFmKey.isEmpty() -> Connection(Light.OFF, "Last.fm not connected", "Enter a key to look for animated covers.")
                answer == null -> Connection(Light.WAITING, "Last.fm not checked yet", "The key is tried with the next song.")
                answer.problem == null -> Connection(Light.GOOD, "Last.fm connected", null)
                else -> Connection(Light.BAD, "Last.fm refused the key", "Its reason: ${answer.problem}.")
            }
        }
    }
}
