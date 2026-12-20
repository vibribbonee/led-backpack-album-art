package dev.vibribbonee.backpackart.ui

import android.content.Intent
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import dev.vibribbonee.backpackart.image.Pictures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.art.Found
import dev.vibribbonee.backpackart.art.LoyLibrary
import dev.vibribbonee.backpackart.art.PictureSearch
import dev.vibribbonee.backpackart.art.Results
import dev.vibribbonee.backpackart.art.SearchException
import dev.vibribbonee.backpackart.art.Source
import dev.vibribbonee.backpackart.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.random.Random

/**
 * What was searched and found, kept while the app runs: picking a picture and coming back finds the results as
 * they were, instead of an empty search.
 */
private object Searched {
    var source by mutableStateOf(Source.OPENVERSE)
    var moving by mutableStateOf(true)
    var words by mutableStateOf("")
    var results by mutableStateOf<List<Found>>(emptyList())
    var page by mutableIntStateOf(0)
    var more by mutableStateOf(false)
    var done by mutableStateOf(false)
    var loy: LoyLibrary? = null
    var categories by mutableStateOf<List<LoyLibrary.Category>?>(null)
    var category by mutableStateOf<LoyLibrary.Category?>(null)

    fun reset() { results = emptyList(); page = 0; more = false; done = false }
}

