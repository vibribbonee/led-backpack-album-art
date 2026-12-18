package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.MatrixIdle
import dev.vibribbonee.backpackart.OwnCover
import dev.vibribbonee.backpackart.OwnCoverStore
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.Track
import dev.vibribbonee.backpackart.art.OnlineArt
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A picture ready for the panel, with the file to keep. */
internal class Picked(val picture: PanelPicture, val file: ByteArray)

/** An image, GIF or video from the phone. Videos are kept as the GIF they become. */
internal suspend fun readPicked(context: Context, uri: Uri, pictures: Pictures): Picked? = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        if (resolver.getType(uri)?.startsWith("video/") == true) pictures.video(resolver, uri)?.let { Picked(it, it.gif()) }
        else resolver.openInputStream(uri)?.use { it.readBytes() }?.let { data -> pictures.decode(data)?.let { Picked(it, data) } }
    }.getOrNull()
}

internal val PICTURE_TYPES = arrayOf("image/*", "video/*")

@Composable
internal fun DefaultPicture(settings: Settings, status: Status, store: SettingsStore) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf<Uri?>(null) }
    var made by remember { mutableStateOf<Arranged?>(null) }
    var failed by remember { mutableStateOf(false) }
    val ready = status.link as? LinkState.Ready
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { failed = false; made = null; chosen = uri }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Toggle(tr(R.string.keep_the_cover_while_paused), null, settings.showWhilePaused) { on -> store.update { it.copy(showWhilePaused = on) } }
        if (settings.panels) {
            if (settings.backpacks) Heading(tr(R.string.led_panel))
            Choice(listOf(tr(R.string.dark), tr(R.string.its_own_picture), tr(R.string.clock)), settings.matrixIdle.ordinal) { i -> store.update { it.copy(matrixIdle = MatrixIdle.entries[i]) } }
            if (settings.matrixIdle == MatrixIdle.CLOCK && !(settings.backpacks && settings.clockWhenIdle)) ClockLook(settings, store)
            if (settings.backpacks) Heading(tr(R.string.backpack))
        }
        if (!settings.backpacks) return@Column
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val now = if (settings.clockWhenIdle) 2 else if (settings.blankWhenIdle) 1 else 0
            listOf(tr(R.string.picture), tr(R.string.dark), tr(R.string.clock)).forEachIndexed { i, name ->
                SegmentedButton(now == i, { store.update { it.copy(blankWhenIdle = i == 1, clockWhenIdle = i == 2) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(name) }
            }
        }
        if (settings.clockWhenIdle) return@Column ClockLook(settings, store)
        Text(
            when {
                failed -> tr(R.string.that_file_could_not_be_read_try_another)
                settings.blankWhenIdle -> tr(R.string.the_backpack_stays_on_and_lights_up_with)
                settings.defaultSlot != null -> tr(R.string.your_own_picture_saved_on_the_backpack_p, settings.defaultSlot)
                else -> tr(R.string.whatever_the_backpack_normally_shows)
            },
        )
        if (!settings.blankWhenIdle) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ open.launch(PICTURE_TYPES) }, enabled = ready != null) { Text(tr(R.string.pick_image_gif_or_video)) }
            if (settings.defaultSlot != null) TextButton({ BackpackService.perform(Action.UseNormal) }, enabled = ready != null) { Text(tr(R.string.remove)) }
        }
    }
    val uri = chosen
    if (uri != null && ready != null) AlertDialog(
        onDismissRequest = { chosen = null },
        title = { Text(tr(R.string.save_on_the_backpack)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Arrange(uri, ready.width to ready.height, settings, { chosen = null; failed = true }) { made = it } } },
        confirmButton = { TextButton({ made?.let { BackpackService.perform(Action.SaveDefault(it.picture)) }; chosen = null }, enabled = made != null) { Text(tr(R.string.save)) } },
        dismissButton = { TextButton({ chosen = null }) { Text(tr(R.string.cancel)) } },
    )
}

