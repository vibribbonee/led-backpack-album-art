package dev.vibribbonee.backpackart.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import dev.vibribbonee.backpackart.art.Giphy
import dev.vibribbonee.backpackart.art.GiphyException
import dev.vibribbonee.backpackart.art.GiphyGif
import dev.vibribbonee.backpackart.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Searches GIPHY and hands the chosen GIF on as a file, so it goes through the same editor as a picked one.
 * Nothing is sent to GIPHY until the user has pasted their own key and searched.
 */
@Composable
internal fun GiphySearch(s: Settings, store: SettingsStore, close: () -> Unit, picked: (Uri) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var words by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<GiphyGif>>(emptyList()) }
    var searched by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.giphy_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(close) { Text(tr(R.string.close)) }
            }
            if (s.giphyKey.isBlank()) { KeySetup(store); return@Column }

            fun search(offset: Int) {
                if (words.isBlank() || busy) return
                busy = true; problem = null
                scope.launch {
                    try {
                        val found = withContext(Dispatchers.IO) { Giphy.search(s.giphyKey, words, offset) }
                        results = if (offset == 0) found else results + found
                        more = found.size == Giphy.PAGE
                        searched = words
                    } catch (e: GiphyException) {
                        problem = if (e.keyProblem) tr(R.string.giphy_key_refused) else e.message
                    } catch (e: IOException) {
                        problem = tr(R.string.giphy_unreachable)
                    } catch (e: org.json.JSONException) {
                        problem = tr(R.string.giphy_unreachable)
                    } finally { busy = false }
                }
            }

            OutlinedTextField(
                words, { words = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(tr(R.string.giphy_search_words)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search(0) }),
                trailingIcon = { TextButton({ search(0) }, enabled = words.isNotBlank() && !busy) { Text(tr(R.string.giphy_search)) } },
            )
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (searched != null && results.isEmpty() && !busy && problem == null) Hint(tr(R.string.giphy_nothing_found))
            if (results.isNotEmpty()) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (g in results) key(g.id) {
                        Tile(g) {
                            if (busy) return@Tile
                            busy = true; problem = null
                            scope.launch {
                                try {
                                    val file = withContext(Dispatchers.IO) {
                                        File(context.cacheDir, "giphy.gif").apply { writeBytes(Giphy.download(g)) }
                                    }
                                    picked(Uri.fromFile(file))
                                } catch (e: IOException) {
                                    problem = tr(R.string.giphy_unreachable)
                                } finally { busy = false }
                            }
                        }
                    }
                }
                if (more) OutlinedButton({ search(results.size) }, Modifier.fillMaxWidth(), enabled = !busy) { Text(tr(R.string.giphy_more)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.giphy_powered), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                TextButton({ store.update { it.copy(giphyKey = "") }; results = emptyList(); searched = null }) { Text(tr(R.string.giphy_forget_key)) }
            }
        }
    }
}

@Composable
private fun KeySetup(store: SettingsStore) {
    val context = LocalContext.current
    var key by rememberSaveable { mutableStateOf("") }
    Text(tr(R.string.giphy_key_explained))
    OutlinedButton({
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Giphy.KEYS_PAGE))) }
    }, Modifier.fillMaxWidth()) { Text(tr(R.string.giphy_get_key)) }
    OutlinedTextField(key, { key = it.trim().take(64) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr(R.string.giphy_api_key)) })
    Button({ store.update { it.copy(giphyKey = key) } }, Modifier.fillMaxWidth(), enabled = key.length >= 16) { Text(tr(R.string.giphy_use_key)) }
}

/** A still from the result, fetched when it comes into view. */
@Composable
private fun Tile(g: GiphyGif, choose: () -> Unit) {
    val picture by produceState<ImageBitmap?>(null, g.still) {
        value = withContext(Dispatchers.IO) {
            runCatching { Giphy.still(g).let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }.getOrNull()
        }
    }
    Box(
        Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClickLabel = g.title, onClick = choose),
        contentAlignment = Alignment.Center,
    ) {
        picture?.let { Image(it, g.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}
