package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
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
import dev.vibribbonee.backpackart.Pin
import dev.vibribbonee.backpackart.Program
import dev.vibribbonee.backpackart.ProgramStore
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.loy
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.PlayGroups
import androidx.compose.foundation.clickable
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.protocol.Packets
import dev.vibribbonee.backpackart.protocol.Playback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything saved on the backpack. It only tells numbers and keys; the pictures are this app's own copies. */
@Composable
internal fun Programs(s: Settings, status: Status) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copies = remember { ProgramStore.get(context) }
    val changes by copies.changes.collectAsState()
    val ready = status.link as? LinkState.Ready
    val backpack = s.address
    val pinned by BackpackService.pinned.collectAsState()
    var deleting by remember { mutableStateOf<Program?>(null) }
    var looping by remember { mutableStateOf<List<Int>?>(null) } // in the order they were chosen
    var about by remember { mutableStateOf<Program?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ready != null) { if (ready != null) BackpackService.perform(Action.ListPrograms) }

    fun save(uri: android.net.Uri?) {
        val p = about ?: return
        if (uri == null || ready == null || backpack == null) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(ProgramStore.file(copies.read(backpack, p.key, ready.width, ready.height)!!)) } }.isSuccess
            }
            note = if (ok) tr(R.string.program_downloaded, p.number) else tr(R.string.program_could_not_be_downloaded, p.number)
        }
    }
    val saveGif = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/gif"), ::save)
    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png"), ::save)
    val attach = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val p = about
        if (uri != null && p != null && ready != null && backpack != null) scope.launch {
            val picture = readPicked(context, uri, Pictures(ready.width, ready.height, s.crop, s.scaling))?.picture
            if (picture == null) note = tr(R.string.that_file_could_not_be_read_try_another)
            else withContext(Dispatchers.IO) { copies.keep(backpack, p.key, picture) }
        }
    }

    val all = status.programs
    if (ready == null || backpack == null) return
    if (all == null) return Column { LinearProgressIndicator(Modifier.fillMaxWidth()); Hint(tr(R.string.asking_the_backpack)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr(R.string.of_in_use, all.size, Packets.PROGRAMS), style = MaterialTheme.typography.titleMedium)
        Hint(tr(R.string.the_backpack_cannot_send_its_pictures_ba))
        note?.let { Text(it) }
        LoyPictures(s, all, ready, backpack, copies) { note = it }
        BackToCovers()
        val chosen = looping
        Groups(s, backpack, all.map { it.number }, chosen) { looping = it }
        if (chosen == null) OutlinedButton({
            val now = Playback.parse(s.normalPlayback)?.takeIf { s.defaultSlot == null }
            looping = now?.let { if (it.mode == 0) it.ids else listOfNotNull(it.ids.getOrNull(it.index)) }.orEmpty().filter { n -> all.any { it.number == n } }
        }, Modifier.fillMaxWidth()) { Text(tr(R.string.choose_what_loops_when_idle)) }
        else {
            Hint(tr(R.string.they_play_in_the_order_you_choose_them_w))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ BackpackService.perform(Action.Loop(chosen)); looping = null }, Modifier.weight(1f), enabled = chosen.isNotEmpty()) { Text(tr(R.string.loop, chosen.size)) }
                TextButton({ looping = if (chosen.size == all.size) emptyList() else all.map { it.number } }) { Text(if (chosen.size == all.size) tr(R.string.none) else tr(R.string.all)) }
                TextButton({ looping = null }) { Text(tr(R.string.cancel)) }
            }
        }
        for (p in all) key(p.number, p.key) {
            val picture by produceState<PanelPicture?>(null, changes) { value = withContext(Dispatchers.IO) { copies.read(backpack, p.key, ready.width, ready.height) } }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(72.dp)) { PanelPreview(picture) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(tr(R.string.program, p.number) + if (pinned == Pin.Program(p.number)) tr(R.string.showing_now) else "", style = MaterialTheme.typography.bodyLarge)
                    Hint(when (p.kind) {
                        Program.Kind.OTHER_APP -> tr(R.string.saved_with_another_app)
                        Program.Kind.COVER -> tr(R.string.moving_picture_this_app_may_replace_it)
                        Program.Kind.NORMAL -> tr(R.string.shows_when_nothing_is_playing)
                        Program.Kind.SAVED -> tr(R.string.saved_with_this_app)
                    })
                }
                if (chosen != null) {
                    val place = chosen.indexOf(p.number)
                    if (place >= 0) Text("${place + 1}")
                    Checkbox(place >= 0, { on -> looping = if (on) chosen + p.number else chosen - p.number })
                }
            }
            if (chosen == null) Row {
                TextButton({ BackpackService.pin(Pin.Program(p.number)) }, enabled = pinned != Pin.Program(p.number)) { Text(tr(R.string.show)) }
                var more by remember { mutableStateOf(false) }
                Box {
                    TextButton({ more = true }) { Text(tr(R.string.more)) }
                    DropdownMenu(more, { more = false }) {
                        @Composable fun item(text: String, act: () -> Unit) = DropdownMenuItem({ Text(text) }, { more = false; act() })
                        if (p.kind != Program.Kind.COVER && p.kind != Program.Kind.NORMAL) item(tr(R.string.use_when_nothing_is_playing)) { BackpackService.perform(Action.UseProgram(p.number)) }
                        picture?.let { pic -> item(tr(R.string.download)) { about = p; if (pic.animated) saveGif.launch("backpack-${p.number}.gif") else savePng.launch("backpack-${p.number}.png") } }
                        if (p.kind == Program.Kind.OTHER_APP) item(if (picture == null) tr(R.string.add_a_preview) else tr(R.string.change_the_preview)) { about = p; attach.launch(PICTURE_TYPES) }
                        item(tr(R.string.delete_from_backpack)) { deleting = p }
                    }
                }
            }
        }
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr(R.string.delete_program, p.number)) },
            text = { Text(tr(R.string.this_removes_it_from_the_backpack_it_can)) },
            confirmButton = { TextButton({ BackpackService.perform(Action.DeleteProgram(p.number)); deleting = null }) { Text(tr(R.string.delete)) } },
            dismissButton = { TextButton({ deleting = null }) { Text(tr(R.string.cancel)) } },
        )
    }
}