/** Lets the user choose a picture for the song that is playing, or for its album. */
@Composable
internal fun OwnCoverSection(track: Track, settings: Settings, status: Status) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { OwnCoverStore.get(context) }
    val all by store.flow.collectAsState()
    val current = OwnCover.find(all, track)
    if (OwnCover.songKey(track) == null) return
    // The song may change while the user is choosing, so remember which one it was about.
    var about by remember { mutableStateOf<Track?>(null) }
    var picked by remember { mutableStateOf<Picked?>(null) }
    var arranging by remember { mutableStateOf<Uri?>(null) }
    var made by remember { mutableStateOf<Arranged?>(null) }
    var linking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val ready = status.link as? LinkState.Ready
    val pictures = Pictures(ready?.width ?: 64, ready?.height ?: 64, settings.crop, settings.scaling, settings.autoContrast)

    fun read(failure: String, find: suspend () -> Picked?) {
        busy = true; problem = null
        scope.launch { picked = find(); busy = false; if (picked == null) problem = failure }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { problem = null; made = null; arranging = uri }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(track.label, style = MaterialTheme.typography.titleMedium)
        Text(
            problem ?: when {
                busy -> tr(R.string.getting_the_picture)
                current == null -> tr(R.string.use_your_own_gif_picture_or_video_instea)
                current.wholeAlbum -> tr(R.string.using_your_own_cover_for_this_album)
                else -> tr(R.string.using_your_own_cover_for_this_song)
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ about = track; open.launch(PICTURE_TYPES) }, enabled = !busy) { Text(tr(R.string.choose_file)) }
            OutlinedButton({ about = track; linking = true }, enabled = !busy) { Text(tr(R.string.paste_link)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (track.album.isNotBlank()) TextButton({
                val page = Uri.Builder().scheme("https").authority("www.last.fm").appendPath("music")
                    .appendPath(OnlineArt.artists(track.artist).last()).appendPath(track.album).appendPath("+images").build()
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page)) }.onFailure { problem = tr(R.string.no_browser_found) }
            }) { Text(tr(R.string.find_on_last_fm)) }
            if (current != null) TextButton({ store.remove(current); BackpackService.perform(Action.DropCover(current.key)) }) { Text(tr(R.string.remove)) }
        }
    }

    if (linking) {
        var link by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { linking = false },
            title = { Text(tr(R.string.paste_a_link)) },
            text = {
                OutlinedTextField(link, { link = it }, label = { Text(tr(R.string.link_to_a_gif_or_picture)) }, singleLine = true,
                    supportingText = { Text(tr(R.string.the_address_of_the_picture_itself_or_of)) })
            },
            confirmButton = {
                TextButton({
                    linking = false
                    read(tr(R.string.no_picture_found_at_that_link_hold_your)) {
                        withContext(Dispatchers.IO) {
                            var shown: PanelPicture? = null
                            OnlineArt("").fromLink(link) { data -> pictures.decode(data).also { shown = it } != null }?.let { Picked(shown!!, it) }
                        }
                    }
                }, enabled = link.isNotBlank()) { Text(tr(R.string.get_it)) }
            },
            dismissButton = { TextButton({ linking = false }) { Text(tr(R.string.cancel)) } },
        )
    }

    val file = arranging
    val found = if (file != null) made?.let { Picked(it.picture, it.file()) } else picked
    val target = about
    if ((found != null || file != null) && target != null) {
        val album = OwnCover.albumKey(target)
        val song = OwnCover.songKey(target)
        fun save(key: String) { val found = found ?: return; picked = null; arranging = null; scope.launch(Dispatchers.IO) { store.save(key, found.file, if (key == song) target.label else "${OnlineArt.artists(target.artist).lastOrNull().orEmpty()} – ${target.album}") } }
        AlertDialog(
            onDismissRequest = { picked = null; arranging = null },
            title = { Text(tr(R.string.use_this_cover)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (file != null) Arrange(file, (ready?.width ?: 64) to (ready?.height ?: 64), settings, { arranging = null; problem = tr(R.string.that_file_could_not_be_read_try_another) }) { made = it }
                    else if (found != null) PanelPreview(found.picture)
                    if (song != null) Button({ save(song) }, Modifier.fillMaxWidth(), enabled = found != null) { Text(tr(R.string.for_song, target.title)) }
                    if (album != null) OutlinedButton({ save(album) }, Modifier.fillMaxWidth(), enabled = found != null) { Text(tr(R.string.for_the_album, target.album)) }
                }
            },
            confirmButton = { TextButton({ picked = null; arranging = null }) { Text(tr(R.string.cancel)) } },
        )
    }
}

/** Every own cover, so that one can be removed without playing its song. */
@Composable
internal fun OwnCoverList(s: Settings) {
    val store = OwnCoverStore.get(LocalContext.current)
    val all by store.flow.collectAsState()
    if (all.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading(tr(R.string.all_your_covers))
        for (c in all.values.sortedBy { store.label(it).lowercase() }) key(c.file) {
            val picture by produceState<PanelPicture?>(null, c) { value = withContext(Dispatchers.IO) { store.read(c)?.let(Pictures(64, 64, s.crop, s.scaling)::decode) } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(56.dp)) { PanelPreview(picture?.first()) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(store.label(c)); Hint(if (c.wholeAlbum) tr(R.string.album) else tr(R.string.song)) }
                TextButton({ store.remove(c); BackpackService.perform(Action.DropCover(c.key)) }) { Text(tr(R.string.remove)) }
            }
        }
    }
}
