package dev.vibribbonee.backpackart.ui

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
            Text("Show covers from $label?", style = MaterialTheme.typography.titleSmall)
            Text("It is playing now. You can change this later under Music apps.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ store.update { it.answer(app, true) } }) { Text("Show") }
                OutlinedButton({ store.update { it.answer(app, false) } }) { Text("Don't show") }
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
        Heading("Music apps")
        Hint("Only apps that are on reach your backpack. An app appears here once it plays something.")
        Toggle("Turn on new apps automatically", if (s.newAppsOn) "Turn off the ones you do not want" else "Off: you are asked the first time an app plays", s.newAppsOn) { on ->
            store.update { it.copy(newAppsOn = on) }
        }
        if (!s.newAppsOn) Toggle("Also ask in the notification", "Otherwise only here in the app", s.askInNotification) { on ->
            store.update { it.copy(askInNotification = on) }
        }
        if (apps.isNotEmpty()) HorizontalDivider()
        for ((id, label) in apps) key(id) { Toggle(label, null, s.follows(id)) { on -> store.update { it.answer(id, on) } } }

        Spacer(Modifier.height(8.dp))
        Heading("Around you")
        Hint("Used while your own music is quiet.")
        Toggle("Songs playing nearby", "For Pixel phones with Now Playing. Reads only its notification, and looks up the cover online", s.nearby) { on -> store.update { it.copy(nearby = on) } }
        NearbyHidden(s)
        Toggle("Casting on your Wi-Fi", "Shows what Google Cast speakers and TVs are playing. It cannot change what they play", s.cast) { on -> store.update { it.copy(cast = on) } }
    }
}
