package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.luminance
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
import dev.vibribbonee.backpackart.image.Chance
import dev.vibribbonee.backpackart.image.ChancePicture
import dev.vibribbonee.backpackart.image.Outcome
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pattern
import dev.vibribbonee.backpackart.image.TextEffect
import dev.vibribbonee.backpackart.image.TextPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

/** Dark, so the letters stand out and the battery lasts. */
private val BACKGROUNDS = listOf(tr(R.string.black) to 0x000000, tr(R.string.red) to 0x400000, tr(R.string.orange) to 0x401800, tr(R.string.green) to 0x003010, tr(R.string.blue) to 0x001048, tr(R.string.pink) to 0x300020)
private val COLOURS get() = listOf(R.string.white, R.string.red, R.string.orange, R.string.yellow, R.string.green, R.string.blue, R.string.purple, R.string.cyan, R.string.pink)
    .mapIndexed { i, r -> tr(r) to dev.vibribbonee.backpackart.play.Colours.PENS[i] }

/** The things in the Make tab, each with an icon and a line about it. */
internal enum class MakeTool(@StringRes private val res: Int, @StringRes private val about: Int) {
    FILE(R.string.picture, R.string.make_picture), TEXT(R.string.text, R.string.make_text), DRAW(R.string.draw, R.string.make_draw),
    LIBRARY(R.string.library, R.string.make_library), LIGHT(R.string.light, R.string.make_light), CLOCK(R.string.clock, R.string.make_clock),
    SIGNS(R.string.signs, R.string.make_signs), SCORE(R.string.scoreboard, R.string.make_score), TIMER(R.string.timer, R.string.make_timer),
    FUN(R.string.chance, R.string.make_chance), QR(R.string.qr_code, R.string.make_qr), SAVED(R.string.saved_on_the_backpack, R.string.make_saved);
    val title get() = tr(res)
    val detail get() = tr(about)
}

/** Everything that can be made and shown, as tiles. Timers run on the backpack itself, so only with one. */
@Composable
internal fun MakeHub(s: Settings, open: (MakeTool) -> Unit) {
    val pinned by BackpackService.pinned.collectAsState()
    BackToCovers()
    // Timers and saved pictures are the backpack's own; an LED panel has neither.
    TileGrid(MakeTool.entries.filter { it != MakeTool.TIMER && it != MakeTool.SAVED || s.backpacks }) { t, m -> HubTile(t.icon, t.title, t.detail, m) { open(t) } }
}

/** A picture another app shared with this one, waiting for Make → Picture to take it. */
internal object Shared { val incoming = kotlinx.coroutines.flow.MutableStateFlow<android.net.Uri?>(null) }

