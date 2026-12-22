package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.image.PanelPicture
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal enum class Light(val color: Color) { GOOD(Color(0xFF2E9E4F)), WAITING(Color(0xFFE09A1A)), BAD(Color(0xFFD13B3B)), OFF(Color(0xFF8A8A8A)) }

/** A coloured dot with what it means in words. */
@Composable
internal fun Connection(light: Light, title: String, detail: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(12.dp).background(light.color, CircleShape))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
internal fun Toggle(title: String, detail: String?, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled) { change(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title)
            if (detail != null) Text(detail.removeSuffix("."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, change, enabled = enabled)
    }
}

@Composable
internal fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Opens a page. [detail] says how it is set now, so most questions need no tap. */
@Composable
internal fun PageRow(title: String, detail: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What is on the backpack, drawn as separate LEDs. */
@Composable
internal fun PanelPreview(p: PanelPicture?, progress: Float? = null, widest: Dp = 280.dp) {
    var frame by remember(p) { mutableIntStateOf(0) }
    if (p != null && p.animated) LaunchedEffect(p) {
        while (true) { delay(p.frames[frame].delayMs.toLong()); frame = (frame + 1) % p.frames.size }
    }
    val image = remember(p, frame) { p?.let { bitmapOf(it, frame).asImageBitmap() } }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = widest).fillMaxWidth().aspectRatio(if (p == null) 1f else p.width.toFloat() / p.height).clip(RoundedCornerShape(20.dp)).background(Color.Black).padding(10.dp)) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = if (p == null) tr(R.string.backpack_panel) else tr(R.string.cover_on_the_backpack) }) {
                if (image == null || p == null) return@Canvas
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.None)
                val step = size.width / p.width
                for (i in 0..p.width) drawLine(Color.Black, androidx.compose.ui.geometry.Offset(i * step, 0f), androidx.compose.ui.geometry.Offset(i * step, size.height), step * .25f)
                for (i in 0..p.height) drawLine(Color.Black, androidx.compose.ui.geometry.Offset(0f, i * step), androidx.compose.ui.geometry.Offset(size.width, i * step), step * .25f)
            }
            progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth().align(Alignment.BottomCenter)) }
        }
    }
}

internal fun bitmapOf(p: PanelPicture, frame: Int) = rgbBitmap(p.frames[frame].rgb, p.width, p.height)

/** LED colours, 0xRRGGBB, as an opaque picture: the one way the app turns pixels into something to show. */
internal fun rgbBitmap(px: IntArray, width: Int, height: Int): Bitmap = Bitmap.createBitmap(IntArray(px.size) { px[it] or (255 shl 24) }, width, height, Bitmap.Config.ARGB_8888)

/** Ways back to a display from any page: pick one, or go to Now (password, status). */
internal class Connect(val choose: (matrix: Boolean) -> Unit, val home: () -> Unit)
internal val LocalConnect = staticCompositionLocalOf { Connect({}, {}) }

/**
 * Shown where something needs the backpack and it is not there: what is wrong, and the one button that fixes it.
 * One place for this, so every page says it the same way.
 */
@Composable
internal fun NotConnected(status: dev.vibribbonee.backpackart.Status, panelToo: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { dev.vibribbonee.backpackart.SettingsStore.get(context) }
    val s by store.flow.collectAsState()
    val connect = LocalConnect.current
    val link = status.link
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val searching = link == dev.vibribbonee.backpackart.ble.LinkState.Searching
            if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(when {
                searching -> tr(R.string.looking_for_the_backpack)
                link == dev.vibribbonee.backpackart.ble.LinkState.BluetoothOff -> tr(R.string.bluetooth_is_off)
                link == dev.vibribbonee.backpackart.ble.LinkState.PasswordNeeded || link == dev.vibribbonee.backpackart.ble.LinkState.PasswordWrong -> tr(R.string.backpack_locked)
                panelToo -> tr(R.string.connect_your_backpack_or_led_panel_to_sh)
                else -> tr(R.string.live_without_backpack)
            }, Modifier.weight(1f))
            when {
                searching || link == dev.vibribbonee.backpackart.ble.LinkState.BluetoothOff -> Unit
                link == dev.vibribbonee.backpackart.ble.LinkState.PasswordNeeded || link == dev.vibribbonee.backpackart.ble.LinkState.PasswordWrong ->
                    FilledTonalButton(connect.home) { Text(tr(R.string.enter_password)) }
                s.address == null -> Button({ connect.choose(false) }) { Text(tr(R.string.choose)) }
                else -> Button({ store.update { it.copy(enabled = true, backpacks = true) }; dev.vibribbonee.backpackart.BackpackService.start(context) }) { Text(tr(R.string.connect)) }
            }
        }
    }
}

/** The way back to the covers: shown while anything else is on the backpack, or when [on] says so. */
@Composable
internal fun BackToCovers(modifier: Modifier = Modifier.fillMaxWidth(), on: Boolean? = null) {
    val pinned by BackpackService.pinned.collectAsState()
    if (on ?: (pinned != null)) OutlinedButton({ BackpackService.pin(null) }, modifier) { Text(tr(R.string.back_to_album_art)) }
}

/** A page's main button, wide, with the way back to the covers beside it. Every page that shows something uses it. */
@Composable
internal fun ShowRow(label: String, enabled: Boolean, back: Boolean? = null, show: () -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(show, Modifier.weight(1f), enabled = enabled) { Text(label) }
        BackToCovers(Modifier, back)
    }
