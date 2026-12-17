package dev.vibribbonee.backpackart.ui

import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Library
import dev.vibribbonee.backpackart.Pin
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.Faces
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pattern
import dev.vibribbonee.backpackart.image.TextEffect
import dev.vibribbonee.backpackart.image.TextPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

private val COLOURS = listOf("White" to 0xFFFFFF, "Red" to 0xFF2020, "Orange" to 0xFF8000, "Yellow" to 0xFFE000, "Green" to 0x20E040, "Blue" to 0x2070FF, "Pink" to 0xFF40B0)

private enum class Tool(val title: String) { TEXT("Text"), LIBRARY("Library"), FILE("Picture"), LIGHT("Light"), DRAW("Draw"), CLOCK("Clock"), SCORE("Scoreboard"), TIMER("Timer") }

/** Puts something on the backpack right away. It stays until the user goes back to album art. */
@Composable
internal fun ShowNow(s: Settings, status: Status, matrix: Status, store: SettingsStore) {
    val backpack = status.link as? LinkState.Ready
    val ready = backpack ?: matrix.link as? LinkState.Ready // made for the larger one; the panel makes it fit
    var tool by rememberSaveable { mutableStateOf(Tool.TEXT) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Timers run on the backpack itself.
            for (t in Tool.entries) if (t != Tool.TIMER || s.backpacks) FilterChip(tool == t, { tool = t }, { Text(t.title) })
        }
        if (ready == null) Hint("Connect your backpack or LED panel to show something on it.")
        val size = (ready?.width ?: 64) to (ready?.height ?: 64)
        when (tool) {
            Tool.TEXT -> TextTool(s, status, ready != null, size)
            Tool.LIBRARY -> LibraryTool(s, status, ready != null, size)
            Tool.LIGHT -> LightTool(s, status, ready != null, size)
            Tool.FILE -> FileTool(s, status, ready != null, size)
            Tool.DRAW -> DrawTool(s, status, ready != null, size)
            Tool.CLOCK -> ClockTool(s, status, ready != null, size, store)
            Tool.SCORE -> ScoreTool(s, ready != null, size)
            Tool.TIMER -> TimerTool(status)
        }
    }
}

/** The preview, and what to do with it. */
@Composable
private fun Stage(p: PanelPicture?, s: Settings, status: Status, canShow: Boolean, keep: Boolean = true) {
    val pinned by BackpackService.pinned.collectAsState()
    PanelPreview(remember(p, s.gamma) { p?.asSeen(s.gamma) }, status.progress, 240.dp)
    Buttons(p, status, canShow, (pinned as? Pin.Picture)?.picture === p && p != null, keep)
}

@Composable
private fun Buttons(p: PanelPicture?, status: Status, canShow: Boolean, shown: Boolean, keep: Boolean) {
    val pinned by BackpackService.pinned.collectAsState()
    val ready = status.link is LinkState.Ready
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ BackpackService.pin(p?.let(Pin::Picture)) }, Modifier.weight(1f), enabled = canShow && p != null && !shown) { Text(if (shown) "On show" else "Show now") }
        if (pinned != null) OutlinedButton({ BackpackService.pin(null) }) { Text("Back to album art") }
    }
    Row(Modifier.fillMaxWidth()) {
        TextButton({ p?.let { BackpackService.perform(Action.SaveProgram(it)) } }, enabled = ready && p != null && status.progress == null) { Text("Save on the backpack") }
        if (keep) Keep(p)
    }
}

/** Puts [p] in the library. */
@Composable
private fun Keep(p: PanelPicture?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kept by remember(p) { mutableStateOf(false) }
    TextButton({ kept = true; scope.launch(Dispatchers.IO) { p?.let(Library.get(context)::add) } }, enabled = p != null && !kept) { Text(if (kept) "In the library" else "Add to library") }
}