/** Puts something on the backpack right away. It stays until the user goes back to album art. */
@Composable
internal fun ShowNow(s: Settings, status: Status, matrix: Status, store: SettingsStore, tool: MakeTool) {
    val backpack = status.link as? LinkState.Ready
    val ready = backpack ?: matrix.link as? LinkState.Ready // made for the larger one; the panel makes it fit
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (ready == null && tool != MakeTool.TIMER) NotConnected(status, panelToo = true) // the timer says it itself: it needs the backpack
        val size = (ready?.width ?: 64) to (ready?.height ?: 64)
        when (tool) {
            MakeTool.SAVED -> Programs(s, status)
            MakeTool.TEXT -> TextTool(s, status, ready != null, size)
            MakeTool.LIBRARY -> LibraryTool(s, status, ready != null, size)
            MakeTool.LIGHT -> LightTool(s, status, ready != null, size)
            MakeTool.FILE -> FileTool(s, status, ready != null, size, store)
            MakeTool.DRAW -> DrawTool(s, status, ready != null, size)
            MakeTool.CLOCK -> ClockTool(s, status, ready != null, size, store)
            MakeTool.SIGNS -> SignsTool(ready != null, backpack?.carSignals == true)
            MakeTool.SCORE -> ScoreTool(s, ready != null, size)
            MakeTool.TIMER -> TimerTool(status)
            MakeTool.FUN -> ChanceTool(s, status, ready != null, size)
            MakeTool.QR -> QrTool(s, status, ready != null, size)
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
    ShowRow(if (shown) tr(R.string.on_show) else tr(R.string.show_now), canShow && p != null && !shown) { BackpackService.pin(p?.let(Pin::Picture)) }
    SaveRow(p, status, keep)
}

/** Keeping a picture: on the backpack, so it plays without the phone, and in the library. */
@Composable
private fun SaveRow(p: PanelPicture?, status: Status, keep: Boolean = true) = Row(Modifier.fillMaxWidth()) {
    TextButton({ p?.let { BackpackService.perform(Action.SaveProgram(it)) } }, enabled = status.link is LinkState.Ready && p != null && status.progress == null) { Text(tr(R.string.save_on_the_backpack_2)) }
    if (keep) Keep(p)
}

/** Puts [p] in the library. */
@Composable
private fun Keep(p: PanelPicture?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kept by remember(p) { mutableStateOf(false) }
    TextButton({ kept = true; scope.launch(Dispatchers.IO) { p?.let(Library.get(context)::add) } }, enabled = p != null && !kept) { Text(if (kept) tr(R.string.in_the_library) else tr(R.string.add_to_library)) }
}

/** Ready-made pictures: anything the phone has an emoji for, and what the user kept. */
@Composable
private fun LibraryTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    val context = LocalContext.current
    val library = remember { Library.get(context) }
    val files by library.files.collectAsState()
    val favourites by library.favourites.collectAsState()
    var file by rememberSaveable { mutableStateOf<String?>(null) }
    var emoji by rememberSaveable { mutableStateOf(EMOJI[0]) }
    var effect by rememberSaveable { mutableStateOf(TextEffect.STILL) }
    var below by rememberSaveable { mutableStateOf("") }
    // The text below the picture, above it, or over it with the picture dimmed behind.
    var place by rememberSaveable { mutableIntStateOf(0) }
    val over = place == 2
    var ink by rememberSaveable { mutableIntStateOf(0xFFFFFF) }
    val mine = file
    // Several picked with a long press, to save on the backpack in one go.
    var picked by remember { mutableStateOf(listOf<String>()) }
    val p by produceState<PanelPicture?>(null, mine, emoji, effect, size, below, place, ink) {
        delay(150)
        value = withContext(Dispatchers.Default) {
            // With text below, the picture shrinks to the space above it.
            val caption = below.trim()
            if (over && caption.isNotEmpty()) {
                val picture = if (mine != null) library.read(mine, size.first, size.second) else emoji.ifBlank { null }?.let { TextPicture.draw(it.trim(), 0xFFFFFF, effect, size.first, size.second) }
                val letters = TextPicture.draw(caption, ink, if (caption.length > 8) TextEffect.SCROLL else TextEffect.STILL, size.first, size.second)
                return@withContext picture?.let { dev.vibribbonee.backpackart.image.Zones.over(letters, it) }
            }
            val side = if (caption.isEmpty()) size.second else size.second - dev.vibribbonee.backpackart.image.Zones.STRIP
            val w = if (caption.isEmpty()) size.first else minOf(size.first, side)
            val picture = if (mine != null) library.read(mine, w, side)
                else emoji.ifBlank { null }?.let { TextPicture.draw(it.trim(), 0xFFFFFF, effect, w, side) }
            if (caption.isEmpty() || picture == null) picture
            else {
                // A word or two stands still; more scrolls past, so the letters stay readable.
                val strip = TextPicture.draw(caption, ink, if (caption.length > 8) TextEffect.SCROLL else TextEffect.STILL, size.first, dev.vibribbonee.backpackart.image.Zones.STRIP)
                dev.vibribbonee.backpackart.image.Zones.stack(picture, strip, size.first, size.second, above = place == 1)
            }
        }
    }
    Stage(p, s, status, canShow, keep = mine == null)
    if (files.isNotEmpty()) {
        Heading(tr(R.string.yours))
        Tiles(files) { f ->
            val small by produceState<PanelPicture?>(null, f) { value = withContext(Dispatchers.IO) { library.read(f, size.first, size.second) } }
            val on = f in picked
            fun pick() { picked = if (on) picked - f else picked + f }
            Box(Modifier.size(64.dp).border(if (on) 4.dp else 2.dp, if (on) MaterialTheme.colorScheme.tertiary else if (f == mine) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small)
                .combinedClickable(onLongClick = ::pick) { if (picked.isEmpty()) file = f else pick() }.semantics { contentDescription = tr(R.string.your_picture) }) {
                PanelPreview(small, null, 64.dp)
                if (f in favourites) Icon(androidx.compose.material.icons.Icons.Filled.Star, null, Modifier.align(Alignment.TopEnd).padding(2.dp).size(16.dp), tint = Color(0xFFFFC400))
            }
        }
        if (picked.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                val chosen = picked; picked = emptyList()
                BackpackService.perform(Action.SaveAll(chosen.mapNotNull { library.read(it, size.first, size.second) }))
            }, Modifier.weight(1f), enabled = canShow && status.progress == null) { Text(tr(R.string.save_all_in_turn, picked.size)) }
            OutlinedButton({ picked = emptyList() }) { Text(tr(R.string.cancel)) }
        }
        // Several pictures made into one, in a layout you pick: side by side, stacked, strips, or one big.
        val scope = rememberCoroutineScope()
        if (picked.size in 2..4) {
            val layouts = dev.vibribbonee.backpackart.image.Zones.Layout.forCount(picked.size)
            var layout by remember(picked.size) { mutableStateOf(layouts.first()) }
            if (layout !in layouts) layout = layouts.first()
            val combined by produceState<PanelPicture?>(null, picked, layout) {
                value = withContext(Dispatchers.Default) {
                    val cells = dev.vibribbonee.backpackart.image.Zones.cells(picked.size, size.first, size.second, layout)
                    val parts = picked.mapIndexedNotNull { i, f -> library.read(f, cells[i][2], cells[i][3]) }
                    parts.takeIf { it.size == picked.size }?.let { dev.vibribbonee.backpackart.image.Zones.grid(it, size.first, size.second, layout) }
                }
            }
            if (layouts.size > 1) Chips(layouts, layout, { it.title() }) { layout = it }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(72.dp)) { PanelPreview(combined) }
                Button({
                    val made = combined ?: return@Button
                    picked = emptyList()
                    scope.launch { library.add(made); file = library.files.value.firstOrNull { it !in favourites } }
                }, Modifier.weight(1f), enabled = combined != null) { Text(tr(R.string.put_together, picked.size)) }
            }
        }
        if (mine != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val fav = mine in favourites
            FilterChip(fav, { library.favourite(mine, !fav) }, { Text(tr(R.string.favourite)) }, leadingIcon = { Icon(androidx.compose.material.icons.Icons.Filled.Star, null, Modifier.size(18.dp)) })
            TextButton({ library.remove(mine); file = null }) { Text(tr(R.string.remove_this_one_from_the_library)) }
        }
    }
    Heading(tr(R.string.emoji))
    Tiles(EMOJI) { e ->
        Box(Modifier.size(48.dp).border(2.dp, if (mine == null && e == emoji) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small)
            .selectable(mine == null && e == emoji) { emoji = e; file = null }, contentAlignment = Alignment.Center) { Text(e, style = MaterialTheme.typography.headlineSmall) }
    }
    OutlinedTextField(emoji, { emoji = it.take(24); file = null }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.or_type_any_emoji)) }, singleLine = true)
    if (mine == null) Effects(listOf(TextEffect.STILL, TextEffect.PULSE, TextEffect.WAVE, TextEffect.BLINK, TextEffect.SCROLL), effect) { effect = it }
    OutlinedTextField(below, { below = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.text_caption)) }, singleLine = true)
    if (below.isNotBlank()) {
        Choice(listOf(tr(R.string.text_place_below), tr(R.string.text_place_above), tr(R.string.text_place_over)), place, Modifier.fillMaxWidth()) { place = it }
        Colours(ink) { ink = it }
    }
}

