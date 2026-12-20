package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
import android.content.Context
import android.content.Intent
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS
import android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.annotation.StringRes
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.BatteryTracker
import dev.vibribbonee.backpackart.MatrixIdle
import dev.vibribbonee.backpackart.NowPlayingListener
import dev.vibribbonee.backpackart.OwnCover
import dev.vibribbonee.backpackart.OwnCoverStore
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.Track
import dev.vibribbonee.backpackart.Updater
import dev.vibribbonee.backpackart.ble.LinkState

internal enum class Page(@StringRes private val res: Int) {
    SHOW(R.string.page_show_something_now), OWN(R.string.page_your_own_covers), DAY(R.string.page_brightness_through_the_day), PROGRAMS(R.string.saved_on_the_backpack), LOOK(R.string.page_picture_look), APPS(R.string.page_music_sources), IDLE(R.string.page_when_nothing_is_playing), ONLINE(R.string.page_online_covers), DISPLAYS(R.string.page_displays), ABOUT(R.string.page_about_and_updates), BATTERY(R.string.page_power_bank);

    val title get() = tr(res)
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
    val main = if (s.activeBackpack == null && s.hasDisplay) matrix else status
    // Nothing to preview until a display is chosen: the setup below comes first.
    if (s.hasDisplay) PanelPreview(remember(main.picture, s.gamma) { main.picture?.asSeen(s.gamma) }, main.progress)
    if (s.activeBackpack != null) ConnectionStatus(s, status, track)
    if (s.activeMatrix != null) MatrixConnection(s, matrix, track)
    if (!s.hasDisplay) {
        Text(tr(R.string.where_should_your_album_art_go), style = MaterialTheme.typography.titleMedium)
        Button({ if (s.address == null) choose() else { store.update { it.copy(backpacks = true) }; BackpackService.start(context) } }, Modifier.fillMaxWidth()) {
            Text(if (s.address == null) tr(R.string.choose_backpack) else tr(R.string.use_your_backpack))
        }
        OutlinedButton({
            store.update { it.copy(panels = true, backpacks = it.address != null && it.backpacks) }
            if (s.matrix == null) open(Page.DISPLAYS) else BackpackService.start(context)
        }, Modifier.fillMaxWidth()) { Text(if (s.matrix == null) tr(R.string.choose_an_led_panel) else tr(R.string.use_your_led_panel)) }
    }
    // Connecting and album art are separate: with covers off, pictures and games still go to the backpack.
    else if (!s.enabled) Button({ store.update { it.copy(enabled = true) }; if (!nearby) choose() else BackpackService.start(context) }, Modifier.fillMaxWidth()) { Text(tr(R.string.connect)) }
    else {
        Toggle(tr(R.string.show_album_art), tr(if (s.albumArt) R.string.album_art_on else R.string.album_art_off), s.albumArt) { on -> store.update { it.copy(albumArt = on) } }
        TextButton({ store.update { it.copy(enabled = false) } }) { Text(tr(R.string.disconnect)) }
    }
    if (locked && s.backpacks) Password(s, status, store)
    if (!canSeeMusic) MusicAccess()
    asking?.let { NewApp(it, store) }
    if (canSeeMusic) NearbyHidden(s)
    PowerAsk()
    NewVersion(updater, update)
    (status.link as? LinkState.Ready)?.let {
        if (!it.on) Button({ BackpackService.perform(Action.Power(true)) }, Modifier.fillMaxWidth()) { Text(tr(R.string.turn_the_screen_on)) }
        Brightness(it, s, status)
    }
    if (matrix.link is LinkState.Ready) MatrixBrightness(s, store)

    val pinned by BackpackService.pinned.collectAsState()
    if (pinned != null) OutlinedButton({ BackpackService.pin(null) }, Modifier.fillMaxWidth()) { Text(tr(R.string.back_to_album_art)) }

    // Today's song may want a cover of the user's own.
    val own by remember { OwnCoverStore.get(context) }.flow.collectAsState()
    if (s.hasDisplay) Group(null) {
        PageRow(Page.OWN.title, when {
            track == null || OwnCover.songKey(track) == null -> if (own.isEmpty()) tr(R.string.play_a_song_to_choose_one) else tr(R.string.n_saved, own.size)
            OwnCover.find(own, track) != null -> tr(R.string.in_use_for, track.title)
            else -> tr(R.string.choose_one_for, track.title)
        }) { open(Page.OWN) }
    }
}