/** Ready-made pictures: anything the phone has an emoji for, and what the user kept. */
@Composable
private fun LibraryTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    val context = LocalContext.current
    val library = remember { Library.get(context) }
    val files by library.files.collectAsState()
    var file by rememberSaveable { mutableStateOf<String?>(null) }
    var emoji by rememberSaveable { mutableStateOf(EMOJI[0]) }
    var effect by rememberSaveable { mutableStateOf(TextEffect.STILL) }
    val mine = file
    val p by produceState<PanelPicture?>(null, mine, emoji, effect, size) {
        value = withContext(Dispatchers.Default) {
            if (mine != null) library.read(mine, size.first, size.second)
            else emoji.ifBlank { null }?.let { TextPicture.draw(it.trim(), 0xFFFFFF, effect, size.first, size.second) }
        }
    }
    Stage(p, s, status, canShow, keep = mine == null)
    if (files.isNotEmpty()) {
        Heading("Yours")
        Tiles(files) { f ->
            val small by produceState<PanelPicture?>(null, f) { value = withContext(Dispatchers.IO) { library.read(f, size.first, size.second) } }
            Box(Modifier.size(64.dp).border(2.dp, if (f == mine) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small)
                .selectable(f == mine) { file = f }.semantics { contentDescription = "Your picture" }) { PanelPreview(small, null, 64.dp) }
        }
        if (mine != null) TextButton({ library.remove(mine); file = null }) { Text("Remove this one from the library") }
    }
    Heading("Emoji")
    Tiles(EMOJI) { e ->
        Box(Modifier.size(48.dp).border(2.dp, if (mine == null && e == emoji) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small)
            .selectable(mine == null && e == emoji) { emoji = e; file = null }, contentAlignment = Alignment.Center) { Text(e, style = MaterialTheme.typography.headlineSmall) }
    }
    OutlinedTextField(emoji, { emoji = it.take(24); file = null }, Modifier.fillMaxWidth(), label = { Text("Or type any emoji") }, singleLine = true)
    if (mine == null) Effects(listOf(TextEffect.STILL, TextEffect.PULSE, TextEffect.WAVE, TextEffect.BLINK, TextEffect.SCROLL), effect) { effect = it }
}

private val EMOJI = "❤️ 💙 💜 🖤 😀 😎 🥰 😂 😭 😴 🤖 👾 👻 💀 🎃 🐱 🐶 🦊 🐸 🐝 🦋 🌈 🌸 🌻 🍀 🌙 ⭐ ⚡ 🔥 ❄️ 🎵 🎧 🎮 🍕 🍓 ☕ 🚀 🚲 👋 👍 ✌️ 🤘 ⚠️ 🛑 ⬅️ ➡️".split(' ')

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Tiles(all: List<T>, tile: @Composable (T) -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { for (t in all) key(t) { tile(t) } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Effects(all: List<TextEffect>, chosen: TextEffect, choose: (TextEffect) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (e in all) FilterChip(chosen == e, { choose(e) }, { Text(e.title) }) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LightTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    var pattern by rememberSaveable { mutableStateOf(Pattern.RAINBOW) }
    var colour by rememberSaveable { mutableIntStateOf(0x2070FF) }
    val used = if (pattern.takesColour) colour else 0
    val p by produceState<PanelPicture?>(null, pattern, used, size) { value = withContext(Dispatchers.Default) { pattern.draw(used, size.first, size.second) } }
    Stage(p, s, status, canShow)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (o in Pattern.entries) FilterChip(pattern == o, { pattern = o }, { Text(o.title) }) }
    if (pattern.takesColour) Colours(colour) { colour = it }
    if (pattern == Pattern.BARS) Hint("It moves by itself and does not follow the music.")
    SlowHint()
}

@Composable
private fun TextTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    var text by rememberSaveable { mutableStateOf("") }
    var colour by rememberSaveable { mutableIntStateOf(0xFFFFFF) }
    var effect by rememberSaveable { mutableStateOf(TextEffect.STILL) }
    val words by produceState<PanelPicture?>(null, text, colour, effect, size) {
        delay(150) // not for every letter
        value = if (text.isBlank()) null else withContext(Dispatchers.Default) { TextPicture.draw(text.trim(), colour, effect, size.first, size.second) }
    }
    Stage(words, s, status, canShow)
    OutlinedTextField(text, { text = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Text") })
    if (effect != TextEffect.RAINBOW) Colours(colour) { colour = it }
    Effects(TextEffect.entries, effect) { effect = it }
    if (effect != TextEffect.STILL) SlowHint()
}

@Composable
private fun FileTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    var uri by remember { mutableStateOf<android.net.Uri?>(null) }
    var made by remember { mutableStateOf<Arranged?>(null) }
    var unreadable by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) { uri = it; made = null; unreadable = false } }
    val file = uri
    if (file == null) PanelPreview(null, null, 240.dp)
    else Arrange(file, size, s, { uri = null; unreadable = true }) { made = it }
    status.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
    val pinned by BackpackService.pinned.collectAsState()
    val p = made?.picture
    Buttons(p, status, canShow, p != null && (pinned as? Pin.Picture)?.picture === p, keep = true)
    OutlinedButton({ open.launch(PICTURE_TYPES) }, Modifier.fillMaxWidth()) { Text(if (file == null) "Pick image, GIF or video" else "Pick another one") }
    if (unreadable) Hint("That file could not be read. Try another one.")
    if (p?.animated == true) SlowHint()
}