internal val EMOJI = "❤️ 💙 💜 🖤 😀 😎 🥰 😂 😭 😴 🤖 👾 👻 💀 🎃 🐱 🐶 🦊 🐸 🐝 🦋 🌈 🌸 🌻 🍀 🌙 ⭐ ⚡ 🔥 ❄️ 🎵 🎧 🎮 🍕 🍓 ☕ 🚀 🚲 👋 👍 ✌️ 🤘 ⚠️ 🛑 ⬅️ ➡️".split(' ')

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Tiles(all: List<T>, tile: @Composable (T) -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { for (t in all) key(t) { tile(t) } }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Effects(all: List<TextEffect>, chosen: TextEffect, choose: (TextEffect) -> Unit) = Chips(all, chosen, { it.title }, choose = choose)

@OptIn(ExperimentalLayoutApi::class)
@Composable
/** One row of choices that scrolls sideways, so long lists don't fill the page. */
internal fun <T> Chips(all: List<T>, chosen: T?, title: (T) -> String, family: ((T) -> androidx.compose.ui.text.font.FontFamily)? = null, choose: (T) -> Unit) =
    ScrollRow { for (e in all) FilterChip(chosen == e, { choose(e) }, { Text(title(e), fontFamily = family?.invoke(e)) }) }

/** A row that scrolls sideways instead of wrapping. */
@Composable
internal fun ScrollRow(gap: androidx.compose.ui.unit.Dp = 8.dp, content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically, content = content)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LightTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    // Backpacks can show light worked out live on the phone; loops are for playing on their own, and for other displays.
    var live by rememberSaveable { mutableStateOf(s.backpacks) }
    if (s.backpacks) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.effects_live))
            Text(tr(if (live) R.string.effects_live_on else R.string.effects_live_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(live, { live = it })
    }
    if (live && s.backpacks) return LiveLight(canShow) { c, set -> Colours(c, choose = set) }
    var pattern by rememberSaveable { mutableStateOf(Pattern.RAINBOW) }
    var colour by rememberSaveable { mutableIntStateOf(0x2070FF) }
    val used = if (pattern.takesColour) colour else 0
    val p by produceState<PanelPicture?>(null, pattern, used, size) { value = withContext(Dispatchers.Default) { pattern.draw(used, size.first, size.second) } }
    Stage(p, s, status, canShow)
    Chips(Pattern.entries, pattern, { it.title }) { pattern = it }
    if (pattern.takesColour) Colours(colour) { colour = it }
    if (pattern == Pattern.BARS) Hint(tr(R.string.it_moves_by_itself_and_does_not_follow_t))
    SlowHint()
}

