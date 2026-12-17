package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.UpdateStatus
import dev.vibribbonee.backpackart.Updater

/** On the home screen only while there is something to install. */
@Composable
internal fun NewVersion(updater: Updater, status: UpdateStatus) {
    val release = status.newer ?: return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Version ${release.version} is available", style = MaterialTheme.typography.titleSmall)
            if (release.notes.isNotEmpty()) Hint(release.notes)
            val progress = status.progress
            if (progress != null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            else Button(updater::install) { Text("Update") }
            Hint("The app closes while Android installs it. Album art comes back by itself.")
            status.message?.let { Text(it) }
        }
    }
}

@Composable
internal fun About() {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val updater = remember { Updater.get(context) }
    val status by updater.status.collectAsState()
    val automatic by updater.automatic.collectAsState()
    Text("Version ${updater.installed}", style = MaterialTheme.typography.titleMedium)
    NewVersion(updater, status)
    if (status.newer == null) {
        OutlinedButton({ updater.check() }, enabled = !status.checking) { Text(if (status.checking) "Looking…" else "Look for a new version") }
        status.message?.let { Text(it) }
    }
    Toggle("Look for new versions", "Asks GitHub at most twice a day, when you open the app. You choose when to install", automatic) { updater.setAutomatic(it) }
    TextButton({ links.openUri(Updater.WEBSITE) }) { Text("Open the project on GitHub") }
}