@Composable private fun SlowHint() = Hint("Moving pictures can take a while to send the first time.")

@Composable
private fun DrawTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    val (w, h) = size
    var px by rememberSaveable(size) { mutableStateOf(IntArray(w * h)) }
    var undo by remember(size) { mutableStateOf(emptyList<IntArray>()) }
    var colour by rememberSaveable { mutableIntStateOf(0xFFFFFF) }
    var erase by rememberSaveable { mutableStateOf(false) }
    var brush by rememberSaveable { mutableIntStateOf(2) }
    val picture = remember(px) { PanelPicture(w, h, listOf(GifEncoder.Frame(px, 0))) }
    val pinned by BackpackService.pinned.collectAsState()
    var mine by remember { mutableStateOf<Pin?>(null) }
    // Once it is on the backpack, every stroke goes there too.
    LaunchedEffect(picture) { if (mine != null && pinned === mine) BackpackService.pin(Pin.Picture(picture).also { mine = it }) }
    fun change(to: IntArray) { undo = (undo + px).takeLast(30); px = to }

    DrawPad(px, w, h, if (erase) 0 else colour, brush) { change(it) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ px = undo.last(); undo = undo.dropLast(1) }, enabled = undo.isNotEmpty()) { Text("Undo") }
        OutlinedButton({ change(IntArray(w * h)) }) { Text("Clear") }
        OutlinedButton({ change(IntArray(w * h) { if (px[it] == 0) colour else px[it] }) }) { Text("Fill behind") }
    }
    Colours(if (erase) null else colour) { colour = it; erase = false }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (n in listOf(1, 2, 4, 8)) FilterChip(brush == n, { brush = n }, { Text("$n") }, Modifier.semantics { contentDescription = "Brush of $n LEDs" })
        FilterChip(erase, { erase = !erase }, { Text("Eraser") })
    }
    val shown = mine != null && pinned === mine
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ BackpackService.pin(Pin.Picture(picture).also { mine = it }) }, Modifier.weight(1f), enabled = canShow && !shown) { Text(if (shown) "Follows your drawing" else "Show now") }
        if (pinned != null) OutlinedButton({ BackpackService.pin(null) }) { Text("Back to album art") }
    }
    Row {
        TextButton({ BackpackService.perform(Action.SaveProgram(picture)) }, enabled = status.link is LinkState.Ready && status.progress == null) { Text("Save on the backpack") }
        Keep(picture)
    }
}

@Composable
private fun ClockTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>, store: SettingsStore) {
    val context = LocalContext.current
    val pinned by BackpackService.pinned.collectAsState()
    val now = nowMinute()
    val face = remember(now, s.clockColour, s.clockDate, size) {
        Faces.clock(LocalDateTime.now(), DateFormat.is24HourFormat(context), s.clockDate, s.clockColour, size.first, size.second)
    }
    PanelPreview(remember(face, s.gamma) { face.asSeen(s.gamma) }, status.progress, 240.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ BackpackService.pin(Pin.Clock) }, Modifier.weight(1f), enabled = canShow && pinned != Pin.Clock) { Text(if (pinned == Pin.Clock) "On show" else "Show now") }
        if (pinned != null) OutlinedButton({ BackpackService.pin(null) }) { Text("Back to album art") }
    }
    ClockLook(s, store)
}

@Composable
internal fun ClockLook(s: Settings, store: SettingsStore) {
    Colours(s.clockColour) { c -> store.update { it.copy(clockColour = c) } }
    Toggle("Show the date", null, s.clockDate) { on -> store.update { it.copy(clockDate = on) } }
    Hint("Your phone sends the time every minute, which uses some extra battery.")
}