@Composable
private fun TextTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    var text by rememberSaveable { mutableStateOf("") }
    var colour by rememberSaveable { mutableIntStateOf(0xFFFFFF) }
    var effect by rememberSaveable { mutableStateOf(TextEffect.STILL) }
    var background by rememberSaveable { mutableIntStateOf(0) }
    var font by rememberSaveable { mutableStateOf(dev.vibribbonee.backpackart.image.TextFont.BOLD) }
    var align by rememberSaveable { mutableStateOf(dev.vibribbonee.backpackart.image.TextAlign.CENTRE) }
    var fill by rememberSaveable { mutableStateOf(dev.vibribbonee.backpackart.image.TextFill.ONE) }
    // A light effect behind the letters, as a loop: -1 for none.
    var moving by rememberSaveable { mutableIntStateOf(-1) }
    var sideways by rememberSaveable { mutableStateOf(false) }
    // Letters a fixed number of LEDs tall, or 0 for as large as fits.
    var letters by rememberSaveable { mutableIntStateOf(0) }
    val words by produceState<PanelPicture?>(null, text, colour, effect, size, background, font, align, fill, moving, sideways, letters) {
        delay(150) // not for every letter
        // An empty field shows the example, so the preview is never a black square.
        val say = text.trim().ifEmpty { SAMPLE_TEXT }
        value = withContext(Dispatchers.Default) {
            val flat = TextPicture.fill(
                if (sideways) TextPicture.draw(say, colour, effect, size.second, size.first, font, align, letters.takeIf { it > 0 })
                else TextPicture.draw(say, colour, effect, size.first, size.second, font, align, letters.takeIf { it > 0 }), fill)
            val letters = if (sideways) TextPicture.turn(flat) else flat
            val e = dev.vibribbonee.backpackart.play.Effect.entries.getOrNull(moving)
            if (e == null) TextPicture.behind(letters, background)
            else dev.vibribbonee.backpackart.image.Zones.over(letters, PanelPicture(64, 64, dev.vibribbonee.backpackart.play.EffectLoop.record({ r, t -> e.make(r, 0x2070FF, t) }, kotlin.random.Random(1))))
        }
    }
    // As on every Make page: what it looks like, what you type, the button, then the choices.
    PanelPreview(remember(words, s.gamma) { words?.asSeen(s.gamma) }, status.progress, 240.dp)
    OutlinedTextField(text, { text = it.take(100) }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.text)) }, placeholder = { Text(SAMPLE_TEXT) }, singleLine = false)
    val pinned by BackpackService.pinned.collectAsState()
    Buttons(words, status, canShow, (pinned as? Pin.Picture)?.picture === words && words != null, keep = true)
    // Ready-made looks: one tap sets everything below, which can still be changed after.
    Chips(TextLook.entries, null, { it.title }) { l ->
        colour = l.colour; effect = l.effect; font = l.font; fill = l.fill; background = l.background
        moving = if (size == 64 to 64) l.behind?.ordinal ?: -1 else -1
        if (text.isBlank()) text = tr(R.string.text_look_sample)
    }
    if (effect != TextEffect.RAINBOW && fill == dev.vibribbonee.backpackart.image.TextFill.ONE) Colours(colour) { colour = it }
    if (effect != TextEffect.RAINBOW) Chips(dev.vibribbonee.backpackart.image.TextFill.entries, fill, { it.title }) { fill = it }
    Effects(TextEffect.entries, effect) { effect = it }
    Heading(tr(R.string.text_font))
    // Each name in its own letters; the pixel one in plain capitals.
    Chips(dev.vibribbonee.backpackart.image.TextFont.entries, font, { it.title }, { f ->
        if (f == dev.vibribbonee.backpackart.image.TextFont.PIXEL) androidx.compose.ui.text.font.FontFamily.Monospace else androidx.compose.ui.text.font.FontFamily(f.typeface)
    }) { font = it }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val all = dev.vibribbonee.backpackart.image.TextAlign.entries
        if (effect != TextEffect.SCROLL) Choice(all.map { it.title }, all.indexOf(align), Modifier.weight(1f)) { align = all[it] }
        FilterChip(sideways, { sideways = !sideways }, { Text(tr(R.string.text_sideways)) })
    }
    if (effect != TextEffect.SCROLL) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.text_size), Modifier.weight(1f))
        val sizes = listOf(0, 16, 24, 32)
        Choice(sizes.map { if (it == 0) tr(R.string.text_size_fit) else "$it" }, sizes.indexOf(letters).coerceAtLeast(0), Modifier) { letters = sizes[it] }
    }
    if (letters > 0 && effect == TextEffect.STILL && (words?.frames?.size ?: 1) > 1) Hint(tr(R.string.text_pages, words!!.frames.size))
    Heading(tr(R.string.text_background))
    Colours(if (moving < 0) background else null, BACKGROUNDS, camera = false) { background = it; moving = -1 }
    // Moving backgrounds: the light effects that look good behind words.
    val behind = listOf(dev.vibribbonee.backpackart.play.Effect.FIRE, dev.vibribbonee.backpackart.play.Effect.PLASMA, dev.vibribbonee.backpackart.play.Effect.RAIN,
        dev.vibribbonee.backpackart.play.Effect.STARFIELD, dev.vibribbonee.backpackart.play.Effect.RIPPLES, dev.vibribbonee.backpackart.play.Effect.LAVA_LAMP)
    if (size == 64 to 64) Chips(behind, dev.vibribbonee.backpackart.play.Effect.entries.getOrNull(moving), { it.title() }) {
        moving = if (moving == it.ordinal) -1 else it.ordinal
    }
    if (effect != TextEffect.STILL) SlowHint()
}

@Composable
private fun FileTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>, store: SettingsStore) {
    var uri by remember { mutableStateOf<android.net.Uri?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var made by remember { mutableStateOf<Arranged?>(null) }
    var unreadable by remember { mutableStateOf(false) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) { uri = it; made = null; unreadable = false } }
    val incoming by Shared.incoming.collectAsState()
    LaunchedEffect(incoming) { incoming?.let { uri = it; made = null; unreadable = false; searching = false; Shared.incoming.value = null } }
    val file = uri
    // The camera app takes it; a small picture is plenty for 64 LEDs, and needs no camera permission here.
    val context = LocalContext.current
    val snap = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { b ->
        if (b == null) return@rememberLauncherForActivityResult
        val f = java.io.File(context.cacheDir, "photo.png")
        f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        uri = android.net.Uri.fromFile(f).buildUpon().appendQueryParameter("t", "${System.currentTimeMillis()}").build(); made = null; unreadable = false
    }
    // A short clip from the camera app, kept in the cache; the backpack then plays it by itself.
    var noCamera by remember { mutableStateOf(false) }
    val clipFile = remember { java.io.File(context.cacheDir, "clips/clip.mp4") }
    val clipUri = remember { androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".clips", clipFile.also { it.parentFile?.mkdirs() }) }
    // Some camera apps stop at the time limit without saying OK: what they saved is what counts.
    val record = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { _ ->
        if (clipFile.length() > 0) {
            uri = android.net.Uri.fromFile(clipFile).buildUpon().appendQueryParameter("t", "${System.currentTimeMillis()}").build(); made = null; unreadable = false
        }
    }
    fun recordClip() {
        clipFile.delete()
        val i = android.content.Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE)
            .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, clipUri)
            .putExtra(android.provider.MediaStore.EXTRA_DURATION_LIMIT, CLIP_SECONDS)
            .putExtra(android.provider.MediaStore.EXTRA_VIDEO_QUALITY, 0)
            .addFlags(android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION or android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        noCamera = runCatching { record.launch(i) }.isFailure
    }
    // Where it comes from, first: nothing below works without one.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val first = file == null && !searching
        @Composable fun Source(label: String, go: () -> Unit) =
            if (first) Button(go, Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(label, maxLines = 1) }
            else OutlinedButton(go, Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text(label, maxLines = 1) }
        Source(tr(R.string.source_file)) { open.launch(PICTURE_TYPES) }
        Source(tr(R.string.source_photo)) { noCamera = runCatching { snap.launch(null) }.isFailure }
        Source(tr(R.string.source_clip)) { recordClip() }
        Source(tr(R.string.source_search)) { searching = !searching }
    }
    if (searching) PictureSearchCard(s, store, size, { searching = false }) { found -> uri = found; made = null; unreadable = false; searching = false }
    if (unreadable) Hint(tr(R.string.that_file_could_not_be_read_try_another))
    if (noCamera) Hint(tr(R.string.no_camera_app))
    if (file != null) {
        Arrange(file, size, s, { uri = null; unreadable = true }) { made = it }
        status.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
        val pinned by BackpackService.pinned.collectAsState()
        val p = made?.picture
        Buttons(p, status, canShow, p != null && (pinned as? Pin.Picture)?.picture === p, keep = true)
    }
    val p = made?.picture
    if (p?.animated == true) SlowHint()
}

