package dev.vibribbonee.backpackart.ui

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
            note = if (ok) "Program ${p.number} downloaded." else "Program ${p.number} could not be downloaded."
        }
    }
    val saveGif = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/gif"), ::save)
    val savePng = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png"), ::save)
    val attach = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val p = about
        if (uri != null && p != null && ready != null && backpack != null) scope.launch {
            val picture = readPicked(context, uri, Pictures(ready.width, ready.height, s.crop, s.scaling))?.picture
            if (picture == null) note = "That file could not be read. Try another one."
            else withContext(Dispatchers.IO) { copies.keep(backpack, p.key, picture) }
        }
    }

    val all = status.programs
    if (ready == null || backpack == null) return Hint("Connect your backpack to see what is saved on it.")
    if (all == null) return Column { LinearProgressIndicator(Modifier.fillMaxWidth()); Hint("Asking the backpack…") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${all.size} of ${Packets.PROGRAMS} in use", style = MaterialTheme.typography.titleMedium)
        Hint("The backpack cannot send its pictures back. Those saved with this app have a preview; for others you can add one yourself. To save something new, use Show something now.")
        note?.let { Text(it) }
        if (pinned != null) OutlinedButton({ BackpackService.pin(null) }, Modifier.fillMaxWidth()) { Text("Back to album art") }
        val chosen = looping
        if (chosen == null) OutlinedButton({
            val now = Playback.parse(s.normalPlayback)?.takeIf { s.defaultSlot == null }
            looping = now?.let { if (it.mode == 0) it.ids else listOfNotNull(it.ids.getOrNull(it.index)) }.orEmpty().filter { n -> all.any { it.number == n } }
        }, Modifier.fillMaxWidth()) { Text("Choose what loops when idle") }
        else {
            Hint("They play in the order you choose them, whenever nothing else shows.")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ BackpackService.perform(Action.Loop(chosen)); looping = null }, Modifier.weight(1f), enabled = chosen.isNotEmpty()) { Text("Loop ${chosen.size}") }
                TextButton({ looping = if (chosen.size == all.size) emptyList() else all.map { it.number } }) { Text(if (chosen.size == all.size) "None" else "All") }
                TextButton({ looping = null }) { Text("Cancel") }
            }
        }
        for (p in all) key(p.number, p.key) {
            val picture by produceState<PanelPicture?>(null, changes) { value = withContext(Dispatchers.IO) { copies.read(backpack, p.key, ready.width, ready.height) } }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(72.dp)) { PanelPreview(picture) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("Program ${p.number}" + if (pinned == Pin.Program(p.number)) ", showing now" else "", style = MaterialTheme.typography.bodyLarge)
                    Hint(when (p.kind) {
                        Program.Kind.OTHER_APP -> "Saved with another app"
                        Program.Kind.COVER -> "Moving picture. This app may replace it"
                        Program.Kind.NORMAL -> "Shows when nothing is playing"
                        Program.Kind.SAVED -> "Saved with this app"
                    })
                }
                if (chosen != null) {
                    val place = chosen.indexOf(p.number)
                    if (place >= 0) Text("${place + 1}")
                    Checkbox(place >= 0, { on -> looping = if (on) chosen + p.number else chosen - p.number })
                }
            }
            if (chosen == null) Row {
                TextButton({ BackpackService.pin(Pin.Program(p.number)) }, enabled = pinned != Pin.Program(p.number)) { Text("Show") }
                var more by remember { mutableStateOf(false) }
                Box {
                    TextButton({ more = true }) { Text("More") }
                    DropdownMenu(more, { more = false }) {
                        @Composable fun item(text: String, act: () -> Unit) = DropdownMenuItem({ Text(text) }, { more = false; act() })
                        if (p.kind != Program.Kind.COVER && p.kind != Program.Kind.NORMAL) item("Use when nothing is playing") { BackpackService.perform(Action.UseProgram(p.number)) }
                        picture?.let { pic -> item("Download") { about = p; if (pic.animated) saveGif.launch("backpack-${p.number}.gif") else savePng.launch("backpack-${p.number}.png") } }
                        if (p.kind == Program.Kind.OTHER_APP) item(if (picture == null) "Add a preview" else "Change the preview") { about = p; attach.launch(PICTURE_TYPES) }
                        item("Delete from backpack") { deleting = p }
                    }
                }
            }
        }
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete program ${p.number}?") },
            text = { Text("This removes it from the backpack. It cannot be undone.") },
            confirmButton = { TextButton({ BackpackService.perform(Action.DeleteProgram(p.number)); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}