/** Everything that is set once, by subject. */
@Composable
internal fun ColumnScope.SettingsHub(s: Settings, status: Status, open: (Page) -> Unit) {
    val context = LocalContext.current
    val updater = remember { Updater.get(context) }
    val update by updater.status.collectAsState()
    Group(tr(R.string.album_art)) {
        PageRow(Page.APPS.title, remember(s) { s.appsSummary(context) }) { open(Page.APPS) }
        PageRow(Page.ONLINE.title, when {
            s.findMissing && s.findAnimated -> tr(R.string.missing_and_animated_covers)
            s.findMissing -> tr(R.string.missing_covers)
            s.findAnimated -> tr(R.string.animated_covers)
            else -> tr(R.string.off)
        }) { open(Page.ONLINE) }
        PageRow(Page.LOOK.title, s.lookSummary()) { open(Page.LOOK) }
        PageRow(Page.IDLE.title, s.idleSummary()) { open(Page.IDLE) }
        PageRow(Page.OWN.title, tr(R.string.settings_own_covers)) { open(Page.OWN) }
    }
    Group(tr(R.string.display)) {
        PageRow(Page.DISPLAYS.title, listOfNotNull(tr(R.string.backpack).takeIf { s.activeBackpack != null }, tr(R.string.led_panel).takeIf { s.activeMatrix != null }).joinToString(tr(R.string.list_and)).ifEmpty { tr(R.string.none_chosen_yet) }) { open(Page.DISPLAYS) }
        PageRow(Page.DAY.title, if (s.dayOn) tr(R.string.on_time_points, s.day.points.size) else tr(R.string.off)) { open(Page.DAY) }
        if (s.activeBackpack != null) {
            PageRow(Page.PROGRAMS.title, status.programs?.let { tr(R.string.n_pictures, it.size) } ?: tr(R.string.see_show_and_delete_pictures)) { open(Page.PROGRAMS) }
            val tracker = remember { BatteryTracker.get(context) }
            val battery by tracker.battery.collectAsState()
            val watts by tracker.watts.collectAsState()
            PageRow(Page.BATTERY.title, battery.summary(watts)) { open(Page.BATTERY) }
        }
    }
    Group(null) { PageRow(Page.ABOUT.title, update.newer?.let { tr(R.string.version_is_available, it.version) } ?: tr(R.string.version, updater.installed)) { open(Page.ABOUT) } }
}

@Composable
private fun Group(title: String?, rows: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (title != null) Heading(title)
    Card(Modifier.fillMaxWidth(), content = rows)
}

private fun Settings.idleSummary(): String {
    val backpack = if (clockWhenIdle) tr(R.string.clock) else if (blankWhenIdle) tr(R.string.dark_screen) else if (defaultSlot != null) tr(R.string.your_own_picture) else tr(R.string.the_backpacks_normal_picture)
    val panel = when (matrixIdle) { MatrixIdle.OFF -> tr(R.string.dark_screen); MatrixIdle.OWN -> tr(R.string.the_panels_own_picture); MatrixIdle.CLOCK -> tr(R.string.clock) }
    return if (activeMatrix == null) backpack else if (activeBackpack == null) panel else if (backpack == panel) backpack else tr(R.string.different_per_display)
}

private fun Settings.lookSummary() = scaling.name.lowercase().replaceFirstChar { it.uppercase() } + if (crop) tr(R.string.fills_the_panel) else tr(R.string.whole_cover)

private fun Settings.appsSummary(context: Context) =
    (seenApps.filter { follows(it) }.mapNotNull { NowPlayingListener.label(context, it) }.sorted() +
        listOfNotNull(tr(R.string.nearby_songs).takeIf { nearby }, "casting".takeIf { cast })).joinToString()
        .ifEmpty { if (newAppsOn) tr(R.string.new_apps_turn_on_automatically) else tr(R.string.none_chosen_yet) }

@Composable
internal fun ConnectionStatus(s: Settings, status: Status, track: Track?) = when (status.link) {
    is LinkState.Ready -> Connection(Light.GOOD, tr(R.string.backpack_connected), if (!status.link.on) tr(R.string.its_screen_is_off) else if (status.progress != null) tr(R.string.sending) else status.showing.text(track, tr(R.string.dark)))
    LinkState.Searching -> Connection(Light.WAITING, tr(R.string.looking_for_the_backpack), tr(R.string.turn_it_on_and_close_loy_space_only_one))
    LinkState.BluetoothOff -> Connection(Light.BAD, tr(R.string.bluetooth_is_off), tr(R.string.turn_it_on_to_reach_your_backpack))
    LinkState.PasswordNeeded -> Connection(Light.BAD, tr(R.string.backpack_locked), tr(R.string.enter_its_password_below))
    LinkState.PasswordWrong -> Connection(Light.BAD, tr(R.string.backpack_locked), tr(R.string.that_password_is_not_right_enter_it_agai))
    is LinkState.Unknown -> Connection(Light.BAD, tr(R.string.not_supported), null)
    LinkState.Off -> Connection(Light.OFF, tr(R.string.backpack_not_connected), if (s.address == null) tr(R.string.choose_your_backpack_to_start) else tr(R.string.loy_space_can_connect_now))
}

@Composable
private fun MusicAccess() {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(R.string.allow_access_to_the_current_song), style = MaterialTheme.typography.titleSmall)
            Text(tr(R.string.android_shares_the_song_and_its_cover_on))
            Button({ openMusicAccess(context) }) { Text(tr(R.string.open_settings)) }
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
            Text(tr(R.string.songs_playing_nearby_cannot_be_seen), style = MaterialTheme.typography.titleSmall)
            Text(tr(R.string.android_hides_silent_notifications_from))
            Button({ openMusicAccess(context) }) { Text(tr(R.string.open_settings)) }
        }
    }
}

/** Keeps to the last song when the music stops, so a file being chosen still has a place to go. */
@Composable
internal fun OwnCoverPage(track: Track?, s: Settings, status: Status) {
    var last by remember { mutableStateOf(track) }
    LaunchedEffect(track) { if (track != null) last = track }
    last?.let { OwnCoverSection(it, s, status) } ?: Hint(tr(R.string.play_a_song_first_then_choose_a_cover_fo))
    OwnCoverList(s)
}