@Composable private fun SlowHint() = Hint(tr(R.string.moving_pictures_can_take_a_while_to_send))

/** How long a clip from the camera may be; the backpack keeps up to 15 s of video. */
private const val CLIP_SECONDS = 5

/** Frames an animation in Draw may have. */
private const val MAX_FRAMES = 16

@Composable
private fun DrawTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    val (w, h) = size
    // An animation is a few drawings in turn; one drawing is a still.
    var frames by rememberSaveable(size, stateSaver = androidx.compose.runtime.saveable.listSaver<List<IntArray>, IntArray>({ it }, { it })) { mutableStateOf(listOf(IntArray(w * h))) }
    var at by rememberSaveable(size) { mutableIntStateOf(0) }
    var frameMs by rememberSaveable { mutableIntStateOf(200) }
    val px = frames[at.coerceIn(frames.indices)]
    fun set(p: IntArray) { frames = frames.toMutableList().also { it[at.coerceIn(frames.indices)] = p } }
    var undo by remember(size) { mutableStateOf(emptyList<IntArray>()) }
    var colour by rememberSaveable { mutableIntStateOf(0xFFFFFF) }
    var erase by rememberSaveable { mutableStateOf(false) }
    var brush by rememberSaveable { mutableIntStateOf(2) }
    var mode by rememberSaveable { mutableStateOf(DrawMode.PEN) }
    var acrossX by rememberSaveable { mutableStateOf(false) }
    var acrossY by rememberSaveable { mutableStateOf(false) }
    val picture = remember(frames, frameMs) { PanelPicture(w, h, frames.map { GifEncoder.Frame(it, if (frames.size > 1) frameMs else 0) }) }
    val pinned by BackpackService.pinned.collectAsState()
    var mine by remember { mutableStateOf<Pin?>(null) }
    // Once it is on the backpack, every stroke goes there too.
    LaunchedEffect(picture) { if (mine != null && pinned === mine) BackpackService.pin(Pin.Picture(picture).also { mine = it }) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun change(to: IntArray) { undo = (undo + px).takeLast(30); set(to); haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick) }

    DrawPad(px, w, h, if (erase) 0 else colour, brush, mode, acrossX, acrossY, picked = { if (it != 0) colour = it; erase = it == 0; mode = DrawMode.PEN }) { change(it) }
    // Five icons fit one row on any phone; their names are read out and shown on a long press.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        DrawAction(ToolSymbols.UNDO, tr(R.string.undo), undo.isNotEmpty()) { set(undo.last()); undo = undo.dropLast(1) }
        DrawAction(ToolSymbols.CLEAR, tr(R.string.clear), px.any { it != 0 }) { change(IntArray(w * h)) }
        DrawAction(ToolSymbols.FILL, tr(R.string.fill_behind)) { change(IntArray(w * h) { if (px[it] == 0) colour else px[it] }) }
        DrawAction(ToolSymbols.FLIP, tr(R.string.flip_across)) { change(flipped(px, w, h, true)) }
        DrawAction(ToolSymbols.FLIP, tr(R.string.flip_down), turn = 90f) { change(flipped(px, w, h, false)) }
    }
    // The pen next to the canvas; the button after it, the rarer choices last.
    Colours(if (erase) null else colour) { colour = it; erase = false }
    ScrollRow {
        for (n in listOf(1, 2, 4, 8)) FilterChip(brush == n, { brush = n }, { Text("$n") }, Modifier.semantics { contentDescription = tr(R.string.brush_of_leds, n) })
        FilterChip(erase, { erase = !erase }, { Text(tr(R.string.eraser)) })
    }
    val shown = mine != null && pinned === mine
    ShowRow(if (shown) tr(R.string.follows_your_drawing) else tr(R.string.show_now), canShow && !shown) { BackpackService.pin(Pin.Picture(picture).also { mine = it }) }
    SaveRow(picture, status)
    ScrollRow {
        FilterChip(mode == DrawMode.BOX, { mode = if (mode == DrawMode.BOX) DrawMode.PEN else DrawMode.BOX }, { Text(tr(R.string.draw_box)) })
        FilterChip(mode == DrawMode.PICK, { mode = if (mode == DrawMode.PICK) DrawMode.PEN else DrawMode.PICK }, { Text(tr(R.string.draw_pick)) })
        FilterChip(acrossX, { acrossX = !acrossX }, { Text(tr(R.string.draw_mirror_x)) })
        FilterChip(acrossY, { acrossY = !acrossY }, { Text(tr(R.string.draw_mirror_y)) })
    }
    // Frames: tap one to draw on it, + adds a copy of this one after it.
    Heading(tr(R.string.draw_frames))
    ScrollRow {
        frames.forEachIndexed { i, f ->
            val small = remember(f) { PanelPicture(w, h, listOf(GifEncoder.Frame(f, 0))) }
            Box(Modifier.border(2.dp, if (i == at) MaterialTheme.colorScheme.primary else Color.Transparent, MaterialTheme.shapes.small)
                .selectable(i == at) { at = i; undo = emptyList() }.semantics { contentDescription = tr(R.string.draw_frame_n, i + 1) }) { PanelPreview(small, null, 44.dp) }
        }
        if (frames.size < MAX_FRAMES) OutlinedButton({ frames = frames.toMutableList().also { it.add(at + 1, px.copyOf()) }; at += 1; undo = emptyList() }) { Text("+") }
        if (frames.size > 1) OutlinedButton({ frames = frames.toMutableList().also { it.removeAt(at) }; at = at.coerceAtMost(frames.size - 1); undo = emptyList() }) { Text(tr(R.string.draw_frame_delete)) }
    }
    val speeds = listOf(400, 200, 100)
    if (frames.size > 1) Choice(listOf(tr(R.string.speed_slow), tr(R.string.speed_normal), tr(R.string.speed_fast)), speeds.indexOf(frameMs)) { frameMs = speeds[it] }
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
    ShowRow(if (pinned == Pin.Clock) tr(R.string.on_show) else tr(R.string.show_now), canShow && pinned != Pin.Clock) { BackpackService.pin(Pin.Clock) }
    ClockLook(s, store)
}

