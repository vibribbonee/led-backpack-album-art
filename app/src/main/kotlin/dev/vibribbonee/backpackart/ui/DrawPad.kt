package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import kotlin.math.abs
import kotlin.math.roundToInt

/** A straight line of square dots from one LED to another, so that a quick finger leaves no gaps. */
internal fun stroke(px: IntArray, width: Int, height: Int, x0: Int, y0: Int, x1: Int, y1: Int, size: Int, rgb: Int) {
    val steps = maxOf(abs(x1 - x0), abs(y1 - y0), 1)
    for (i in 0..steps) {
        val cx = x0 + (x1 - x0) * i / steps - (size - 1) / 2; val cy = y0 + (y1 - y0) * i / steps - (size - 1) / 2
        for (y in cy until cy + size) for (x in cx until cx + size) if (x in 0 until width && y in 0 until height) px[y * width + x] = rgb
    }
}

/**
 * The one drawing surface: a finger on a grid of [width] × [height] LEDs. [down] gets the LED it went down on,
 * [move] each step to a new LED (from, to: fill in between with [stroke] or [between]), [up] the lift. A null
 * [move] takes one LED a touch. [picture] shows underneath at [ghost] strength: faint where the backpack itself
 * is the picture to look at.
 */
@Composable
internal fun LedCanvas(
    width: Int, height: Int, picture: ImageBitmap?, modifier: Modifier = Modifier, ghost: Float = 1f, grid: Boolean = false,
    down: (Int, Int) -> Unit, move: ((Int, Int, Int, Int) -> Unit)? = null, up: () -> Unit = {},
) {
    val onDown by rememberUpdatedState(down); val onMove by rememberUpdatedState(move); val onUp by rememberUpdatedState(up)
    val lines = Color(0xFF2A2A2A)
    Canvas(modifier.aspectRatio(width.toFloat() / height).background(Color.Black)
        .semantics { contentDescription = tr(R.string.drawing_area) }
        .pointerInput(width, height) {
            fun led(o: Offset) = (o.x / size.width * width).toInt().coerceIn(0, width - 1) to (o.y / size.height * height).toInt().coerceIn(0, height - 1)
            awaitEachGesture {
                val first = awaitFirstDown(); first.consume()
                var (x, y) = led(first.position)
                onDown(x, y)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                    if (!c.pressed) break
                    val (nx, ny) = led(c.position)
                    if ((nx != x || ny != y) && onMove != null) { onMove?.invoke(x, y, nx, ny); x = nx; y = ny }
                    c.consume()
                }
                onUp()
            }
        },
    ) {
        picture?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = ghost, filterQuality = FilterQuality.None) }
        if (grid) {
            for (i in 0..width step 8) (i * size.width / width).let { drawLine(lines, Offset(it, 0f), Offset(it, size.height)) }
            for (i in 0..height step 8) (i * size.height / height).let { drawLine(lines, Offset(0f, it), Offset(size.width, it)) }
        }
    }
}

/** Every LED from one to the next, the first left out: what a quick finger crossed. */
internal inline fun between(x0: Int, y0: Int, x1: Int, y1: Int, each: (Int, Int) -> Unit) {
    val n = maxOf(abs(x1 - x0), abs(y1 - y0))
    for (k in 1..n) each(x0 + (x1 - x0) * k / n, y0 + (y1 - y0) * k / n)
}

/** A live game's frame as a picture. */
internal fun frameImage(f: IntArray?, width: Int = 64, height: Int = 64): ImageBitmap? = f?.let { rgbBitmap(it, width, height).asImageBitmap() }

/** What a finger does on Make's drawing. */
internal enum class DrawMode { PEN, BOX, PICK }

/** [stroke], and again mirrored left-right and/or top-bottom. */
internal fun mirroredStroke(px: IntArray, width: Int, height: Int, x0: Int, y0: Int, x1: Int, y1: Int, size: Int, rgb: Int, acrossX: Boolean, acrossY: Boolean) {
    fun mx(x: Int) = width - 1 - x
    fun my(y: Int) = height - 1 - y
    stroke(px, width, height, x0, y0, x1, y1, size, rgb)
    if (acrossX) stroke(px, width, height, mx(x0), y0, mx(x1), y1, size, rgb)
    if (acrossY) stroke(px, width, height, x0, my(y0), x1, my(y1), size, rgb)
    if (acrossX && acrossY) stroke(px, width, height, mx(x0), my(y0), mx(x1), my(y1), size, rgb)
}

/** The outline of the box between two corners, [size] LEDs thick. */
internal fun box(px: IntArray, width: Int, height: Int, x0: Int, y0: Int, x1: Int, y1: Int, size: Int, rgb: Int) {
    val l = minOf(x0, x1); val r = maxOf(x0, x1); val t = minOf(y0, y1); val b = maxOf(y0, y1)
    for (y in t..b) for (x in l..r) {
        val edge = x - l < size || r - x < size || y - t < size || b - y < size
        if (edge && x in 0 until width && y in 0 until height) px[y * width + x] = rgb
    }
}

/** The picture flipped left-right ([acrossX]) or top-bottom. */
internal fun flipped(px: IntArray, width: Int, height: Int, acrossX: Boolean) = IntArray(px.size) { i ->
    val x = i % width; val y = i / width
    if (acrossX) px[y * width + width - 1 - x] else px[(height - 1 - y) * width + x]
}

/** Make's drawing: [done] gets the pixels after every stroke, [px] stays as it was. [picked] gets the colour under a finger in [DrawMode.PICK]. */
@Composable
internal fun DrawPad(px: IntArray, width: Int, height: Int, rgb: Int, size: Int, mode: DrawMode = DrawMode.PEN, acrossX: Boolean = false, acrossY: Boolean = false,
                     picked: (Int) -> Unit = {}, done: (IntArray) -> Unit) {
    var live by remember(px) { mutableStateOf(px) }
    val image = remember(live) { bitmapOf(PanelPicture(width, height, listOf(GifEncoder.Frame(live, 0))), 0).asImageBitmap() }
    val now = remember(px) { arrayOf(px) } // the stroke so far, kept across the redraws it causes
    val start = remember { intArrayOf(0, 0) }
    LedCanvas(width, height, image, Modifier.fillMaxWidth(), grid = true,
        down = { x, y ->
            when (mode) {
                DrawMode.PICK -> picked(px[y * width + x])
                DrawMode.BOX -> { start[0] = x; start[1] = y; now[0] = px.copyOf().also { box(it, width, height, x, y, x, y, size, rgb) }; live = now[0] }
                DrawMode.PEN -> { now[0] = px.copyOf().also { mirroredStroke(it, width, height, x, y, x, y, size, rgb, acrossX, acrossY) }; live = now[0] }
            }
        },
        move = { x0, y0, x1, y1 ->
            when (mode) {
                DrawMode.PICK -> picked(px[y1 * width + x1])
                // a box redraws from the picture before it, so it follows the finger without smearing
                DrawMode.BOX -> { now[0] = px.copyOf().also { box(it, width, height, start[0], start[1], x1, y1, size, rgb) }; live = now[0] }
                DrawMode.PEN -> { now[0] = now[0].copyOf().also { mirroredStroke(it, width, height, x0, y0, x1, y1, size, rgb, acrossX, acrossY) }; live = now[0] }
            }
        },
        up = { if (mode != DrawMode.PICK) done(now[0]) },
    )
}
