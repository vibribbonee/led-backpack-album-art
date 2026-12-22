package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
        Toggle(tr(R.string.loy_keep_pictures), tr(R.string.loy_keep_pictures_hint), s.loyKeepsPictures) { on -> store.update { it.copy(loyKeepsPictures = on) } }
        OutlinedButton({ store.update { it.copy(loyGuest = "") }; Searched.reset(); Searched.loy = null }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_loy_stop)) }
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
