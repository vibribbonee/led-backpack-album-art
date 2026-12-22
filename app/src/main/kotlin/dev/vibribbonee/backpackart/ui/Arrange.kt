package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.ProgramStore
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.image.Clip
import dev.vibribbonee.backpackart.image.Media
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.image.Placement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.ln
import kotlin.math.exp

/** @param touched whether the user changed anything, as otherwise the original file is better to keep */
internal class Arranged(val picture: PanelPicture, val touched: Boolean, private val original: ByteArray?) {
    fun file(): ByteArray = if (touched || original == null) ProgramStore.file(picture) else original
}

/**
 * Lets the user move, zoom and turn a picture, and choose the part of a GIF or video. [done] gets the result after
 * every change, and null while it is being made. @param failed called when the file cannot be read
 */
@Composable
internal fun Arrange(uri: Uri, size: Pair<Int, Int>, s: Settings, failed: () -> Unit, done: (Arranged?) -> Unit) {
    val context = LocalContext.current
    val report by rememberUpdatedState(done)
    val fail by rememberUpdatedState(failed)
    val (w, h) = size
    val pictures = remember(size, s.scaling, s.autoContrast) { Pictures(w, h, s.crop, s.scaling, s.autoContrast) }
    var media by remember(uri) { mutableStateOf<Media?>(null) }
    var look by remember(uri) { mutableStateOf<Bitmap?>(null) } // the frame shown while something changes
    var clip by remember(uri) { mutableStateOf<Clip?>(null) }
    var place by remember(uri, size) { mutableStateOf<Placement?>(null) }
    var start by remember(uri) { mutableLongStateOf(0) }
    var long by remember(uri) { mutableLongStateOf(Pictures.LONGEST_MS) }
    var touched by remember(uri) { mutableStateOf(false) }
    var shown by remember(uri) { mutableStateOf<PanelPicture?>(null) }
    var shades by remember(uri) { mutableStateOf(dev.vibribbonee.backpackart.image.Shades.ALL) }

    LaunchedEffect(uri) {
        val m = withContext(Dispatchers.IO) { Media.open(context.contentResolver, uri) }
        if (m == null) fail() else { long = minOf(m.length, Pictures.LONGEST_MS); media = m }
    }
    val m = media
    LaunchedEffect(m, start, long) {
        if (m == null) return@LaunchedEffect
        report(null); clip = null
        look = withContext(Dispatchers.IO) { m.at(start) } ?: return@LaunchedEffect fail()
        delay(400) // the slider may still be moving
        clip = withContext(Dispatchers.IO) { m.part(start, long, Pictures.step(long)) } ?: return@LaunchedEffect fail()
    }
    val b = look
    val sizes = b?.let { Placement.Sizes(it.width, it.height, w, h) }
    LaunchedEffect(sizes) { if (sizes != null) place = (place ?: Placement.start(s.crop, sizes)).within(sizes) }
    LaunchedEffect(b, clip, place, pictures, shades) {
        val p = place ?: return@LaunchedEffect
        if (b == null) return@LaunchedEffect
        report(null)
        shown = withContext(Dispatchers.Default) { shades.apply(pictures.arrange(Clip(listOf(b), listOf(0)), p)) }
        val c = clip ?: return@LaunchedEffect
        delay(250) // not for every step of a finger
        val all = withContext(Dispatchers.Default) { shades.apply(pictures.arrange(c, p)) }
        shown = all
        report(Arranged(all, touched, m?.file))
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(240.dp).semantics { contentDescription = tr(R.string.drag_to_move_the_picture_pinch_to_zoom) }.pointerInput(sizes) {
                if (sizes == null) return@pointerInput
                detectTransformGestures { _, pan, zoom, _ ->
                    touched = true
                    val led = this.size.width / w.toFloat()
                    place = place?.zoomed(zoom, sizes)?.moved(pan.x / led, pan.y / led, sizes)
                }
            }) { PanelPreview(remember(shown, s.gamma) { shown?.asSeen(s.gamma) }, null, 240.dp) }
        }
        val p = place
        if (p == null || sizes == null || m == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        if (clip == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        Hint(tr(R.string.drag_to_move_pinch_to_zoom))
        val least = p.least(sizes)
        Text(tr(R.string.zoom))
        // Even steps feel even when each multiplies.
        Slider(ln(p.zoom.coerceIn(least, Placement.MOST)), { v -> touched = true; place = p.copy(zoom = exp(v)).within(sizes) }, valueRange = ln(least)..ln(Placement.MOST))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ touched = true; place = p.copy(zoom = 1f, x = 0.5f, y = 0.5f) }) { Text(tr(R.string.fill)) }
            OutlinedButton({ touched = true; place = p.copy(zoom = least, x = 0.5f, y = 0.5f) }) { Text(tr(R.string.whole)) }
            OutlinedButton({ touched = true; place = p.turned(sizes) }) { Text(tr(R.string.turn)) }
        }
        val all = dev.vibribbonee.backpackart.image.Shades.entries
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.shades), Modifier.weight(1f))
            Choice(listOf(tr(R.string.shades_all), tr(R.string.shades_green), tr(R.string.shades_grey)), all.indexOf(shades), Modifier) { touched = true; shades = all[it] }
        }
        if (m.moving && m.length > SHORTEST_MS) {
            fun text(ms: Long) = if (ms >= 60_000) "%d:%04.1f".format(ms / 60_000, ms % 60_000 / 1000f) else "%.1f s".format(ms / 1000f)
            val most = minOf(m.length, Pictures.LONGEST_MS)
            Text(tr(R.string.start_at, text(start)))
            Slider(start.toFloat(), { v -> touched = true; start = (v / 100).toLong() * 100; long = minOf(long, m.length - start) }, valueRange = 0f..(m.length - SHORTEST_MS).toFloat())
            Text(tr(R.string.length, text(long)))
            Slider(long.toFloat(), { v -> touched = true; long = ((v / 100).toLong() * 100).coerceIn(SHORTEST_MS, m.length); start = minOf(start, m.length - long) }, valueRange = SHORTEST_MS.toFloat()..maxOf(most, SHORTEST_MS + 1).toFloat())
            Hint(tr(R.string.it_plays_in_a_loop_at_most_seconds_short, Pictures.LONGEST_MS / 1000))
        }
    }
}

private const val SHORTEST_MS = 500L
