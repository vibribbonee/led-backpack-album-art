package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.vibribbonee.backpackart.loy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.tr

/**
 * Everything that goes online, in one place, each off until turned on: covers for songs, picture search, LOY (with all that uses it) and
 * the keys of the user's own. Turning on can also happen where it is needed; turning off and forgetting happen here.
 */
@Composable
internal fun OnlinePage(s: Settings, status: Status, store: SettingsStore) {
    Hint(tr(R.string.online_all_off))
    Heading(tr(R.string.page_online_covers))
    OnlineCovers(s, status, store)
    HorizontalDivider()
    Toggle(tr(R.string.search_title), tr(R.string.search_explained), s.pictureSearch) { on -> store.update { it.copy(pictureSearch = on) } }
    Heading(tr(R.string.source_loy))
    if (s.loyGuest.isEmpty()) LoyConsent(store)
    else {
        Text(tr(R.string.loy_on))
        Hint(tr(R.string.loy_used_for))
        LoyAccount(s, store)
        Toggle(tr(R.string.loy_keep_pictures), tr(R.string.loy_keep_pictures_hint), s.loyKeepsPictures) { on -> store.update { it.copy(loyKeepsPictures = on) } }
        OutlinedButton({ store.update { it.copy(loyGuest = "", loyPass = "") }; Searched.reset(); Searched.loy = null }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_loy_stop)) }
    }
    if (s.klipyKey.isNotBlank() || s.giphyKey.isNotBlank()) {
        Heading(tr(R.string.online_keys))
        if (s.klipyKey.isNotBlank()) KeyRow(tr(R.string.source_klipy)) { store.update { it.copy(klipyKey = "") }; Searched.reset() }
        if (s.giphyKey.isNotBlank()) KeyRow(tr(R.string.source_giphy)) { store.update { it.copy(giphyKey = "") }; Searched.reset() }
    }
}

@Composable
private fun KeyRow(name: String, forget: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f))
    TextButton(forget) { Text(tr(R.string.giphy_forget_key)) }
}

/** The settings hub's line for [OnlinePage]: what is on. */
internal fun Settings.onlineSummary(): String = listOfNotNull(
    tr(R.string.page_online_covers).takeIf { findMissing || findAnimated },
    tr(R.string.search_title).takeIf { pictureSearch },
    tr(R.string.source_loy).takeIf { loyGuest.isNotEmpty() },
).joinToString(tr(R.string.list_and)).ifEmpty { tr(R.string.off) }

/** The chosen backpack's own settings: its screen, how it starts, hiding, and its password. */
@Composable
internal fun BackpackPage(s: Settings, status: Status, store: SettingsStore) {
    if (status.link !is dev.vibribbonee.backpackart.ble.LinkState.Ready && status.link != dev.vibribbonee.backpackart.ble.LinkState.PasswordNeeded && status.link != dev.vibribbonee.backpackart.ble.LinkState.PasswordWrong) Hint(tr(R.string.backpack_page_offline))
    Panel(status)
    Toggle(tr(R.string.safety_net), tr(R.string.safety_net_hint), s.safetyNet) { on -> store.update { it.copy(safetyNet = on) } }
    Password(s, status, store)
    HorizontalDivider()
    Heading(tr(R.string.saving_pictures))
    SavingSettings(s)
}

/**
 * The user's own LOY PLAY account, in place of the made-up guest: its uploads and favourites show in picture search,
 * and what is kept with LOY is kept under it. Email or phone accounts only (WeChat, QQ, Apple and Google go through
 * LOY's own app). Only the password's MD5 is kept, as LOY PLAY keeps it.
 */
@Composable
private fun LoyAccount(s: Settings, store: SettingsStore) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    if (s.loyPass.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.loy_signed_in, s.loyGuest), Modifier.weight(1f), maxLines = 1)
            TextButton({
                store.update { it.copy(loyGuest = "bpa" + List(16) { "0123456789abcdef".random() }.joinToString(""), loyPass = "") }
                Searched.reset(); Searched.loy = null
            }) { Text(tr(R.string.loy_sign_out)) }
        }
        return
    }
    TextButton({ open = true }) { Text(tr(R.string.loy_sign_in)) }
    if (!open) return
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) open = false },
        title = { Text(tr(R.string.loy_sign_in)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(user, { user = it.trim().take(60) }, singleLine = true, label = { Text(tr(R.string.loy_account_user)) })
                OutlinedTextField(password, { password = it.take(64) }, singleLine = true, label = { Text(tr(R.string.loy_account_password)) },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password))
                Hint(tr(R.string.loy_account_hint))
                note?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = user.isNotBlank() && password.isNotEmpty() && !busy, onClick = {
                busy = true; note = null
                val hash = dev.vibribbonee.backpackart.art.LoyLibrary.md5(password)
                scope.launch {
                    val ok = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.vibribbonee.backpackart.art.LoyLibrary(user, hash).signsIn() } }
                    busy = false
                    ok.onSuccess { yes ->
                        if (yes) { store.update { it.copy(loyGuest = user, loyPass = hash) }; Searched.reset(); Searched.loy = null; open = false; password = "" }
                        else note = tr(R.string.loy_account_wrong)
                    }.onFailure { note = tr(R.string.search_unreachable) }
                }
            }) { Text(if (busy) tr(R.string.password_recover_busy) else tr(R.string.loy_sign_in_go)) }
        },
        dismissButton = { TextButton({ if (!busy) open = false }) { Text(tr(R.string.cancel)) } },
    )
}
