package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Showing
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.Track
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.ble.PanelKind
import kotlin.math.roundToInt

/** Both kinds of display: which one to use, and what belongs to the display itself. */
@Composable
internal fun Displays(s: Settings, backpack: Status, panel: Status, track: Track?, store: SettingsStore, choose: (matrix: Boolean) -> Unit, started: () -> Unit) {
    fun change(how: (Settings) -> Settings) { store.update(how); started() }
    Toggle("Backpack", "Off disconnects it and hides its options. LOY SPACE can connect then", s.backpacks) { on -> change { it.copy(backpacks = on) } }
    if (s.backpacks) {
        if (s.address == null) Button({ choose(false) }) { Text("Choose backpack") }
        else {
            s.name?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            ConnectionStatus(s, backpack, track)
            Panel(backpack)
            Password(s, backpack, store)
            Paired("backpack", if (s.password.isEmpty()) null else "This also forgets its password. Make sure you have it written down: there is no known way to reset it.", { choose(false) }) { change { it.copy(address = null, name = null, password = "") } }
        }
    }
    HorizontalDivider()
    Toggle("LED panel", "Shows the same, next to the backpack or instead of it. Off lets another app or device connect", s.panels) { on -> change { it.copy(panels = on) } }
    if (s.panels) {
        if (s.matrix == null) { SupportedPanels(); Button({ choose(true) }) { Text("Choose LED panel") } }
        else {
            MatrixConnection(s, panel, track)
            PanelPreview(remember(panel.picture, s.gamma) { panel.picture?.asSeen(s.gamma) }, panel.progress, 160.dp)
            MatrixBrightness(s, store)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Rotation")
                Choice(List(4) { "${it * 90}°" }, s.matrixTurns) { i -> store.update { it.copy(matrixTurns = i) } }
            }
            Hint("Moving covers replace the picture stored on the panel.")
            Paired("LED panel", null, { choose(true) }) { change { it.copy(matrix = null) } }
        }
    }
}

@Composable
private fun Paired(what: String, warning: String?, other: () -> Unit, forget: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(other) { Text("Use a different one") }
        TextButton({ confirm = true }) { Text("Forget") }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Forget this $what?") },
        text = { Text(warning ?: "You can choose it again at any time.") },
        confirmButton = { TextButton({ confirm = false; forget() }) { Text("Forget") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

@Composable
internal fun SupportedPanels() = Hint("For panels that normally use ${PanelKind.entries.joinToString(" or ") { it.app }}.")

@Composable
internal fun Choice(names: List<String>, now: Int, choose: (Int) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
    names.forEachIndexed { i, name -> SegmentedButton(now == i, { choose(i) }, SegmentedButtonDefaults.itemShape(i, names.size)) { Text(name) } }
}

@Composable
internal fun MatrixBrightness(s: Settings, store: SettingsStore) {
    var level by remember(s.matrixBrightness) { mutableFloatStateOf(s.matrixBrightness.toFloat()) }
    Column {
        Text("LED panel brightness")
        if (s.dayOn) Hint("The most it gets. Brightness through the day lowers it.")
        Slider(level, { level = it }, valueRange = 1f..100f, onValueChangeFinished = { store.update { it.copy(matrixBrightness = level.roundToInt()) } })
    }
}

@Composable
internal fun MatrixConnection(s: Settings, status: Status, track: Track?) = when (status.link) {
    is LinkState.Ready -> Connection(Light.GOOD, "LED panel connected", status.message ?: if (status.progress != null) "Sending…" else status.showing.text(track, "Off"))
    LinkState.BluetoothOff -> Connection(Light.BAD, "Bluetooth is off", "Turn it on to reach your LED panel.")
    is LinkState.Unknown -> Connection(Light.BAD, "LED panel not supported yet", "It says it is type ${status.link.type}. Report that on this app's GitHub page to get it added.")
    LinkState.Off -> Connection(Light.OFF, "LED panel not connected", "Turn on Show album art to use it.")
    else -> Connection(Light.WAITING, "Looking for the LED panel", "Turn it on, and disconnect it everywhere else: only one app or device can be connected.")
}

internal fun Showing.text(track: Track?, blank: String) = when (this) {
    Showing.COVER -> track?.label?.ifBlank { null } ?: "Showing the current cover"
    Showing.PICTURE -> "Showing what you chose"
    Showing.NORMAL -> "Showing its normal picture"
    Showing.BLANK -> blank
    Showing.CLOCK -> "Showing the time"
    Showing.NOTHING -> "Nothing sent yet"
}