@Composable
internal fun ClockLook(s: Settings, store: SettingsStore) {
    Colours(s.clockColour) { c -> store.update { it.copy(clockColour = c) } }
    Toggle(tr(R.string.show_the_date), null, s.clockDate) { on -> store.update { it.copy(clockDate = on) } }
    Hint(tr(R.string.your_phone_sends_the_time_every_minute_w))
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
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun tap() = haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
    if (on is Pin.Countdown || on is Pin.Stopwatch) {
        Text(if (on is Pin.Countdown) text(on.end - now + 999) else text(now - (on as Pin.Stopwatch).start), style = MaterialTheme.typography.displayMedium)
        Hint(tr(R.string.the_backpack_counts_by_itself_a_lost_con))
    }
    BackToCovers()
    if (!ready) NotConnected(status)
    Heading(tr(R.string.countdown))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, value, set) in listOf(Triple(tr(R.string.minutes), minutes) { v: String -> minutes = v }, Triple(tr(R.string.seconds), seconds) { v: String -> seconds = v }))
            OutlinedTextField(value, { v -> set(v.filter { it in '0'..'9' }.take(if (label == tr(R.string.minutes)) 4 else 2)) }, Modifier.weight(1f), label = { Text(label) }, singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
    }
    Button({ tap(); BackpackService.pin(Pin.Countdown(System.currentTimeMillis() + total * 1000L)) }, Modifier.fillMaxWidth(), enabled = ready && total in 1..359_999) { Text(tr(R.string.start_countdown)) }
    Heading(tr(R.string.stopwatch))
    Button({ tap(); BackpackService.pin(Pin.Stopwatch(System.currentTimeMillis())) }, Modifier.fillMaxWidth(), enabled = ready) { Text(if (on is Pin.Stopwatch) tr(R.string.start_over) else tr(R.string.start_stopwatch)) }
}

/** Bike signs: turn arrows, hazards and a brake light held down, live from the phone. */
@Composable
private fun SignsTool(canShow: Boolean, carSignals: Boolean) {
    val pinned by BackpackService.pinned.collectAsState()
    val on = (pinned as? Pin.Live)?.game == dev.vibribbonee.backpackart.play.LiveGames.SIGNS
    KeepScreenOn(on)
    if (!on) {
        Hint(tr(R.string.signs_hint))
        Button({ BackpackService.pin(Pin.Live(dev.vibribbonee.backpackart.play.LiveGames.SIGNS, dev.vibribbonee.backpackart.play.Setup(intro = false), System.currentTimeMillis())) }, Modifier.fillMaxWidth(), enabled = canShow) { Text(tr(R.string.signs_start)) }
        // This backpack has a wire input for a vehicle's lights: it plays fixed programs by itself, so put ours there.
        if (carSignals) OutlinedButton({
            for ((i, slot) in dev.vibribbonee.backpackart.protocol.Packets.SIGNALS.withIndex()) {
                val sign = listOf(dev.vibribbonee.backpackart.play.Signs.LEFT, dev.vibribbonee.backpackart.play.Signs.RIGHT, -1, dev.vibribbonee.backpackart.play.Signs.HAZARD, dev.vibribbonee.backpackart.play.Signs.REVERSE)[i]
                val frames = dev.vibribbonee.backpackart.play.Signs.loop(maxOf(sign, 0), brake = sign < 0)
                BackpackService.perform(Action.SaveProgramAt(PanelPicture(64, 64, frames), slot))
            }
        }, Modifier.fillMaxWidth()) { Text(tr(R.string.signs_to_wires)) }
        return
    }
    val feedback by BackpackService.liveFeedback.collectAsState()
    val sign = feedback.firstOrNull()?.score ?: 0
    val amber = Color(0xFFFF9000); val off = Color(0xFF3A3A48)
    fun send(n: Int) = BackpackService.play(dev.vibribbonee.backpackart.play.Input.Button(0, n))
    Column(Modifier.fillMaxWidth().height(420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pad(Modifier.weight(1f).fillMaxHeight(), if (sign == 1) amber else off, "◀") { send(1) }
            Pad(Modifier.weight(1f).fillMaxHeight(), if (sign == 2) amber else off, "▶") { send(2) }
        }
        BrakePad(Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pad(Modifier.weight(1f).fillMaxHeight(), if (sign == 3) amber else off, "⚠") { send(3) }
            Pad(Modifier.weight(1f).fillMaxHeight(), if (sign == 4) Color(0xFFE0E0E0) else off, "R") { send(4) }
        }
    }
    RideCard()
    BackToCovers(on = true)
}