/** Both run on the backpack itself, which decides how they look. */
@Composable
private fun TimerTool(status: Status) {
    val pinned by BackpackService.pinned.collectAsState()
    val ready = status.link is LinkState.Ready
    var minutes by rememberSaveable { mutableStateOf("5") }
    var seconds by rememberSaveable { mutableStateOf("0") }
    val total = (minutes.toIntOrNull() ?: 0) * 60 + (seconds.toIntOrNull() ?: 0)
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(200) } }
    fun text(ms: Long) = (ms.coerceAtLeast(0) / 1000).let { if (it >= 3600) "%d:%02d:%02d".format(it / 3600, it / 60 % 60, it % 60) else "%d:%02d".format(it / 60, it % 60) }
    val on = pinned
    if (on is Pin.Countdown || on is Pin.Stopwatch) {
        Text(if (on is Pin.Countdown) text(on.end - now + 999) else text(now - (on as Pin.Stopwatch).start), style = MaterialTheme.typography.displayMedium)
        Hint("The backpack counts by itself. A lost connection restarts a stopwatch.")
    }
    if (on != null) OutlinedButton({ BackpackService.pin(null) }, Modifier.fillMaxWidth()) { Text("Back to album art") }
    if (!ready) Hint("These run on the backpack, so they need one.")
    Heading("Countdown")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, value, set) in listOf(Triple("Minutes", minutes) { v: String -> minutes = v }, Triple("Seconds", seconds) { v: String -> seconds = v }))
            OutlinedTextField(value, { v -> set(v.filter { it in '0'..'9' }.take(if (label == "Minutes") 4 else 2)) }, Modifier.weight(1f), label = { Text(label) }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
    }
    Button({ BackpackService.pin(Pin.Countdown(System.currentTimeMillis() + total * 1000L)) }, Modifier.fillMaxWidth(), enabled = ready && total in 1..359_999) { Text("Start countdown") }
    Heading("Stopwatch")
    Button({ BackpackService.pin(Pin.Stopwatch(System.currentTimeMillis())) }, Modifier.fillMaxWidth(), enabled = ready) { Text(if (on is Pin.Stopwatch) "Start over" else "Start stopwatch") }
}

@Composable
private fun ScoreTool(s: Settings, canShow: Boolean, size: Pair<Int, Int>) {
    var left by rememberSaveable { mutableIntStateOf(0) }
    var right by rememberSaveable { mutableIntStateOf(0) }
    var leftRgb by rememberSaveable { mutableIntStateOf(0xFF2020) }
    var rightRgb by rememberSaveable { mutableIntStateOf(0x2070FF) }
    val picture = remember(left, right, leftRgb, rightRgb, size) { Faces.score(left, right, leftRgb, rightRgb, size.first, size.second) }
    val pinned by BackpackService.pinned.collectAsState()
    var mine by remember { mutableStateOf<Pin?>(null) }
    LaunchedEffect(picture) { if (mine != null && pinned === mine) BackpackService.pin(Pin.Picture(picture).also { mine = it }) }
    val shown = mine != null && pinned === mine
    PanelPreview(remember(picture, s.gamma) { picture.asSeen(s.gamma) }, null, 240.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ BackpackService.pin(Pin.Picture(picture).also { mine = it }) }, Modifier.weight(1f), enabled = canShow && !shown) { Text(if (shown) "Follows the score" else "Show now") }
        if (pinned != null) OutlinedButton({ BackpackService.pin(null) }) { Text("Back to album art") }
    }
    Side("Left", left, leftRgb, { left = it }) { leftRgb = it }
    Side("Right", right, rightRgb, { right = it }) { rightRgb = it }
    OutlinedButton({ left = 0; right = 0 }, enabled = left + right > 0) { Text("Start over") }
}

@Composable
private fun Side(name: String, score: Int, rgb: Int, set: (Int) -> Unit, colour: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        FilledTonalButton({ set(score - 1) }, enabled = score > 0, modifier = Modifier.semantics { contentDescription = "$name minus one" }) { Text("−") }
        Text("$score", style = MaterialTheme.typography.headlineMedium)
        FilledTonalButton({ set(score + 1) }, enabled = score < 999, modifier = Modifier.semantics { contentDescription = "$name plus one" }) { Text("+") }
    }
    Colours(rgb, colour)
}

@Composable
internal fun Colours(chosen: Int?, choose: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    for ((name, rgb) in COLOURS) Box(
        Modifier.size(40.dp).clip(CircleShape)
            .border(3.dp, if (rgb == chosen) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
            .selectable(rgb == chosen) { choose(rgb) }.semantics { contentDescription = name }.padding(6.dp)
            .background(Color(0xFF000000 or rgb.toLong()), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    )
}
