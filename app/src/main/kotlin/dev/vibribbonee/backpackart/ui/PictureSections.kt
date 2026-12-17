package dev.vibribbonee.backpackart.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.BackpackService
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
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf<PanelPicture?>(null) }
    var reading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val ready = status.link as? LinkState.Ready
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || ready == null) return@rememberLauncherForActivityResult
        reading = true; failed = false
        scope.launch {
            chosen = readPicked(context, uri, Pictures(ready.width, ready.height, settings.crop, settings.scaling, settings.autoContrast))?.picture
            reading = false; failed = chosen == null
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Toggle("Keep the cover while paused", null, settings.showWhilePaused) { on -> store.update { it.copy(showWhilePaused = on) } }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val now = if (settings.clockWhenIdle) 2 else if (settings.blankWhenIdle) 1 else 0
            listOf("Picture", "Dark", "Clock").forEachIndexed { i, name ->
                SegmentedButton(now == i, { store.update { it.copy(blankWhenIdle = i == 1, clockWhenIdle = i == 2) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(name) }
            }
        }
        if (settings.clockWhenIdle) return@Column ClockLook(settings, store)
        Text(
            when {
                reading -> "Preparing your picture…"
                failed -> "That file could not be read. Try another one."
                settings.blankWhenIdle -> "The backpack stays on and lights up with the next song."
                settings.defaultSlot != null -> "Your own picture, saved on the backpack (program ${settings.defaultSlot})."
                else -> "Whatever the backpack normally shows."
            },
        )
        if (!settings.blankWhenIdle) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ open.launch(PICTURE_TYPES) }, enabled = ready != null && !reading) { Text("Pick image, GIF or video") }
            if (settings.defaultSlot != null) TextButton({ BackpackService.perform(Action.UseNormal) }, enabled = ready != null) { Text("Remove") }
        }
    }
    chosen?.let { p ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text("Save on the backpack?") },
            text = { PanelPreview(p) },
            confirmButton = { TextButton({ BackpackService.perform(Action.SaveDefault(p)); chosen = null }) { Text("Save") } },
            dismissButton = { TextButton({ chosen = null }) { Text("Cancel") } },
        )
    }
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
        if (uri != null) read("That file could not be read. Try another one.") { readPicked(context, uri, pictures) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(track.label, style = MaterialTheme.typography.titleMedium)
        Text(
            problem ?: when {
                busy -> "Getting the picture…"
                current == null -> "Use your own GIF, picture or video instead of the normal cover."
                current.wholeAlbum -> "Using your own cover for this album."
                else -> "Using your own cover for this song."
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ about = track; open.launch(PICTURE_TYPES) }, enabled = !busy) { Text("Choose file") }
            OutlinedButton({ about = track; linking = true }, enabled = !busy) { Text("Paste link") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (track.album.isNotBlank()) TextButton({
                val page = Uri.Builder().scheme("https").authority("www.last.fm").appendPath("music")
                    .appendPath(OnlineArt.artists(track.artist).last()).appendPath(track.album).appendPath("+images").build()
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page)) }.onFailure { problem = "No browser found." }
            }) { Text("Find on Last.fm") }
            if (current != null) TextButton({ store.remove(current); BackpackService.perform(Action.DropCover(current.key)) }) { Text("Remove") }
        }
    }

    if (linking) {
        var link by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { linking = false },
            title = { Text("Paste a link") },
            text = {
                OutlinedTextField(link, { link = it }, label = { Text("Link to a GIF or picture") }, singleLine = true,
                    supportingText = { Text("The address of the picture itself, or of its page on Last.fm") })
            },
            confirmButton = {
                TextButton({
                    linking = false
                    read("No picture found at that link. Hold your finger on the picture and copy its image address.") {
                        withContext(Dispatchers.IO) {
                            var shown: PanelPicture? = null
                            OnlineArt("").fromLink(link) { data -> pictures.decode(data).also { shown = it } != null }?.let { Picked(shown!!, it) }
                        }
                    }
                }, enabled = link.isNotBlank()) { Text("Get it") }
            },
            dismissButton = { TextButton({ linking = false }) { Text("Cancel") } },
        )
    }

    val found = picked
    val target = about
    if (found != null && target != null) {
        val album = OwnCover.albumKey(target)
        val song = OwnCover.songKey(target)
        fun save(key: String) { picked = null; scope.launch(Dispatchers.IO) { store.save(key, found.file, if (key == song) target.label else "${OnlineArt.artists(target.artist).lastOrNull().orEmpty()} – ${target.album}") } }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text("Use this cover?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PanelPreview(found.picture)
                    Text(if (found.picture.animated) "It moves: ${found.picture.frames.size} frames." else "This is a still picture.")
                    if (song != null) Button({ save(song) }, Modifier.fillMaxWidth()) { Text("For ${target.title}") }
                    if (album != null) OutlinedButton({ save(album) }, Modifier.fillMaxWidth()) { Text("For the album ${target.album}") }
                }
            },
            confirmButton = { TextButton({ picked = null }) { Text("Cancel") } },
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
        Heading("All your covers")
        for (c in all.values.sortedBy { store.label(it).lowercase() }) key(c.file) {
            val picture by produceState<PanelPicture?>(null, c) { value = withContext(Dispatchers.IO) { store.read(c)?.let(Pictures(64, 64, s.crop, s.scaling)::decode) } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(56.dp)) { PanelPreview(picture?.first()) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(store.label(c)); Hint(if (c.wholeAlbum) "Album" else "Song") }
                TextButton({ store.remove(c); BackpackService.perform(Action.DropCover(c.key)) }) { Text("Remove") }
            }
        }
    }
}