/** Ride mode: speed, distance and time from the phone's location, and the speed on the backpack if wanted. Location only while on. */
@android.annotation.SuppressLint("MissingPermission")
@Composable
private fun RideCard() {
    val context = LocalContext.current
    var riding by rememberSaveable { mutableStateOf(false) }
    var onBag by rememberSaveable { mutableStateOf(false) }
    val miles = remember { dev.vibribbonee.backpackart.play.Ride.miles(java.util.Locale.getDefault().country) }
    var ride by remember { mutableStateOf<dev.vibribbonee.backpackart.play.Ride?>(null) }
    var tick by remember { mutableIntStateOf(0) } // redraws as fixes come
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { riding = it }
    fun allowed() = context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
    Toggle(tr(R.string.ride), null, riding) { on -> if (!on) riding = false else if (allowed()) riding = true else ask.launch(android.Manifest.permission.ACCESS_FINE_LOCATION) }
    if (riding) {
        DisposableEffect(Unit) {
            val r = dev.vibribbonee.backpackart.play.Ride(System.currentTimeMillis()).also { ride = it }
            val lm = context.getSystemService(android.location.LocationManager::class.java)
            val listener = android.location.LocationListener { l ->
                r.add(dev.vibribbonee.backpackart.play.Ride.Fix(l.latitude, l.longitude, l.time, if (l.hasAccuracy()) l.accuracy else 99f, if (l.hasSpeed()) l.speed else null)); tick++
            }
            runCatching { lm.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 1000L, 0f, listener, android.os.Looper.getMainLooper()) }
            onDispose { lm.removeUpdates(listener); BackpackService.play(dev.vibribbonee.backpackart.play.Input.Button(0, dev.vibribbonee.backpackart.play.Signs.SPEED_OFF)) }
        }
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
        val r = ride
        val v = r?.let { dev.vibribbonee.backpackart.play.Ride.shown(it.speed, miles) } ?: 0
        LaunchedEffect(v, onBag, tick) {
            BackpackService.play(dev.vibribbonee.backpackart.play.Input.Button(0, if (onBag) dev.vibribbonee.backpackart.play.Signs.SPEED + v else dev.vibribbonee.backpackart.play.Signs.SPEED_OFF))
        }
        val sec = r?.seconds(now) ?: 0
        val dist = (r?.metres ?: 0.0) / if (miles) 1609.34 else 1000.0
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RideFigure("$v", if (miles) "mph" else "km/h")
            RideFigure("%.1f".format(dist), if (miles) "mi" else "km")
            RideFigure("%d:%02d".format(sec / 60, sec % 60), tr(R.string.ride_time))
        }
        Toggle(tr(R.string.ride_speed_on_bag), null, onBag) { onBag = it }
    }
}

@Composable
private fun RideFigure(value: String, unit: String) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.headlineMedium)
    Text(unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Red while held: the brake light. */
@Composable
private fun BrakePad(modifier: Modifier) {
    var down by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)).background(if (down) Color(0xFFFF2020) else Color(0xFF5A1A1A))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(); down = true; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    BackpackService.play(dev.vibribbonee.backpackart.play.Input.Down(0))
                    waitForUpOrCancellation(); down = false; BackpackService.play(dev.vibribbonee.backpackart.play.Input.Up(0))
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text(tr(R.string.signs_brake), color = Color.White, style = MaterialTheme.typography.headlineMedium) }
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
    ShowRow(if (shown) tr(R.string.follows_the_score) else tr(R.string.show_now), canShow && !shown) { BackpackService.pin(Pin.Picture(picture).also { mine = it }) }
    Side(tr(R.string.left), left, leftRgb, { left = it }) { leftRgb = it }
    Side(tr(R.string.right), right, rightRgb, { right = it }) { rightRgb = it }
    OutlinedButton({ left = 0; right = 0 }, enabled = left + right > 0) { Text(tr(R.string.start_over)) }
}

@Composable
private fun Side(name: String, score: Int, rgb: Int, set0: (Int) -> Unit, colour: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val set = { v: Int -> haptic.performHapticFeedback(if (v > score) androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm else androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick); set0(v) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        FilledTonalButton({ set(score - 1) }, enabled = score > 0, modifier = Modifier.semantics { contentDescription = tr(R.string.minus_one, name) }) { Text("−") }
        Text("$score", style = MaterialTheme.typography.headlineMedium)
        FilledTonalButton({ set(score + 1) }, enabled = score < 999, modifier = Modifier.semantics { contentDescription = tr(R.string.plus_one, name) }) { Text("+") }
    }
    Colours(rgb, choose = colour)
}

@Composable
internal fun Colours(chosen: Int?, all: List<Pair<String, Int>> = COLOURS, camera: Boolean = true, choose: (Int) -> Unit) {
    // The last one takes a quick photo and uses the colour in its middle, made as bright as an LED goes.
    val snap = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { b -> b?.let { choose(dev.vibribbonee.backpackart.image.Rgb.vivid(middleColour(it))) } }
    var noCamera by remember { mutableStateOf(false) }
    val own = camera && chosen != null && all.none { it.second == chosen }
    // Each swatch shares the width, so any phone fits the row without wrapping.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        for ((name, rgb) in all) Swatch(rgb, rgb == chosen, name) { choose(rgb) }
        if (camera) Swatch(if (own) chosen else null, own, tr(R.string.colour_from_camera), camera = true) { noCamera = runCatching { snap.launch(null) }.isFailure }
    }
    if (noCamera) Hint(tr(R.string.no_camera_app))
}

