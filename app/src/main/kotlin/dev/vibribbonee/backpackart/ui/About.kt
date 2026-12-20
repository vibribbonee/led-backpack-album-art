package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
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
            Text(tr(R.string.version_is_available, release.version), style = MaterialTheme.typography.titleMedium)
            if (release.notes.isNotEmpty()) Hint(release.notes)
            val progress = status.progress
            if (progress != null) LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            else Button(updater::install) { Text(tr(R.string.update)) }
            Hint(tr(R.string.the_app_closes_while_android_installs_it))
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
    Text(tr(R.string.version, updater.installed), style = MaterialTheme.typography.titleMedium)
    NewVersion(updater, status)
    if (status.newer == null) {
        OutlinedButton({ updater.check() }, enabled = !status.checking) { Text(if (status.checking) tr(R.string.looking) else tr(R.string.look_for_a_new_version)) }
        status.message?.let { Text(it) }
    }
    Toggle(tr(R.string.look_for_new_versions), tr(R.string.asks_github_at_most_twice_a_day_when_you), automatic) { updater.setAutomatic(it) }
    TextButton({ links.openUri(Updater.WEBSITE) }) { Text(tr(R.string.open_the_project_on_github)) }
}
