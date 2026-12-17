package dev.vibribbonee.backpackart.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.OwnCover
import dev.vibribbonee.backpackart.OwnCoverStore
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.Track
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.image.Scaling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How covers are drawn. Changes show in the preview only until applied, as each one makes the backpack load its picture again. */
@Composable
internal fun PictureLook(saved: Settings, status: Status, track: Track?, store: SettingsStore) {
    fun look(of: Settings) = Look(of.crop, of.scaling, of.autoContrast, of.gamma)
    var draft by remember { mutableStateOf(look(saved)) }
    val s = draft.on(saved)
    val changed = draft != look(saved)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        LookPreview(s, s.gamma, status, track)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ store.update { draft.on(it) } }, Modifier.weight(1f), enabled = changed) { Text(if (changed) "Apply" else "Applied") }
            if (changed) OutlinedButton({ draft = look(saved) }) { Text("Undo") }
        }
        Toggle("Fill the panel", "Cuts off the edges of covers that are not square", s.crop) { draft = draft.copy(crop = it) }
        Column {
            Text("Picture style")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Scaling.entries.forEachIndexed { i, style ->
                    SegmentedButton(s.scaling == style, { draft = draft.copy(scaling = style) }, SegmentedButtonDefaults.itemShape(i, Scaling.entries.size)) {
                        Text(when (style) { Scaling.SMOOTH -> "Smooth"; Scaling.SHARP -> "Sharp"; Scaling.PIXEL -> "Pixel" })
                    }
                }
            }
            Text(
                when (s.scaling) {
                    Scaling.SMOOTH -> "Soft and even. Good for photos."
                    Scaling.SHARP -> "Crisper edges, faces and text."
                    Scaling.PIXEL -> "Keeps hard edges. Best for pixel art."
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Toggle("Auto contrast", "Brightens dull covers so they stand out more", s.autoContrast) { draft = draft.copy(autoContrast = it) }
        Column {
            Text("Contrast")
            Slider(s.gamma, { draft = draft.copy(gamma = it) }, valueRange = 1f..2.6f)
            Text("Higher makes colours deeper, lower makes them paler.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private data class Look(val crop: Boolean, val scaling: Scaling, val autoContrast: Boolean, val gamma: Float) {
    fun on(s: Settings) = s.copy(crop = crop, scaling = scaling, autoContrast = autoContrast, gamma = gamma)
}

/** Drawn here from the original cover, so it follows every change at once and works without a backpack. */
@Composable
private fun LookPreview(s: Settings, gamma: Float, status: Status, track: Track?) {
    val context = LocalContext.current
    val covers = remember { OwnCoverStore.get(context) }
    val all by covers.flow.collectAsState()
    val own = track?.let { OwnCover.find(all, it) }
    val ready = status.link as? LinkState.Ready
    val (width, height) = (ready?.width ?: 64) to (ready?.height ?: 64)
    val picture by produceState<PanelPicture?>(null, own, track?.art, width, height, s.crop, s.scaling, s.autoContrast) {
        value = withContext(Dispatchers.Default) {
            val pictures = Pictures(width, height, s.crop, s.scaling, s.autoContrast)
            own?.let(covers::read)?.let(pictures::decode) ?: pictures.still(track?.art ?: sample())
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelPreview(remember(picture, gamma) { picture?.asSeen(gamma) }, status.progress, 240.dp)
        Text(
            if (own != null || track?.art != null) "An impression. The real LEDs are brighter." else "A sample. Play a song to see its cover here.",
            Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
    }
}

/** Has what the settings change: soft colours, hard edges, text, and sides that can be cut off. */
private fun sample(): Bitmap {
    val b = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    Canvas(b).apply {
        paint.shader = LinearGradient(0f, 0f, 0f, 480f, intArrayOf(0xFF2B2A6B.toInt(), 0xFFC2477F.toInt(), 0xFFF6A55A.toInt()), null, Shader.TileMode.CLAMP)
        drawPaint(paint); paint.shader = null
        paint.color = 0xFFFFE9A8.toInt(); drawCircle(430f, 190f, 80f, paint)
        paint.color = 0xFF1D3B4F.toInt(); drawPath(Path().apply { moveTo(0f, 480f); lineTo(200f, 230f); lineTo(340f, 400f); lineTo(450f, 310f); lineTo(640f, 480f); close() }, paint)
        paint.color = 0xFFFFFFFF.toInt(); paint.textSize = 130f; paint.typeface = Typeface.DEFAULT_BOLD; drawText("Aa", 110f, 170f, paint)
    }
    return b
}

@Composable
internal fun OnlineCovers(s: Settings, status: Status, store: SettingsStore) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Hint("Covers normally come from your music app. These look further, and are off unless you turn them on.")
        Toggle("Find missing covers online", "Sends the song and artist to Deezer, TheAudioDB and MusicBrainz", s.findMissing) { on -> store.update { it.copy(findMissing = on) } }
        Toggle("Look for animated covers", "Sends the artist and album to Apple Music. Many albums have none. Longer ones are saved in free programs on your backpack", s.findAnimated) { on -> store.update { it.copy(findAnimated = on) } }
        if (s.findAnimated) Toggle("Smoother movement", "More frames per second. Covers take longer to send the first time", s.smoothCovers) { on -> store.update { it.copy(smoothCovers = on) } }
        if (s.findAnimated || s.lastFmKey.isNotEmpty()) {
            var key by remember { mutableStateOf(s.lastFmKey) }
            OutlinedTextField(key, { key = it.trim(); store.update { o -> o.copy(lastFmKey = key) } }, Modifier.fillMaxWidth(),
                label = { Text("Last.fm API key (optional)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                supportingText = { Text("Also looks on Last.fm. Needs a key from a paid Last.fm Pro account") })
            val answer = status.lastFm?.takeIf { it.key == s.lastFmKey }
            when {
                s.lastFmKey.isEmpty() -> Unit
                answer == null -> Connection(Light.WAITING, "Last.fm not checked yet", "The key is tried with the next song.")
                answer.problem == null -> Connection(Light.GOOD, "Last.fm connected", null)
                else -> Connection(Light.BAD, "Last.fm refused the key", "Its reason: ${answer.problem}.")
            }
        }
    }
}