/**
 * Picture and GIF search on free libraries, KLIPY or GIPHY with the user's own key, or LOY's library by category or
 * word. Nothing goes online until the user turns search on. A tap shows the find large and moving; Use passes it on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PictureSearchCard(s: Settings, store: SettingsStore, size: Pair<Int, Int>, close: () -> Unit, picked: (Uri) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val q = Searched
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var looking by remember { mutableStateOf<Found?>(null) }
    // Long-press picks several, to keep them all in the library at once.
    var chosen by remember { mutableStateOf(emptyList<Found>()) }
    var keeping by remember { mutableStateOf(false) }
    val loy = remember(s.loyGuest) {
        s.loyGuest.takeIf { it.isNotEmpty() }?.let { g -> q.loy?.takeIf { q.loy?.guest == g } ?: LoyLibrary(g).also { q.loy = it; q.categories = null; q.category = null } }
    }

    fun run(next: Int, job: () -> Results) {
        if (busy) return
        busy = true; problem = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { job() }
                q.results = if (next == 0) r.found else q.results + r.found
                q.page = next; q.more = r.more; q.done = true
            } catch (e: SearchException) {
                problem = if (e.keyProblem) tr(R.string.search_key_refused) else e.message
            } catch (e: Exception) {
                problem = tr(R.string.search_unreachable)
            } finally { busy = false }
        }
    }
    fun search(next: Int) {
        if (q.words.isBlank()) return
        if (q.source == Source.LOY) { val l = loy ?: return; q.category = null; return run(0) { l.search(q.words) } }
        val key = when (q.source) { Source.KLIPY -> s.klipyKey; Source.GIPHY -> s.giphyKey; else -> "" }
        val source = q.source; val words = q.words; val moving = q.moving
        run(next) { PictureSearch.search(source, words, next, moving, key) }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.search_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(close) { Text(tr(R.string.close)) }
            }
            if (!s.pictureSearch) {
                Hint(tr(R.string.search_explained))
                Button({ store.update { it.copy(pictureSearch = true) } }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_turn_on)) }
                return@Column
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (src in Source.entries) FilterChip(q.source == src, { if (q.source != src) { q.source = src; q.reset(); problem = null } }, { Text(src.title()) })
            }
            val needsKey = q.source == Source.KLIPY && s.klipyKey.isBlank() || q.source == Source.GIPHY && s.giphyKey.isBlank()
            when {
                q.source == Source.KLIPY && needsKey -> KeySetup(R.string.search_klipy_key, "https://partner.klipy.com/") { k -> store.update { it.copy(klipyKey = k) } }
                q.source == Source.GIPHY && needsKey -> KeySetup(R.string.giphy_key_explained, "https://developers.giphy.com/dashboard/") { k -> store.update { it.copy(giphyKey = k) } }
                q.source == Source.LOY && loy == null -> LoyConsent(store)
                else -> {
                    OutlinedTextField(
                        q.words, { q.words = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(tr(R.string.giphy_search_words)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search(0) }),
                        trailingIcon = { TextButton({ search(0) }, enabled = q.words.isNotBlank() && !busy) { Text(tr(R.string.giphy_search)) } },
                    )
                    if (q.source == Source.OPENVERSE || q.source == Source.COMMONS) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(q.moving, { q.moving = true; if (q.done) search(0) }, { Text(tr(R.string.search_moving)) })
                        FilterChip(!q.moving, { q.moving = false; if (q.done) search(0) }, { Text(tr(R.string.search_still)) })
                    }
                    if (q.source == Source.LOY && loy != null) {
                        LaunchedEffect(loy) {
                            if (q.categories == null) try { q.categories = withContext(Dispatchers.IO) { loy.categories() } } catch (e: Exception) { problem = e.message ?: tr(R.string.search_unreachable) }
                        }
                        q.categories?.let { list ->
                            Chips(list, q.category, { it.name }) { c -> q.category = c; q.reset(); run(0) { loy.page(c, 0) } }
                        } ?: if (problem == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else Unit
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (q.done && q.results.isEmpty() && !busy && problem == null) Hint(tr(R.string.giphy_nothing_found))
            if (q.results.isNotEmpty()) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (f in q.results) key(f.id + f.file) {
                        fun pick() { chosen = if (f in chosen) chosen - f else chosen + f }
                        Tile(f, f in chosen, ::pick) { if (chosen.isEmpty()) looking = f else pick() }
                    }
                }
                if (chosen.isNotEmpty()) Button({
                    val these = chosen; keeping = true
                    scope.launch {
                        val pictures = Pictures(size.first, size.second, s.crop, s.scaling, s.autoContrast)
                        val library = dev.vibribbonee.backpackart.Library.get(context)
                        withContext(Dispatchers.IO) { for (f in these) runCatching { pictures.decode(PictureSearch.download(f.file))?.let(library::add) } }
                        chosen = emptyList(); keeping = false
                        android.widget.Toast.makeText(context, tr(R.string.search_kept, these.size), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }, Modifier.fillMaxWidth(), enabled = !keeping) { Text(tr(R.string.search_keep_n, chosen.size)) }
                if (q.more) OutlinedButton({
                    val c = q.category
                    if (q.source == Source.LOY && c != null) loy?.let { l -> run(q.page + 1) { l.page(c, q.page + 1) } } else search(q.page + 1)
                }, Modifier.fillMaxWidth(), enabled = !busy) { Text(tr(R.string.giphy_more)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(q.source.credit(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                when (q.source) {
                    Source.KLIPY -> if (s.klipyKey.isNotBlank()) TextButton({ store.update { it.copy(klipyKey = "") }; q.reset() }) { Text(tr(R.string.giphy_forget_key)) }
                    Source.GIPHY -> if (s.giphyKey.isNotBlank()) TextButton({ store.update { it.copy(giphyKey = "") }; q.reset() }) { Text(tr(R.string.giphy_forget_key)) }
                    Source.LOY -> if (loy != null) TextButton({ store.update { it.copy(loyGuest = "") }; q.reset() }) { Text(tr(R.string.search_loy_stop)) }
                    else -> TextButton({ store.update { it.copy(pictureSearch = false) }; q.reset() }) { Text(tr(R.string.search_turn_off)) }
                }
            }
        }
    }
    looking?.let { f ->
        Preview(f, { looking = null }) { bytes ->
            looking = null
            scope.launch {
                val file = withContext(Dispatchers.IO) { File(context.cacheDir, "found.gif").apply { writeBytes(bytes) } }
                picked(Uri.fromFile(file))
            }
        }
    }
}

/** The find large, moving if it moves, with Use and Back. It is fetched once and the same bytes are used. */
@Composable
private fun Preview(f: Found, back: () -> Unit, use: (ByteArray) -> Unit) = Dialog(back) {
    val bytes by produceState<Result<ByteArray>?>(null, f.file) { value = withContext(Dispatchers.IO) { runCatching { PictureSearch.download(f.file) } } }
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (f.title.isNotBlank()) Text(f.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                when (val b = bytes) {
                    null -> CircularProgressIndicator()
                    else -> b.getOrNull()?.let { Moving(it, Modifier.fillMaxSize()) } ?: Text(tr(R.string.search_unreachable), color = Color.White)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(back, Modifier.weight(1f)) { Text(tr(R.string.back)) }
                Button({ bytes?.getOrNull()?.let(use) }, Modifier.weight(1f), enabled = bytes?.isSuccess == true) { Text(tr(R.string.search_use)) }
            }
        }
    }
}