/**
 * Pictures LOY SPACE saved on the backpack, fetched from LOY's server by their keys: each becomes the program's
 * preview here and goes into the library. Behind the one LOY consent.
 */
@Composable
private fun LoyPictures(s: Settings, all: List<Program>, ready: LinkState.Ready, backpack: String, copies: ProgramStore, said: (String) -> Unit) {
    // Those from LOY SPACE, and this app's own this phone has no copy of (saved from another phone, or before a reinstall).
    val changes by copies.changes.collectAsState()
    val others by produceState(emptyList<Program>(), all, changes) {
        value = withContext(Dispatchers.IO) {
            all.filter { it.kind == Program.Kind.OTHER_APP || (it.kind == Program.Kind.SAVED && copies.read(backpack, it.key, ready.width, ready.height) == null) }
        }
    }
    if (others.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    if (asking && s.loyGuest.isEmpty()) return LoyConsent(dev.vibribbonee.backpackart.SettingsStore.get(context))
    OutlinedButton({
        if (s.loyGuest.isEmpty()) { asking = true; return@OutlinedButton }
        busy = true
        scope.launch {
            val got = withContext(Dispatchers.IO) {
                runCatching {
                    val urls = s.loy().programs(others.map { it.key })
                    val pictures = Pictures(ready.width, ready.height, s.crop, s.scaling, s.autoContrast)
                    val library = dev.vibribbonee.backpackart.Library.get(context)
                    others.count { p ->
                        val picture = urls[p.key]?.let { u -> runCatching { pictures.decode(dev.vibribbonee.backpackart.art.PictureSearch.download(u)) }.getOrNull() }
                        picture?.also { copies.keep(backpack, p.key, it); library.add(it) } != null
                    }
                }
            }
            said(got.fold({ if (it == 0) tr(R.string.loy_pictures_none) else tr(R.string.loy_pictures_got, it) }, { tr(R.string.search_unreachable) }))
            busy = false
        }
    }, Modifier.fillMaxWidth(), enabled = !busy) { Text(if (busy) tr(R.string.loy_pictures_busy) else tr(R.string.loy_pictures)) }
}

/** How saving works, for every picture saved: sparing the storage, and how long each plays. On the Backpack page. */
@Composable
internal fun SavingSettings(s: Settings) {
    val context = LocalContext.current
    // Storage wears out with writes; only saving does that, never showing, drawing live or games.
    val store = remember { dev.vibribbonee.backpackart.SettingsStore.get(context) }
    Toggle(tr(R.string.spare_storage), tr(R.string.spare_storage_detail, s.storageWrites), s.spareStorage) { on -> store.update { it.copy(spareStorage = on) } }
    Text(tr(R.string.each_plays))
    Choice(PLAY_SECONDS.map { if (it == 0) tr(R.string.play_once) else "$it s" }, PLAY_SECONDS.indexOf(s.playSeconds).coerceAtLeast(0)) { i -> store.update { it.copy(playSeconds = PLAY_SECONDS[i]) } }
}

/** Once through, or for so many seconds: for pictures saved from then on. */
private val PLAY_SECONDS = listOf(0, 5, 10, 30)

/**
 * Play groups: a tap loops one. While choosing what loops, the choice can be kept under a name, and groups can go.
 * [pick] fills the choice from a group, to change it.
 */
@Composable
private fun Groups(s: Settings, backpack: String, saved: List<Int>, chosen: List<Int>?, pick: (List<Int>) -> Unit) {
    val store = SettingsStore.get(LocalContext.current)
    val groups = PlayGroups.of(s.playGroups, backpack)
    val now = Playback.parse(s.normalPlayback)?.takeIf { s.defaultSlot == null && it.mode == 0 }?.ids
    if (groups.isNotEmpty()) ScrollRow {
        for (g in groups) {
            val plays = PlayGroups.playable(g, saved)
            if (chosen == null) FilterChip(plays.isNotEmpty() && plays == now, { BackpackService.perform(Action.Loop(plays)) }, { Text(g.name) }, enabled = plays.isNotEmpty())
            else InputChip(false, { pick(plays) }, { Text(g.name) }, trailingIcon = {
                Icon(ToolSymbols.REMOVE, tr(R.string.delete_group, g.name), Modifier.size(18.dp).clickable { store.update { it.copy(playGroups = PlayGroups.without(it.playGroups, backpack, g.name)) } })
            })
        }
    }
    if (chosen == null && groups.isNotEmpty()) PlayTogether(groups, saved)
    if (chosen != null && chosen.isNotEmpty()) {
        var name by remember { mutableStateOf("") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(name, { name = it.take(30) }, Modifier.weight(1f), label = { Text(tr(R.string.group_name)) }, singleLine = true)
            OutlinedButton({ store.update { it.copy(playGroups = PlayGroups.with(it.playGroups, backpack, PlayGroups.Group(name, chosen))) }; name = "" }, enabled = name.isNotBlank()) { Text(tr(R.string.keep_group)) }
        }
    }
}

/** A group on every backpack in the party, in step: friends' phones join from Play → Join with their backpack. */
@Composable
private fun PlayTogether(groups: List<PlayGroups.Group>, saved: List<Int>) {
    val hosting by dev.vibribbonee.backpackart.party.Together.hosting.collectAsState()
    val joined by dev.vibribbonee.backpackart.party.PartyHost.joined.collectAsState()
    hosting?.let { r ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.together_playing, r.name))
                Hint(tr(R.string.together_joined, dev.vibribbonee.backpackart.party.PartyHost.backpacks))
            }
            OutlinedButton({ dev.vibribbonee.backpackart.party.Together.host(null); BackpackService.pin(null) }) { Text(tr(R.string.together_stop)) }
        }
        return
    }
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }) { Text(tr(R.string.together)) }
    if (!open) return
    var pick by remember { mutableIntStateOf(0) }
    var each by remember { mutableIntStateOf(1) }
    val steps = listOf(5, 10, 30)
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(tr(R.string.together)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ScrollRow { groups.forEachIndexed { i, g -> FilterChip(pick == i, { pick = i }, { Text(g.name) }) } }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.together_each), Modifier.weight(1f))
                    Choice(steps.map { "$it s" }, each, Modifier) { each = it }
                }
                Hint(tr(R.string.together_hint))
                if (joined.isNotEmpty()) Text(tr(R.string.together_joined, dev.vibribbonee.backpackart.party.PartyHost.backpacks))
            }
        },
        confirmButton = {
            val g = groups.getOrNull(pick)
            val plays = g?.let { PlayGroups.playable(it, saved) }.orEmpty()
            TextButton({ BackpackService.perform(Action.PlayTogether(g!!.name, plays, steps[each] * 1000L)); open = false }, enabled = plays.isNotEmpty()) { Text(tr(R.string.together_start)) }
        },
        dismissButton = { TextButton({ open = false }) { Text(tr(R.string.cancel)) } },
    )
}
