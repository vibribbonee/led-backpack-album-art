package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.ble.scanForDisplays
import kotlin.math.roundToInt

@Composable
internal fun Brightness(ready: LinkState.Ready, s: Settings, status: Status) {
    // Its least is 1, so 0 turns the screen off.
    val now = if (ready.on) ready.brightness else 0
    var level by remember(now) { mutableFloatStateOf(now.toFloat()) }
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(tr(R.string.brightness), Modifier.weight(1f))
            Text(if (level.roundToInt() == 0) tr(R.string.brightness_off) else "${level.roundToInt() * 100 / 15}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (s.dayOn) {
            val until = status.handUntil
            if (until == null) Hint(if (s.dayToday().levelAt(nowMinute()) == 0) tr(R.string.dark_at_this_time_of_day_move_the_slider) else tr(R.string.follows_the_time_of_day))
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Hint(tr(R.string.set_by_you_until, timeText(java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute }))) }
                TextButton({ BackpackService.perform(Action.DayBrightness) }) { Text(tr(R.string.follow_the_day)) }
            }
        }
        Slider(level, { level = it }, valueRange = 0f..15f, steps = 14, onValueChangeFinished = {
            val to = level.roundToInt()
            if (to == 0) BackpackService.perform(Action.Power(false))
            else { if (!ready.on) BackpackService.perform(Action.Power(true)); BackpackService.perform(Action.Brightness(to)) }
        })
        if (now == 0) Hint(tr(R.string.the_screen_is_off))
    }
}

/** What the backpack does with everything it shows, whichever app sent it. */
@Composable
internal fun Panel(status: Status) {
    val ready = status.link as? LinkState.Ready ?: return
    Toggle(tr(R.string.screen), tr(R.string.off_turns_the_leds_off_the_backpack_stay), ready.on) { BackpackService.perform(Action.Power(it)) }
    ready.rotation?.let { now ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr(R.string.rotation))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                for (i in 0..3) SegmentedButton(now == i, { BackpackService.perform(Action.Rotate(i)) }, SegmentedButtonDefaults.itemShape(i, 4)) { Text("${i * 90}°") }
            }
        }
    }
    ready.powerOn?.let { (now, _) ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr(R.string.power_on_state))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(R.string.off, R.string.on, R.string.power_on_last).forEachIndexed { i, r -> SegmentedButton(now == i, { BackpackService.perform(Action.PowerOn(i)) }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(tr(r)) } }
            }
        }
    }
    // Version and options as the backpack reports them; LOY shows remote keys, car signals, clock and voice pages by these.
    if (ready.about.isNotEmpty()) Hint(tr(R.string.backpack_about, ready.about.joinToString(" · ")))
}

/** The six digits in a saved password file, or null. */
internal fun passwordIn(text: String): String? = Regex("(?<![0-9])[0-9]{6}(?![0-9])").find(text)?.value

@Composable
internal fun Password(s: Settings, status: Status, store: SettingsStore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // A copy of the password where the user wants it: a file they pick, kept out of this app.
    val saveFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write("Backpack password: ${s.password}\n".toByteArray()) } }
    }
    val ready = status.link as? LinkState.Ready
    val locked = status.link == LinkState.PasswordNeeded || status.link == LinkState.PasswordWrong
    if (!locked && ready?.canHavePassword != true) return
    var typed by remember(locked) { mutableStateOf("") }
    val openFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)?.use { String(it.readBytes().take(4096).toByteArray()) } }.getOrNull()?.let(::passwordIn)?.let { typed = it }
    }
    var confirm by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(tr(R.string.password))
        if (!locked) Text(if (s.password.isEmpty()) tr(R.string.stops_other_people_from_changing_your_ba) else tr(R.string.your_backpack_asks_every_app_for_a_passw))
        if (locked || s.password.isEmpty() || changing) {
            OutlinedTextField(typed, { v -> typed = v.filter { it in '0'..'9' }.take(6) }, label = { Text(tr(R.string.n_6_digits)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton({ visible = !visible }) { Text(if (visible) tr(R.string.hide) else tr(R.string.show)) } })
            Button({ if (locked) store.update { it.copy(password = typed) } else confirm = true }, enabled = typed.length == 6) {
                Text(if (locked) tr(R.string.unlock) else if (changing) tr(R.string.change_password) else tr(R.string.set_password))
            }
            if (changing) TextButton({ changing = false; typed = "" }) { Text(tr(R.string.cancel)) }
            if (locked) TextButton({ openFile.launch(arrayOf("text/plain", "*/*")) }) { Text(tr(R.string.password_from_file)) }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (visible) s.password else "••••••", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
                TextButton({ visible = !visible }) { Text(if (visible) tr(R.string.hide_password) else tr(R.string.show_password), maxLines = 1) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ changing = true }, Modifier.weight(1f)) { Text(tr(R.string.password_change), maxLines = 1) }
                OutlinedButton({ BackpackService.perform(Action.RemovePassword) }, Modifier.weight(1f)) { Text(tr(R.string.password_remove), maxLines = 1) }
            }
            TextButton({ saveFile.launch("backpack-password.txt") }) { Text(tr(R.string.password_to_file)) }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.set_password_2, typed)) },
        text = { Text(tr(R.string.write_it_down_there_is_no_known_way_to_r)) },
        confirmButton = { TextButton({ confirm = false; BackpackService.perform(Action.SetPassword(typed)); typed = ""; changing = false }) { Text(tr(R.string.set_password)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
internal fun Picker(display: String, names: List<String>, hint: String, close: () -> Unit, pick: (String, String) -> Unit) {
    val context = LocalContext.current
    val found by remember { scanForDisplays(context, names) }.collectAsState(emptyList())
    val off = remember(found) { context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled != true }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr(R.string.choose_your, display)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (found.isEmpty()) {
                    if (!off) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (off) tr(R.string.bluetooth_is_off_turn_it_on_then_choose, display) else hint, Modifier.padding(top = 12.dp))
                }
                found.forEach { b ->
                    Text(b.name, Modifier.fillMaxWidth().clickable { pick(b.name, b.address) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { TextButton(close) { Text(tr(R.string.cancel)) } },
    )
}
