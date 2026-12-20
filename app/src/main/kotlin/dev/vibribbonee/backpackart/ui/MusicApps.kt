package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.NowPlayingListener
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore

/** Asks about an app the first time it plays something. */
@Composable
internal fun NewApp(app: String, store: SettingsStore) {
    val context = LocalContext.current
    val label = remember(app) { NowPlayingListener.label(context, app) } ?: return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(R.string.show_covers_from, label), style = MaterialTheme.typography.titleMedium)
            Text(tr(R.string.it_is_playing_now_you_can_change_this_la))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ store.update { it.answer(app, true) } }) { Text(tr(R.string.show)) }
                OutlinedButton({ store.update { it.answer(app, false) } }) { Text(tr(R.string.dont_show)) }
            }
        }
    }
}

/** Which apps count. Lists only those that have played something, not everything installed. */
@Composable
internal fun MusicApps(s: Settings, store: SettingsStore) {
    val context = LocalContext.current
    val apps = remember(s.seenApps) {
        s.seenApps.mapNotNull { id -> NowPlayingListener.label(context, id)?.let { id to it } }.sortedBy { it.second.lowercase() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading(tr(R.string.music_apps))
        Hint(tr(R.string.only_apps_that_are_on_reach_your_backpac))
        Toggle(tr(R.string.turn_on_new_apps_automatically), if (s.newAppsOn) tr(R.string.turn_off_the_ones_you_do_not_want) else tr(R.string.off_you_are_asked_the_first_time_an_app), s.newAppsOn) { on ->
            store.update { it.copy(newAppsOn = on) }
        }
        if (!s.newAppsOn) Toggle(tr(R.string.also_ask_in_the_notification), tr(R.string.otherwise_only_here_in_the_app), s.askInNotification) { on ->
            store.update { it.copy(askInNotification = on) }
        }
        if (apps.isNotEmpty()) HorizontalDivider()
        for ((id, label) in apps) key(id) { Toggle(label, null, s.follows(id)) { on -> store.update { it.answer(id, on) } } }

        Spacer(Modifier.height(8.dp))
        Heading(tr(R.string.around_you))
        Hint(tr(R.string.used_while_your_own_music_is_quiet))
        Toggle(tr(R.string.songs_playing_nearby), tr(R.string.for_pixel_phones_with_now_playing_reads), s.nearby) { on -> store.update { it.copy(nearby = on) } }
        NearbyHidden(s)
        Toggle(tr(R.string.casting_on_your_wi_fi), tr(R.string.shows_what_google_cast_speakers_and_tvs), s.cast) { on -> store.update { it.copy(cast = on) } }

    }
}

/** Apps whose notifications flash their icon on the backpack. */
@Composable
internal fun FlashApps(s: Settings, store: SettingsStore) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val allowed by NowPlayingListener.connected.collectAsState()
        if (!allowed) OutlinedButton({ openMusicAccess(context) }, Modifier.fillMaxWidth()) { Text(tr(R.string.flash_needs_access)) }
        Hint(tr(R.string.flash_hint))
        val chosen = remember(s.flashApps) { s.flashApps.mapNotNull { id -> NowPlayingListener.label(context, id)?.let { id to it } }.sortedBy { it.second.lowercase() } }
        for ((id, label) in chosen) key(id) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                TextButton({ store.update { it.copy(flashApps = it.flashApps - id) } }) { Text(tr(R.string.remove)) }
            }
        }
        var picking by remember { mutableStateOf(false) }
        OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) { Text(tr(R.string.flash_add)) }
        if (picking) {
            val all = remember {
                val pm = context.packageManager
                pm.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0)
                    .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }
                    .filter { it.first != context.packageName }.sortedBy { it.second.lowercase() }
            }
            androidx.compose.material3.AlertDialog({ picking = false }, confirmButton = { TextButton({ picking = false }) { Text(tr(R.string.done)) } },
                title = { Text(tr(R.string.flash_add)) },
                text = {
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(all.size) { i ->
                            val (id, label) = all[i]
                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(id in s.flashApps, { on -> store.update { it.copy(flashApps = if (on) it.flashApps + id else it.flashApps - id) } })
                                Text(label)
                            }
                        }
                    }
                })
        }
    }
}
