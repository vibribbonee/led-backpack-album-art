package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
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
    Toggle(tr(R.string.backpack), tr(R.string.off_disconnects_it_and_hides_its_options), s.backpacks) { on -> change { it.copy(backpacks = on) } }
    if (s.backpacks) {
        if (s.address == null) Button({ choose(false) }) { Text(tr(R.string.choose_backpack)) }
        else {
            s.name?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            ConnectionStatus(s, backpack, track)
            Panel(backpack)
            Password(s, backpack, store)
            Paired(tr(R.string.word_backpack), if (s.password.isEmpty()) null else tr(R.string.this_also_forgets_its_password_make_sure), { choose(false) }) { change { it.copy(address = null, name = null, password = "") } }
        }
    }
    HorizontalDivider()
    Toggle(tr(R.string.led_panel), tr(R.string.shows_the_same_next_to_the_backpack_or_i), s.panels) { on -> change { it.copy(panels = on) } }
    if (s.panels) {
        if (s.matrix == null) { SupportedPanels(); Button({ choose(true) }) { Text(tr(R.string.choose_led_panel)) } }
        else {
            MatrixConnection(s, panel, track)
            PanelPreview(remember(panel.picture, s.gamma) { panel.picture?.asSeen(s.gamma) }, panel.progress, 160.dp)
            MatrixBrightness(s, store)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(R.string.rotation))
                Choice(List(4) { "${it * 90}°" }, s.matrixTurns) { i -> store.update { it.copy(matrixTurns = i) } }
            }
            Hint(tr(R.string.moving_covers_replace_the_picture_stored))
            Paired(tr(R.string.led_panel), null, { choose(true) }) { change { it.copy(matrix = null) } }
        }
    }
}

@Composable
private fun Paired(what: String, warning: String?, other: () -> Unit, forget: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(other) { Text(tr(R.string.use_a_different_one)) }
        TextButton({ confirm = true }) { Text(tr(R.string.forget)) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.forget_this, what)) },
        text = { Text(warning ?: tr(R.string.you_can_choose_it_again_at_any_time)) },
        confirmButton = { TextButton({ confirm = false; forget() }) { Text(tr(R.string.forget)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
internal fun SupportedPanels() = Hint(tr(R.string.for_panels_that_normally_use, PanelKind.entries.joinToString(tr(R.string.list_or)) { it.app }))

@Composable
internal fun Choice(names: List<String>, now: Int, modifier: Modifier = Modifier.fillMaxWidth(), choose: (Int) -> Unit) = SingleChoiceSegmentedButtonRow(modifier) {
    names.forEachIndexed { i, name -> SegmentedButton(now == i, { choose(i) }, SegmentedButtonDefaults.itemShape(i, names.size), icon = {}) { Text(name, maxLines = 1) } }
}

@Composable
internal fun MatrixBrightness(s: Settings, store: SettingsStore) {
    var level by remember(s.matrixBrightness) { mutableFloatStateOf(s.matrixBrightness.toFloat()) }
    Column {
        Text(tr(R.string.led_panel_brightness))
        if (s.dayOn) Hint(tr(R.string.the_most_it_gets_brightness_through_the))
        Slider(level, { level = it }, valueRange = 1f..100f, onValueChangeFinished = { store.update { it.copy(matrixBrightness = level.roundToInt()) } })
    }
}

@Composable
internal fun MatrixConnection(s: Settings, status: Status, track: Track?) = when (status.link) {
    is LinkState.Ready -> Connection(Light.GOOD, tr(R.string.led_panel_connected), status.message ?: if (status.progress != null) tr(R.string.sending) else status.showing.text(track, tr(R.string.off)))
    LinkState.BluetoothOff -> Connection(Light.BAD, tr(R.string.bluetooth_is_off), tr(R.string.turn_it_on_to_reach_your_led_panel))
    is LinkState.Unknown -> Connection(Light.BAD, tr(R.string.led_panel_not_supported_yet), tr(R.string.it_says_it_is_type_report_that_on_this_a, status.link.type))
    LinkState.Off -> Connection(Light.OFF, tr(R.string.led_panel_not_connected), tr(R.string.turn_on_show_album_art_to_use_it))
    else -> Connection(Light.WAITING, tr(R.string.looking_for_the_led_panel), tr(R.string.turn_it_on_and_disconnect_it_everywhere))
}

internal fun Showing.text(track: Track?, blank: String) = when (this) {
    Showing.COVER -> track?.label?.ifBlank { null } ?: tr(R.string.showing_the_current_cover)
    Showing.PICTURE -> tr(R.string.showing_what_you_chose)
    Showing.NORMAL -> tr(R.string.showing_its_normal_picture)
    Showing.BLANK -> blank
    Showing.CLOCK -> tr(R.string.showing_the_time)
    Showing.NOTHING -> tr(R.string.nothing_sent_yet)
}
