package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore

/** Lets the user leave out apps. Lists only those that have played something, not everything installed. */
@Composable
internal fun MusicApps(s: Settings, store: SettingsStore) {
    val packages = LocalContext.current.packageManager
    val apps = remember(s.seenApps) {
        s.seenApps.mapNotNull { id ->
            // Fails for apps that were removed since.
            runCatching { id to packages.getApplicationLabel(packages.getApplicationInfo(id, 0)).toString() }.getOrNull()
        }.sortedBy { it.second.lowercase() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Music apps")
        Text(
            if (apps.isEmpty()) "Apps appear here once they play something. You can then turn off the ones you do not want on your backpack."
            else "Turn off the apps you do not want on your backpack. New ones appear once they play something.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for ((id, label) in apps) key(id) {
            Toggle(label, null, id !in s.ignoredApps) { on ->
                store.update { it.copy(ignoredApps = if (on) it.ignoredApps - id else it.ignoredApps + id) }
            }
        }
    }
}