/** One colour to pick; the [camera] one shows its icon over the colour it took, or over grey before. */
@Composable
private fun RowScope.Swatch(rgb: Int?, chosen: Boolean, name: String, camera: Boolean = false, pick: () -> Unit) = Box(
    Modifier.weight(1f, fill = false).sizeIn(maxWidth = 40.dp, maxHeight = 40.dp).aspectRatio(1f).clip(CircleShape)
        .border(3.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
        .selectable(chosen, onClick = pick).semantics { contentDescription = name }.padding(5.dp)
        .background(if (rgb != null) Color(0xFF000000 or rgb.toLong()) else MaterialTheme.colorScheme.surfaceVariant, CircleShape)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    contentAlignment = Alignment.Center,
) {
    if (camera) Icon(ToolSymbols.CAMERA, null, Modifier.fillMaxSize(0.6f),
        tint = when { rgb == null -> MaterialTheme.colorScheme.onSurfaceVariant; Color(0xFF000000 or rgb.toLong()).luminance() > 0.5f -> Color.Black; else -> Color.White })
}

/** A QR code on the backpack: a link or any text, or a Wi-Fi login people can scan to join. */
@Composable
private fun QrTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    var wifi by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    var network by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val content = if (wifi) network.takeIf { it.isNotBlank() }?.let { dev.vibribbonee.backpackart.image.QrText.wifi(it, password) } else text.trim().takeIf { it.isNotEmpty() }
    val picture = remember(content, size) { content?.let { dev.vibribbonee.backpackart.image.QrPicture.draw(it, size.first, size.second) } }
    Stage(picture, s, status, canShow)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!wifi, { wifi = false }, { Text(tr(R.string.qr_link_or_text)) })
        FilterChip(wifi, { wifi = true }, { Text(tr(R.string.qr_wifi)) })
    }
    if (wifi) {
        OutlinedTextField(network, { network = it.take(32) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr(R.string.qr_network)) })
        OutlinedTextField(password, { password = it.take(63) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr(R.string.qr_wifi_password)) },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
    } else OutlinedTextField(text, { text = it.take(120) }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.qr_text)) })
    if (content != null && picture == null) Hint(tr(R.string.qr_too_long))
    else Hint(tr(R.string.qr_hint))
}

@Composable
private fun ChanceTool(s: Settings, status: Status, canShow: Boolean, size: Pair<Int, Int>) {
    var kind by rememberSaveable { mutableStateOf(Chance.BALL) }
    var last by remember { mutableStateOf<Outcome?>(null) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    PanelPreview(remember(last, s.gamma) { last?.picture?.asSeen(s.gamma) }, status.progress, 240.dp)
    Choice(Chance.entries.map { it.title() }, kind.ordinal) { kind = Chance.entries[it]; last = null }
    if (kind == Chance.BALL) Hint(tr(R.string.chance_ball_hint))
    var choices by rememberSaveable { mutableStateOf("") }
    if (kind == Chance.WHEEL) OutlinedTextField(choices, { choices = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.chance_choices)) }, placeholder = { Text("1, 2, 3, 4, 5, 6") })
    Button({
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        val o = ChancePicture.roll(kind, kotlin.random.Random.Default, size.first, size.second, choices.split(',', '\n'))
        last = o
        if (canShow) BackpackService.pin(Pin.Picture(o.picture))
    }, Modifier.fillMaxWidth().height(64.dp)) { Text(tr(when (kind) { Chance.BALL -> R.string.chance_ask; Chance.COIN -> R.string.chance_flip; Chance.DIE -> R.string.chance_roll; Chance.SLOTS -> R.string.chance_pull; Chance.WHEEL -> R.string.chance_spin }), style = MaterialTheme.typography.titleLarge) }
    last?.let { Text(if (kind == Chance.DIE) tr(R.string.chance_rolled, it.answer) else it.answer.lowercase().replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.headlineSmall) }
    val pinned by BackpackService.pinned.collectAsState()
    BackToCovers()
}

private fun Chance.title() = tr(when (this) { Chance.BALL -> R.string.chance_ball; Chance.COIN -> R.string.chance_coin; Chance.DIE -> R.string.chance_die; Chance.SLOTS -> R.string.chance_slots; Chance.WHEEL -> R.string.chance_wheel })

/** Ready-made text looks, like LOY PLAY's text animations: a colour, a movement, a font and what is behind. */
private enum class TextLook(
    @androidx.annotation.StringRes private val res: Int, val colour: Int, val effect: TextEffect,
    val font: dev.vibribbonee.backpackart.image.TextFont, val fill: dev.vibribbonee.backpackart.image.TextFill = dev.vibribbonee.backpackart.image.TextFill.ONE,
    val background: Int = 0, val behind: dev.vibribbonee.backpackart.play.Effect? = null,
) {
    NEON(R.string.look_neon, 0xFF40B0, TextEffect.PULSE, dev.vibribbonee.backpackart.image.TextFont.NARROW),
    TICKER(R.string.look_ticker, 0xFFE000, TextEffect.SCROLL, dev.vibribbonee.backpackart.image.TextFont.PIXEL),
    ALERT(R.string.look_alert, 0xFF2020, TextEffect.BLINK, dev.vibribbonee.backpackart.image.TextFont.BLACK),
    PARTY(R.string.look_party, 0xFFFFFF, TextEffect.WAVE, dev.vibribbonee.backpackart.image.TextFont.BOLD, behind = dev.vibribbonee.backpackart.play.Effect.PLASMA),
    TYPEWRITER(R.string.look_typewriter, 0x20E040, TextEffect.TYPE, dev.vibribbonee.backpackart.image.TextFont.MONO),
    COSY(R.string.look_cosy, 0xFF8000, TextEffect.RISE, dev.vibribbonee.backpackart.image.TextFont.SCRIPT, behind = dev.vibribbonee.backpackart.play.Effect.FIRE),
    WINTER(R.string.look_winter, 0xFFFFFF, TextEffect.SNOW, dev.vibribbonee.backpackart.image.TextFont.SERIF, background = 0x001048),
    ;
    val title get() = tr(res)
}

/** One of the drawing actions: an icon, its name under a long press. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawAction(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, enabled: Boolean = true, turn: Float = 0f, act: () -> Unit) =
    TooltipBox(TooltipDefaults.rememberPlainTooltipPositionProvider(), { PlainTooltip { Text(name) } }, rememberTooltipState()) {
        OutlinedIconButton(act, enabled = enabled) { Icon(icon, name, Modifier.rotate(turn)) }
    }

/** What the Text page shows before you type. */
private const val SAMPLE_TEXT = "Hello"
