package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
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
            Button({ store.update { draft.on(it) } }, Modifier.weight(1f), enabled = changed) { Text(if (changed) tr(R.string.apply) else tr(R.string.applied)) }
            if (changed) OutlinedButton({ draft = look(saved) }) { Text(tr(R.string.undo)) }
        }
        Toggle(tr(R.string.fill_the_panel), tr(R.string.cuts_off_the_edges_of_covers_that_are_no), s.crop) { draft = draft.copy(crop = it) }
        Column {
            Text(tr(R.string.picture_style))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Scaling.entries.forEachIndexed { i, style ->
                    SegmentedButton(s.scaling == style, { draft = draft.copy(scaling = style) }, SegmentedButtonDefaults.itemShape(i, Scaling.entries.size)) {
                        Text(when (style) { Scaling.SMOOTH -> tr(R.string.smooth); Scaling.SHARP -> tr(R.string.sharp); Scaling.PIXEL -> tr(R.string.pixel) })
                    }
                }
            }
            Text(
                when (s.scaling) {
                    Scaling.SMOOTH -> tr(R.string.soft_and_even_good_for_photos)
                    Scaling.SHARP -> tr(R.string.crisper_edges_faces_and_text)
                    Scaling.PIXEL -> tr(R.string.keeps_hard_edges_best_for_pixel_art)
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Toggle(tr(R.string.auto_contrast), tr(R.string.brightens_dull_covers_so_they_stand_out), s.autoContrast) { draft = draft.copy(autoContrast = it) }
        Column {
            Text(tr(R.string.contrast))
            Slider(s.gamma, { draft = draft.copy(gamma = it) }, valueRange = 1f..2.6f)
            Text(tr(R.string.higher_makes_colours_deeper_lower_makes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            if (own != null || track?.art != null) tr(R.string.an_impression_the_real_leds_are_brighter) else tr(R.string.a_sample_play_a_song_to_see_its_cover_he),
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
        Hint(tr(R.string.covers_normally_come_from_your_music_app))
        Toggle(tr(R.string.find_missing_covers_online), tr(R.string.sends_the_song_and_artist_to_deezer_thea), s.findMissing) { on -> store.update { it.copy(findMissing = on) } }
        Toggle(tr(R.string.look_for_animated_covers), tr(R.string.sends_the_artist_and_album_to_apple_musi), s.findAnimated) { on -> store.update { it.copy(findAnimated = on) } }
        if (s.findAnimated) Toggle(tr(R.string.smoother_movement), tr(R.string.more_frames_per_second_covers_take_longe), s.smoothCovers) { on -> store.update { it.copy(smoothCovers = on) } }
        if (s.findAnimated || s.lastFmKey.isNotEmpty()) {
            var key by remember { mutableStateOf(s.lastFmKey) }
            OutlinedTextField(key, { key = it.trim(); store.update { o -> o.copy(lastFmKey = key) } }, Modifier.fillMaxWidth(),
                label = { Text(tr(R.string.last_fm_api_key_optional)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                supportingText = { Text(tr(R.string.also_looks_on_last_fm_needs_a_key_from_a)) })
            val answer = status.lastFm?.takeIf { it.key == s.lastFmKey }
            when {
                s.lastFmKey.isEmpty() -> Unit
                answer == null -> Connection(Light.WAITING, tr(R.string.last_fm_not_checked_yet), tr(R.string.the_key_is_tried_with_the_next_song))
                answer.problem == null -> Connection(Light.GOOD, tr(R.string.last_fm_connected), null)
                else -> Connection(Light.BAD, tr(R.string.last_fm_refused_the_key), tr(R.string.its_reason, answer.problem))
            }
        }
    }
}