/** A still from the result, fetched when it comes into view; moving ones play too. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Tile(f: Found, chosen: Boolean, pick: () -> Unit, look: () -> Unit) {
    val bytes by produceState<ByteArray?>(null, f.still) { value = withContext(Dispatchers.IO) { runCatching { PictureSearch.still(f.still) }.getOrNull() } }
    Box(
        Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .border(3.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp))
            .combinedClickable(onClickLabel = f.title, onLongClick = pick, onClick = look),
        contentAlignment = Alignment.Center,
    ) {
        bytes?.let { Moving(it, Modifier.fillMaxSize()) } ?: CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

/** Any picture Android can read, GIFs and animated WebPs playing, drawn to fit and kept sharp when enlarged. */
@Composable
internal fun Moving(bytes: ByteArray, modifier: Modifier) {
    val drawable by produceState<Drawable?>(null, bytes) {
        value = withContext(Dispatchers.Default) { runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE } }.getOrNull() }
    }
    val d = drawable ?: return
    var tick by remember(d) { mutableIntStateOf(0) }
    DisposableEffect(d) {
        d.callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) { tick++ }
            override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {}
            override fun unscheduleDrawable(who: Drawable, what: Runnable) {}
        }
        (d as? Animatable)?.start()
        onDispose { (d as? Animatable)?.stop(); d.callback = null }
    }
    Canvas(modifier) {
        tick // redraw on every frame
        val w = d.intrinsicWidth.coerceAtLeast(1); val h = d.intrinsicHeight.coerceAtLeast(1)
        val scale = minOf(size.width / w, size.height / h)
        val dw = (w * scale).toInt(); val dh = (h * scale).toInt()
        val left = ((size.width - dw) / 2).toInt(); val top = ((size.height - dh) / 2).toInt()
        d.setBounds(left, top, left + dw, top + dh)
        d.isFilterBitmap = w >= 96 // small pixel art stays sharp
        drawIntoCanvas { d.draw(it.nativeCanvas) }
    }
}

private fun Source.title() = tr(when (this) {
    Source.OPENVERSE -> R.string.source_openverse; Source.COMMONS -> R.string.source_commons; Source.KLIPY -> R.string.source_klipy
    Source.GIPHY -> R.string.source_giphy; Source.LOY -> R.string.source_loy
})

private fun Source.credit() = tr(when (this) {
    Source.OPENVERSE -> R.string.credit_openverse; Source.COMMONS -> R.string.credit_commons; Source.KLIPY -> R.string.credit_klipy
    Source.GIPHY -> R.string.giphy_powered; Source.LOY -> R.string.credit_loy
})

@Composable
private fun KeySetup(explained: Int, page: String, use: (String) -> Unit) {
    val context = LocalContext.current
    var key by remember(explained) { mutableStateOf("") }
    Text(tr(explained))
    OutlinedButton({ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) } }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_get_key)) }
    OutlinedTextField(key, { key = it.trim().take(80) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr(R.string.search_api_key)) })
    Button({ use(key) }, Modifier.fillMaxWidth(), enabled = key.length >= 16) { Text(tr(R.string.giphy_use_key)) }
}

/**
 * The one way into LOY's servers, for everything that uses them: their terms, and where the servers are. Accepting
 * makes the guest name that every LOY request goes under; "Stop using LOY" clears it.
 */
@Composable
internal fun LoyConsent(store: SettingsStore) {
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    Hint(tr(R.string.search_loy_explained))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton({ links.openUri(LoyLibrary.TERMS) }) { Text(tr(R.string.loy_terms)) }
        TextButton({ links.openUri(LoyLibrary.PRIVACY) }) { Text(tr(R.string.loy_privacy)) }
    }
    Button({ store.update { it.copy(loyGuest = "bpa" + List(16) { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")) } }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_loy_use)) }
}
