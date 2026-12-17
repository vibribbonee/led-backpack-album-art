package dev.vibribbonee.backpackart.ui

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
        Text("Brightness")
        if (s.dayOn) {
            val until = status.handUntil
            if (until == null) Hint(if (s.day.levelAt(nowMinute()) == 0) "Dark at this time of day. Move the slider to light it up." else "Follows the time of day.")
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Hint("Set by you until ${timeText(java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault()).let { it.hour * 60 + it.minute })}.") }
                TextButton({ BackpackService.perform(Action.DayBrightness) }) { Text("Follow the day") }
            }
        }
        Slider(level, { level = it }, valueRange = 0f..15f, steps = 14, onValueChangeFinished = {
            val to = level.roundToInt()
            if (to == 0) BackpackService.perform(Action.Power(false))
            else { if (!ready.on) BackpackService.perform(Action.Power(true)); BackpackService.perform(Action.Brightness(to)) }
        })
        if (now == 0) Hint("The screen is off.")
    }
}

/** What the backpack does with everything it shows, whichever app sent it. */
@Composable
internal fun Panel(status: Status) {
    val ready = status.link as? LinkState.Ready ?: return
    Toggle("Screen", "Off turns the LEDs off. The backpack stays connected", ready.on) { BackpackService.perform(Action.Power(it)) }
    ready.rotation?.let { now ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Rotation")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                for (i in 0..3) SegmentedButton(now == i, { BackpackService.perform(Action.Rotate(i)) }, SegmentedButtonDefaults.itemShape(i, 4)) { Text("${i * 90}°") }
            }
        }
    }
}

@Composable
internal fun Password(s: Settings, status: Status, store: SettingsStore) {
    val ready = status.link as? LinkState.Ready
    val locked = status.link == LinkState.PasswordNeeded || status.link == LinkState.PasswordWrong
    if (!locked && ready?.canHavePassword != true) return
    var typed by remember(locked) { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Password")
        if (!locked) Text(if (s.password.isEmpty()) "Stops other people from changing your backpack. LOY SPACE will ask for it too." else "Your backpack asks every app for a password.")
        if (locked || s.password.isEmpty()) {
            OutlinedTextField(typed, { v -> typed = v.filter { it in '0'..'9' }.take(6) }, label = { Text("6 digits") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton({ visible = !visible }) { Text(if (visible) "Hide" else "Show") } })
            Button({ if (locked) store.update { it.copy(password = typed) } else confirm = true }, enabled = typed.length == 6) {
                Text(if (locked) "Unlock" else "Set password")
            }
        } else {
            if (visible) Text(s.password, style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ BackpackService.perform(Action.RemovePassword) }) { Text("Remove password") }
                TextButton({ visible = !visible }) { Text(if (visible) "Hide password" else "Show password") }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Set password $typed?") },
        text = { Text("Write it down. There is no known way to reset a forgotten password from this app.") },
        confirmButton = { TextButton({ confirm = false; BackpackService.perform(Action.SetPassword(typed)); typed = "" }) { Text("Set password") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

@Composable
internal fun Picker(display: String, names: List<String>, hint: String, close: () -> Unit, pick: (String, String) -> Unit) {
    val context = LocalContext.current
    val found by remember { scanForDisplays(context, names) }.collectAsState(emptyList())
    val off = remember(found) { context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled != true }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Choose your $display") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (found.isEmpty()) {
                    if (!off) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (off) "Bluetooth is off. Turn it on, then choose your $display again." else hint, Modifier.padding(top = 12.dp))
                }
                found.forEach { b ->
                    Text(b.name, Modifier.fillMaxWidth().clickable { pick(b.name, b.address) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Cancel") } },
    )
}
