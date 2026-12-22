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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
            Choice((0..3).map { "${it * 90}°" }, now) { BackpackService.perform(Action.Rotate(it)) }
        }
    }
    ready.powerOn?.let { (now, _) ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr(R.string.power_on_state))
            Choice(listOf(tr(R.string.off), tr(R.string.on), tr(R.string.power_on_last)), now) { BackpackService.perform(Action.PowerOn(it)) }
        }
    }
    // Kept on the backpack itself, so it works with the phone away; read back from it on connecting.
    if (ready.powerOn != null) {
        val times = ready.screenTimes
        Toggle(tr(R.string.screen_times), null, times != null) { on -> BackpackService.perform(Action.ScreenTimes(if (on) DEFAULT_ON to DEFAULT_OFF else null)) }
        if (times != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val context = androidx.compose.ui.platform.LocalContext.current
            fun pick(at: Int, set: (Int) -> Unit) = android.app.TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, at / 60, at % 60, android.text.format.DateFormat.is24HourFormat(context)).show()
            OutlinedButton({ pick(times.first) { BackpackService.perform(Action.ScreenTimes(it to times.second)) } }, Modifier.weight(1f)) { Text(tr(R.string.screen_on_at, clock(times.first))) }
            OutlinedButton({ pick(times.second) { BackpackService.perform(Action.ScreenTimes(times.first to it)) } }, Modifier.weight(1f)) { Text(tr(R.string.screen_off_at, clock(times.second))) }
        }
    }
    // Others' phones stop seeing it; a phone already connected stays connected.
    ready.hideAfter?.let { now ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr(R.string.hide_from_scans))
            val choices = (HIDE_MINUTES + now).distinct().sorted()
            Choice(choices.map { if (it == 0) tr(R.string.never) else tr(R.string.after_minutes, it) }, choices.indexOf(now)) { BackpackService.perform(Action.HideAfter(choices[it])) }
            if (now > 0) Hint(tr(R.string.hide_from_scans_hint))
        }
    }
    // Version and options as the backpack reports them; LOY shows remote keys, car signals, clock and voice pages by these.
    if (ready.about.isNotEmpty()) Hint(tr(R.string.backpack_about, ready.about.joinToString(" · ")))
}

/** Minutes after switching on before the backpack hides from scans; 0 never. */
private val HIDE_MINUTES = listOf(0, 5, 15, 30)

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
            if (locked && s.name != null) LoyRecover(s, store) { typed = it }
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
    var contact by remember { mutableStateOf("") }
    var withLoy by remember { mutableStateOf(false) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.set_password_2, typed)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr(if (s.loyGuest.isNotEmpty() && contact.isNotBlank()) R.string.password_loy_back else R.string.write_it_down_there_is_no_known_way_to_r))
                // Kept with LOY, as LOY SPACE does, it can be got back with the same phone or email.
                if (s.loyGuest.isNotEmpty() && s.name != null) {
                    if (rememberLoyKey(s) == null) LoyKeyNeeded(store)
                    else {
                        OutlinedTextField(contact, { contact = it.trim().take(60) }, singleLine = true, label = { Text(tr(R.string.password_loy_contact)) })
                        Hint(tr(R.string.password_loy_open))
                    }
                } else if (s.name != null) {
                    if (!withLoy) TextButton({ withLoy = true }) { Text(tr(R.string.password_loy_keep)) } else LoyConsent(store)
                }
            }
        },
        confirmButton = { TextButton({ confirm = false; BackpackService.perform(Action.SetPassword(typed, contact.takeIf { s.loyGuest.isNotEmpty() && it.isNotBlank() })); typed = ""; changing = false }) { Text(tr(R.string.set_password)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr(R.string.cancel)) } },
    )
}

/**
 * "Forgot it?": if the password was set through LOY SPACE with a phone or email, LOY's server can hand it back to
 * whoever gives that same contact. Behind the LOY consent, since it reaches LOY's server. On success it fills the box.
 */
@Composable
private fun LoyRecover(s: Settings, store: SettingsStore, found: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var contact by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    if (!asking) { TextButton({ asking = true }) { Text(tr(R.string.password_recover_loy)) }; return }
    if (s.loyGuest.isEmpty()) { LoyConsent(store); return }
    val key = rememberLoyKey(s)
    AlertDialog(
        onDismissRequest = { if (!busy) asking = false },
        title = { Text(tr(R.string.password_recover_loy)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (key == null) LoyKeyNeeded(store)
                else {
                    Text(tr(R.string.password_recover_hint))
                    OutlinedTextField(contact, { contact = it.trim().take(60) }, singleLine = true, label = { Text(tr(R.string.password_recover_contact)) })
                }
                note?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = key != null && contact.isNotBlank() && !busy, onClick = {
                busy = true; note = null
                scope.launch {
                    val pwd = withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { dev.vibribbonee.backpackart.art.LoyLibrary.recoverPassword(s.name!!, contact, key!!) }.getOrNull()
                    }
                    busy = false
                    if (pwd != null) { found(pwd); asking = false } else note = tr(R.string.password_recover_none)
                }
            }) { Text(if (busy) tr(R.string.password_recover_busy) else tr(R.string.password_recover_get)) }
        },
        dismissButton = { TextButton({ if (!busy) asking = false }) { Text(tr(R.string.cancel)) } },
    )
}

/** LOY's key, read from LOY's app on this phone the first time; null when there is none. Updates when one is picked. */
@Composable
private fun rememberLoyKey(s: Settings): String? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return produceState<String?>(null, s.loyKey) {
        value = withContext(kotlinx.coroutines.Dispatchers.IO) { dev.vibribbonee.backpackart.art.LoyKey.known(context) }
    }.value
}

/** Without LOY's app here: what is missing, and a way to pick LOY's install file instead. */
@Composable
private fun LoyKeyNeeded(store: SettingsStore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var wrong by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val k = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use(dev.vibribbonee.backpackart.art.LoyKey::fromApk) }.getOrNull() }
            if (k != null) store.update { it.copy(loyKey = k) } else wrong = true
        }
    }
    Text(tr(R.string.loy_key_needed))
    if (wrong) Text(tr(R.string.loy_key_wrong_file), color = MaterialTheme.colorScheme.error)
    TextButton({ pick.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")) }) { Text(tr(R.string.loy_key_pick)) }
}

@Composable
internal fun Picker(display: String, names: List<String>, hint: String, close: () -> Unit, service: java.util.UUID? = null, pick: (String, String) -> Unit) {
    val context = LocalContext.current
    val found by remember { scanForDisplays(context, names, service, display) }.collectAsState(emptyList())
    // Checked every second, so turning Bluetooth on while this is open just works.
    val off by produceState(false) { while (true) { value = context.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.isEnabled != true; kotlinx.coroutines.delay(1000) } }
    val slow by produceState(false) { kotlinx.coroutines.delay(NOTHING_YET_MS); value = true }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr(R.string.choose_your, display)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (found.isEmpty()) {
                    if (!off) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (off) tr(R.string.bluetooth_is_off_turn_it_on_then_choose, display) else hint, Modifier.padding(top = 12.dp))
                    if (!off && slow) Text(tr(R.string.nothing_found_yet), Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                found.forEach { b ->
                    Text(b.name, Modifier.fillMaxWidth().clickable { pick(b.name, b.address) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { TextButton(close) { Text(tr(R.string.cancel)) } },
    )
}

private const val NOTHING_YET_MS = 15_000L
private const val DEFAULT_ON = 7 * 60
private const val DEFAULT_OFF = 23 * 60
private fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)
