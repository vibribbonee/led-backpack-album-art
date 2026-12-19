package dev.vibribbonee.backpackart.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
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
import java.io.IOException
import kotlin.random.Random

/**
 * Picture and GIF search on free libraries, KLIPY or GIPHY with the user's own key, or LOY's library by category.
 * Nothing goes online until the user turns search on; the chosen picture goes on to the same editor as a picked file.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PictureSearchCard(s: Settings, store: SettingsStore, close: () -> Unit, picked: (Uri) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by rememberSaveable { mutableStateOf(Source.OPENVERSE) }
    var moving by rememberSaveable { mutableStateOf(true) }
    var words by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Found>>(emptyList()) }
    var page by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val loy = remember(s.loyGuest) { s.loyGuest.takeIf { it.isNotEmpty() }?.let(::LoyLibrary) }
    var categories by remember(loy) { mutableStateOf<List<LoyLibrary.Category>?>(null) }
    var category by remember(loy) { mutableStateOf<String?>(null) }

    fun reset() { results = emptyList(); page = 0; more = false; searched = false; problem = null }
    fun run(next: Int, job: () -> Results) {
        if (busy) return
        busy = true; problem = null
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { job() }
                results = if (next == 0) r.found else results + r.found
                page = next; more = r.more; searched = true
            } catch (e: SearchException) {
                problem = if (e.keyProblem) tr(R.string.search_key_refused) else e.message
            } catch (e: Exception) {
                problem = tr(R.string.search_unreachable)
            } finally { busy = false }
        }
    }
    fun search(next: Int) {
        if (words.isBlank()) return
        val key = when (source) { Source.KLIPY -> s.klipyKey; Source.GIPHY -> s.giphyKey; else -> "" }
        run(next) { PictureSearch.search(source, words, next, moving, key) }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.search_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(close) { Text(tr(R.string.close)) }
            }
            if (!s.pictureSearch) {
                Text(tr(R.string.search_explained))
                Button({ store.update { it.copy(pictureSearch = true) } }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_turn_on)) }
                return@Column
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (src in Source.entries) FilterChip(source == src, { if (source != src) { source = src; reset() } }, { Text(src.title()) })
            }
            when {
                source == Source.KLIPY && s.klipyKey.isBlank() -> KeySetup(R.string.search_klipy_key, "https://partner.klipy.com/") { k -> store.update { it.copy(klipyKey = k) } }
                source == Source.GIPHY && s.giphyKey.isBlank() -> KeySetup(R.string.giphy_key_explained, "https://developers.giphy.com/dashboard/") { k -> store.update { it.copy(giphyKey = k) } }
                source == Source.LOY && loy == null -> {
                    Text(tr(R.string.search_loy_explained))
                    Button({ store.update { it.copy(loyGuest = "bpa" + List(16) { "0123456789abcdef"[Random.nextInt(16)] }.joinToString("")) } }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_loy_use)) }
                }
                source == Source.LOY && loy != null -> {
                    LaunchedEffect(loy) {
                        if (categories == null) try { categories = withContext(Dispatchers.IO) { loy.categories() } } catch (e: Exception) { problem = e.message ?: tr(R.string.search_unreachable) }
                    }
                    val list = categories
                    if (list == null && problem == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (list != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in list) FilterChip(category == c.tag, { category = c.tag; reset(); run(0) { loy.page(c.tag, 0) } }, { Text(c.name) })
                    }
                }
                else -> {
                    OutlinedTextField(
                        words, { words = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(tr(R.string.giphy_search_words)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { search(0) }),
                        trailingIcon = { TextButton({ search(0) }, enabled = words.isNotBlank() && !busy) { Text(tr(R.string.giphy_search)) } },
                    )
                    if (source == Source.OPENVERSE || source == Source.COMMONS) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(moving, { moving = true; if (searched) search(0) }, { Text(tr(R.string.search_moving)) })
                        FilterChip(!moving, { moving = false; if (searched) search(0) }, { Text(tr(R.string.search_still)) })
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (searched && results.isEmpty() && !busy && problem == null) Hint(tr(R.string.giphy_nothing_found))
            if (results.isNotEmpty()) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (f in results) key(f.id + f.file) {
                        Tile(f) {
                            if (busy) return@Tile
                            busy = true; problem = null
                            scope.launch {
                                try {
                                    val file = withContext(Dispatchers.IO) { File(context.cacheDir, "found.gif").apply { writeBytes(PictureSearch.download(f.file)) } }
                                    picked(Uri.fromFile(file))
                                } catch (e: IOException) { problem = tr(R.string.search_unreachable) } finally { busy = false }
                            }
                        }
                    }
                }
                if (more) OutlinedButton({
                    if (source == Source.LOY) category?.let { c -> loy?.let { l -> run(page + 1) { l.page(c, page + 1) } } } else search(page + 1)
                }, Modifier.fillMaxWidth(), enabled = !busy) { Text(tr(R.string.giphy_more)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(source.credit(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                when (source) {
                    Source.KLIPY -> if (s.klipyKey.isNotBlank()) TextButton({ store.update { it.copy(klipyKey = "") }; reset() }) { Text(tr(R.string.giphy_forget_key)) }
                    Source.GIPHY -> if (s.giphyKey.isNotBlank()) TextButton({ store.update { it.copy(giphyKey = "") }; reset() }) { Text(tr(R.string.giphy_forget_key)) }
                    Source.LOY -> if (loy != null) TextButton({ store.update { it.copy(loyGuest = "") }; reset() }) { Text(tr(R.string.search_loy_stop)) }
                    else -> TextButton({ store.update { it.copy(pictureSearch = false) }; reset() }) { Text(tr(R.string.search_turn_off)) }
                }
            }
        }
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
    var key by rememberSaveable(explained) { mutableStateOf("") }
    Text(tr(explained))
    OutlinedButton({ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) } }, Modifier.fillMaxWidth()) { Text(tr(R.string.search_get_key)) }
    OutlinedTextField(key, { key = it.trim().take(80) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr(R.string.search_api_key)) })
    Button({ use(key) }, Modifier.fillMaxWidth(), enabled = key.length >= 16) { Text(tr(R.string.giphy_use_key)) }
}

/** A still of the result, fetched when it comes into view. */
@Composable
private fun Tile(f: Found, choose: () -> Unit) {
    val picture by produceState<ImageBitmap?>(null, f.still) {
        value = withContext(Dispatchers.IO) {
            runCatching { PictureSearch.still(f.still).let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }.getOrNull()
        }
    }
    Box(
        Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClickLabel = f.title, onClick = choose),
        contentAlignment = Alignment.Center,
    ) {
        picture?.let { Image(it, f.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}
