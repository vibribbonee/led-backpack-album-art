package dev.vibribbonee.backpackart.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS
import android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.BatteryTracker
import dev.vibribbonee.backpackart.NowPlayingListener
import dev.vibribbonee.backpackart.OwnCover
import dev.vibribbonee.backpackart.OwnCoverStore
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.Track
import dev.vibribbonee.backpackart.Updater
import dev.vibribbonee.backpackart.ble.LinkState

internal enum class Page(val title: String) {
    SHOW("Show something now"), OWN("Your own covers"), DAY("Brightness through the day"), PROGRAMS("Saved on the backpack"), LOOK("Picture look"), APPS("Music sources"), IDLE("When nothing is playing"), ONLINE("Online covers"), BACKPACK("Displays"), MATRIX("LED panel"), ABOUT("About and updates"), BATTERY("Power bank")
}

/** What you need every day. Everything that is set once has its own page. */
@Composable
internal fun ColumnScope.Home(
    s: Settings, status: Status, matrix: Status, track: Track?, store: SettingsStore,
    nearby: Boolean, canSeeMusic: Boolean, choose: () -> Unit, open: (Page) -> Unit,
) {
    val context = LocalContext.current
    val asking by NowPlayingListener.asking.collectAsState()
    val locked = status.link == LinkState.PasswordNeeded || status.link == LinkState.PasswordWrong

    val updater = remember { Updater.get(context) }
    val update by updater.status.collectAsState()
    val main = if (s.address == null && s.hasDisplay) matrix else status
    PanelPreview(remember(main.picture, s.gamma) { main.picture?.asSeen(s.gamma) }, main.progress)
    if (s.address != null || !s.hasDisplay) ConnectionStatus(s, status, track)
    if (s.activeMatrix != null) MatrixConnection(s, matrix, track)
    if (!s.hasDisplay) {
        Button(choose, Modifier.fillMaxWidth()) { Text("Choose backpack") }
        OutlinedButton({ store.update { it.copy(panels = true) }; open(Page.MATRIX) }, Modifier.fillMaxWidth()) { Text("Use an LED panel instead") }
    }
    else Toggle("Show album art", null, s.enabled) { on ->
        store.update { it.copy(enabled = on) }
        if (on && !nearby) choose() else BackpackService.start(context)
    }
    if (locked) Password(s, status, store)
    if (!canSeeMusic) MusicAccess()
    asking?.let { NewApp(it, store) }
    if (canSeeMusic) NearbyHidden(s)
    PowerAsk()
    NewVersion(updater, update)
    (status.link as? LinkState.Ready)?.let {
        if (!it.on) Button({ BackpackService.perform(Action.Power(true)) }, Modifier.fillMaxWidth()) { Text("Turn the screen on") }
        Brightness(it, s, status)
    }
    if (matrix.link is LinkState.Ready) MatrixBrightness(s, store)

    val pinned by BackpackService.pinned.collectAsState()
    if (pinned != null) OutlinedButton({ BackpackService.pin(null) }, Modifier.fillMaxWidth()) { Text("Back to album art") }

    Card(Modifier.fillMaxWidth()) {
        PageRow(Page.SHOW.title, if (pinned != null) "On show now" else "Text, a picture, a GIF or a video") { open(Page.SHOW) }
        run {
            val own by remember { OwnCoverStore.get(context) }.flow.collectAsState()
            PageRow(Page.OWN.title, when {
                track == null || OwnCover.songKey(track) == null -> if (own.isEmpty()) "Play a song to choose one" else "${own.size} saved"
                OwnCover.find(own, track) != null -> "In use for ${track.title}"
                else -> "Choose one for ${track.title}"
            }) { open(Page.OWN) }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        PageRow(Page.DAY.title, if (s.dayOn) "On, ${s.day.points.size} time points" else "Off") { open(Page.DAY) }
        PageRow(Page.LOOK.title, s.lookSummary()) { open(Page.LOOK) }
        PageRow(Page.APPS.title, remember(s) { s.appsSummary(context) }) { open(Page.APPS) }
        PageRow(Page.IDLE.title, if (s.clockWhenIdle) "Clock" else if (s.blankWhenIdle) "Dark screen" else if (s.defaultSlot != null) "Your own picture" else "The backpack's normal picture") { open(Page.IDLE) }
        PageRow(Page.ONLINE.title, when {
            s.findMissing && s.findAnimated -> "Missing and animated covers"
            s.findMissing -> "Missing covers"
            s.findAnimated -> "Animated covers"
            else -> "Off"
        }) { open(Page.ONLINE) }
        if (s.address != null) PageRow(Page.PROGRAMS.title, status.programs?.let { "${it.size} pictures" } ?: "See, show and delete pictures") { open(Page.PROGRAMS) }
        if (s.address != null) {
            val tracker = remember { BatteryTracker.get(context) }
            val battery by tracker.battery.collectAsState()
            val watts by tracker.watts.collectAsState()
            PageRow(Page.BATTERY.title, battery.summary(watts)) { open(Page.BATTERY) }
        }
        PageRow(Page.BACKPACK.title, if (s.address == null) "No backpack chosen" else if (s.password.isEmpty()) "Backpack, no password" else "Backpack, password on") { open(Page.BACKPACK) }
        if (s.panels) PageRow(Page.MATRIX.title, if (s.matrix == null) "Not chosen yet" else if (!s.matrixOn) "Off" else if (matrix.link is LinkState.Ready) "Connected" else "Not connected") { open(Page.MATRIX) }
        PageRow(Page.ABOUT.title, update.newer?.let { "Version ${it.version} is available" } ?: "Version ${updater.installed}") { open(Page.ABOUT) }
    }
}

private fun Settings.lookSummary() = scaling.name.lowercase().replaceFirstChar { it.uppercase() } + if (crop) ", fills the panel" else ", whole cover"

private fun Settings.appsSummary(context: Context) =
    (seenApps.filter { follows(it) }.mapNotNull { NowPlayingListener.label(context, it) }.sorted() +
        listOfNotNull("nearby songs".takeIf { nearby }, "casting".takeIf { cast })).joinToString()
        .ifEmpty { if (newAppsOn) "New apps turn on automatically" else "None chosen yet" }

@Composable
private fun ConnectionStatus(s: Settings, status: Status, track: Track?) = when (status.link) {
    is LinkState.Ready -> Connection(Light.GOOD, "Backpack connected", if (!status.link.on) "Its screen is off" else if (status.progress != null) "Sending…" else status.showing.text(track, "Dark"))
    LinkState.Searching -> Connection(Light.WAITING, "Looking for the backpack", "Turn it on, and close LOY SPACE: only one app can be connected.")
    LinkState.BluetoothOff -> Connection(Light.BAD, "Bluetooth is off", "Turn it on to reach your backpack.")
    LinkState.PasswordNeeded -> Connection(Light.BAD, "Backpack locked", "Enter its password below.")
    LinkState.PasswordWrong -> Connection(Light.BAD, "Backpack locked", "That password is not right. Enter it again below.")
    is LinkState.Unknown -> Connection(Light.BAD, "Not supported", null)
    LinkState.Off -> Connection(Light.OFF, "Backpack not connected", if (s.address == null) "Choose your backpack to start." else "LOY SPACE can connect now.")
}

@Composable
private fun MusicAccess() {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Allow access to the current song", style = MaterialTheme.typography.titleSmall)
            Text("Android shares the song and its cover only with apps that have notification access. Your notifications are ignored, except Now Playing's if you turn on songs playing nearby.")
            Button({ openMusicAccess(context) }) { Text("Open settings") }
        }
    }
}

private fun openMusicAccess(context: Context) = context.startActivity(Intent(ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
    .putExtra(EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, NowPlayingListener.component(context).flattenToString()))

/** Only while songs playing nearby are on and Android keeps them from us. */
@Composable
internal fun NearbyHidden(s: Settings) {
    val context = LocalContext.current
    val hidden by NowPlayingListener.hidden.collectAsState()
    if (!s.nearby || !hidden) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Songs playing nearby cannot be seen", style = MaterialTheme.typography.titleSmall)
            Text("Android hides silent notifications from this app, and Now Playing's is one of them. Open settings and turn on Silent.")
            Button({ openMusicAccess(context) }) { Text("Open settings") }
        }
    }
}

/** Keeps to the last song when the music stops, so a file being chosen still has a place to go. */
@Composable
internal fun OwnCoverPage(track: Track?, s: Settings, status: Status) {
    var last by remember { mutableStateOf(track) }
    LaunchedEffect(track) { if (track != null) last = track }
    last?.let { OwnCoverSection(it, s, status) } ?: Hint("Play a song first, then choose a cover for it here.")
    OwnCoverList(s)
}
