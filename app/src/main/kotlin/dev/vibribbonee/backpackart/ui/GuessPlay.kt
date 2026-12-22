package dev.vibribbonee.backpackart.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.play.Face
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.KEY_BACK
import dev.vibribbonee.backpackart.play.KEY_ENTER
import dev.vibribbonee.backpackart.tr

private val ROWS = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")

/** A letter keyboard, the keys coloured by what the game knows of them. */
@Composable
internal fun Keyboard(player: Int = 0, enter: Boolean, send: (Input) -> Unit) {
    val keys by BackpackService.liveKeys.collectAsState()
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
        TurnBanner()
        for (row in ROWS) {
            Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (c in row) {
                    val k = keys?.getOrNull(c - 'A') ?: 0
                    Key(Modifier.weight(1f), "$c", if (k == 0) Color(0xFF3A3A48) else Color(k or 0xFF000000.toInt())) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); send(Input.Button(player, c - 'A'))
                    }
                }
            }
        }
        if (enter) EditKeys(player, send)
    }
}

/** Take back the last one, or try what is there: the same two keys under every game you type into. */
@Composable
internal fun EditKeys(player: Int, send: (Input) -> Unit) = Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    val haptic = LocalHapticFeedback.current
    Key(Modifier.weight(1f), "⌫  " + tr(R.string.live_key_back), Color(0xFF4A3A3A)) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); send(Input.Button(player, KEY_BACK)) }
    Key(Modifier.weight(1.4f), "✓  " + tr(R.string.live_key_try), Color(0xFF2A6A3A)) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); send(Input.Button(player, KEY_ENTER)) }
}

/** With players taking turns on one phone: whose go it is, in their colour. Nothing for one player. */
@Composable
internal fun TurnBanner() {
    val news by BackpackService.liveFeedback.collectAsState()
    val turn = news.indexOfFirst { it?.news == dev.vibribbonee.backpackart.play.News.READY }
    if (turn < 0) return
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PLAYER_COLOURS[turn]).padding(10.dp), contentAlignment = Alignment.Center) {
        Text(tr(R.string.live_turn_of, tr(SEAT_NAMES[turn])), color = Color.White, fontSize = 20.sp)
    }
}

@Composable
private fun Key(modifier: Modifier, label: String, colour: Color, press: () -> Unit) = Box(
    modifier.fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(colour).pointerInput(label) { awaitEachGesture { awaitFirstDown(); press() } },
    contentAlignment = Alignment.Center,
) { Text(label, color = Color.White, fontSize = 20.sp) }

/** The game's own picture over the phone, tapped where you see it. */
@Composable
internal fun Crowd(f: BackpackService.Companion.PhoneFrame?, player: Int, send: (Input) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    f ?: return@BoxWithConstraints
    val ratio = f.width.toFloat() / f.height
    val w = minOf(maxWidth, maxHeight * ratio)
    val picture = remember(f) { frameImage(f.rgb, f.width, f.height)!! }
    val haptic = LocalHapticFeedback.current
    Image(picture, null, Modifier.width(w).aspectRatio(ratio).clip(RoundedCornerShape(8.dp)).pointerInput(f.width, f.height) {
        awaitEachGesture {
            val p = awaitFirstDown().position
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            send(Input.Touch((p.x / size.width * f.width).toInt(), (p.y / size.height * f.height).toInt(), player))
        }
    }, contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None)
}

/** The camera app takes a small photo; its middle's colour goes to the game. */
@Composable
internal fun PhotoPad(player: Int, colour: Color, send: (Input) -> Unit) {
    var last by remember { mutableStateOf<Int?>(null) }
    val snap = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { b ->
        val c = b?.let(::middleColour) ?: return@rememberLauncherForActivityResult
        last = c; send(Input.Colour(player, c))
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Pad(Modifier.weight(1f).fillMaxWidth(), colour, tr(R.string.picture), dev.vibribbonee.backpackart.play.LiveGames.COLOUR_HUNT.icon) { runCatching { snap.launch(null) } }
        last?.let { c ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color(c or 0xFF000000.toInt())))
                Text(tr(R.string.live_photo_sent), color = Color.White)
            }
        }
    }
}

/** The average of the middle third, where you aim. */
internal fun middleColour(b: Bitmap): Int {
    var r = 0L; var g = 0L; var bl = 0L; var n = 0
    for (y in b.height / 3 until b.height * 2 / 3) for (x in b.width / 3 until b.width * 2 / 3) {
        val p = b.getPixel(x, y); r += p shr 16 and 255; g += p shr 8 and 255; bl += p and 255; n++
    }
    if (n == 0) return 0
    return ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (bl / n).toInt()
}

/** For hangman: someone types a word for the others to guess, hidden as they type. Empty is the phone's pick. */
@Composable
internal fun SecretWord(word: String, change: (String) -> Unit) = OutlinedTextField(
    word, { change(it.filter(Char::isLetter).take(12)) }, Modifier.fillMaxWidth(), singleLine = true,
    label = { Text(tr(R.string.live_secret_word)) }, visualTransformation = PasswordVisualTransformation(),
    supportingText = { Text(tr(R.string.live_secret_word_hint)) },
)

/** For the crowd: your own pictures, made small. They stay on this phone and go only to your backpack. */
@Composable
internal fun FacePicker(faces: List<Face>, change: (List<Face>) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Off the main thread and read small: eight full phone photos would stall the app or run it out of memory.
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris: List<Uri> ->
        if (uris.isNotEmpty()) scope.launch {
            val read = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { uris.mapNotNull { dev.vibribbonee.backpackart.image.Media.still(context.contentResolver, it, 256)?.let(::faceOf) } }
            if (read.isNotEmpty()) change(read)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f)) {
            Text(if (faces.isEmpty()) tr(R.string.live_own_faces) else tr(R.string.live_own_faces_count, faces.size))
        }
        if (faces.isNotEmpty()) TextButton({ change(emptyList()) }) { Text(tr(R.string.live_own_faces_clear)) }
    }
    if (faces.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (f in faces) Image(rgbBitmap(f.big, Face.BIG, Face.BIG).asImageBitmap(), null,
            Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)), filterQuality = FilterQuality.None)
    }
}

/** The middle square of a picture at both sizes. */
internal fun faceOf(b: Bitmap): Face {
    val side = minOf(b.width, b.height)
    val square = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
    fun at(n: Int): IntArray { val s = Bitmap.createScaledBitmap(square, n, n, true); return IntArray(n * n) { s.getPixel(it % n, it / n) and 0xFFFFFF } }
    // Few colours: the backpack draws live pictures one colour at a time, and a photo has hundreds.
    return Face(at(Face.SMALL), dev.vibribbonee.backpackart.image.Palette.reduce(at(Face.BIG), 12))
}
