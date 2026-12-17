package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.MatrixIdle
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Showing
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.Track
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.ble.PanelKind
import kotlin.math.roundToInt

/** An LED panel that shows the same as the backpack, or stands in for one. */
@Composable
internal fun MatrixPage(s: Settings, status: Status, track: Track?, store: SettingsStore, choose: () -> Unit, started: () -> Unit) {
    if (s.matrix == null) {
        Text("Show covers on an LED panel too. It works with or without a backpack.")
        SupportedPanels()
        Button(choose) { Text("Choose LED panel") }
        return
    }
    PanelPreview(remember(status.picture, s.gamma) { status.picture?.asSeen(s.gamma) }, status.progress, 200.dp)
    MatrixConnection(s, status, track)
    Toggle("Use this panel", "Off lets another app or device connect to it", s.matrixOn) { on -> store.update { it.copy(matrixOn = on) }; started() }
    MatrixBrightness(s, store)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("When nothing is playing")
        Choice(listOf("Off", "Its own picture", "Clock"), s.matrixIdle.ordinal) { i -> store.update { it.copy(matrixIdle = MatrixIdle.entries[i]) } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Rotation")
        Choice(List(4) { "${it * 90}°" }, s.matrixTurns) { i -> store.update { it.copy(matrixTurns = i) } }
    }
    Hint("Moving covers replace the picture stored on the panel.")
    OutlinedButton(choose) { Text("Use a different panel") }
}

@Composable
internal fun SupportedPanels() = Hint("For panels that normally use ${PanelKind.entries.joinToString(" or ") { it.app }}.")

@Composable
private fun Choice(names: List<String>, now: Int, choose: (Int) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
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
    LinkState.Off -> Connection(Light.OFF, "LED panel not connected", if (s.matrixOn) "Turn on Show album art to use it." else "Another app or device can connect now.")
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
