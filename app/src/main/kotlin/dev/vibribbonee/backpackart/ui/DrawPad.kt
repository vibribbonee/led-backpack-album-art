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
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clipToBounds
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
    // Two fingers zoom and move the view; one draws. The corner of the view is in LEDs.
    var zoom by remember(width, height) { mutableFloatStateOf(1f) }
    var ox by remember(width, height) { mutableFloatStateOf(0f) }
    var oy by remember(width, height) { mutableFloatStateOf(0f) }
    fun keepIn() { ox = ox.coerceIn(0f, width - width / zoom); oy = oy.coerceIn(0f, height - height / zoom) }
    Box(modifier.aspectRatio(width.toFloat() / height)) {
    Canvas(Modifier.matchParentSize().background(Color.Black).clipToBounds()
        .semantics { contentDescription = tr(R.string.drawing_area) }
        .pointerInput(width, height) {
            fun at(o: Offset) = Offset(ox + o.x / size.width * width / zoom, oy + o.y / size.height * height / zoom)
            fun led(o: Offset) = at(o).let { it.x.toInt().coerceIn(0, width - 1) to it.y.toInt().coerceIn(0, height - 1) }
            awaitEachGesture {
                val first = awaitFirstDown(); first.consume()
                // Wait a moment before drawing: a second finger soon after means zoom, and should leave no dot.
                var pinch = false
                var last = first.position
                val event = withTimeoutOrNull(PINCH_WAIT_MS) {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.changes.count { it.pressed } > 1) { pinch = true; return@withTimeoutOrNull e }
                        val c = e.changes.firstOrNull { it.id == first.id } ?: return@withTimeoutOrNull e
                        if (!c.pressed || (c.position - first.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull e
                        last = c.position
                    }
                    @Suppress("UNREACHABLE_CODE") null
                }
                if (pinch) {
                    var span = -1f; var centre = Offset.Zero
                    while (true) {
                        val e = event?.takeIf { span < 0 } ?: awaitPointerEvent()
                        val held = e.changes.filter { it.pressed }
                        if (held.isEmpty()) break
                        e.changes.forEach { it.consume() }
                        if (held.size < 2) { span = -1f; continue }
                        val c = held.fold(Offset.Zero) { a, h -> a + h.position } / held.size.toFloat()
                        val sp = held.map { (it.position - c).getDistance() }.average().toFloat()
                        if (span > 0 && sp > 0) {
                            val led0 = at(centre)
                            zoom = (zoom * sp / span).coerceIn(1f, MOST_ZOOM)
                            ox = led0.x - c.x / size.width * width / zoom; oy = led0.y - c.y / size.height * height / zoom
                            keepIn()
                        }
                        span = sp; centre = c
                    }
                    if (zoom < 1.05f) { zoom = 1f; ox = 0f; oy = 0f }
                    return@awaitEachGesture
                }
                var (x, y) = led(first.position)
                onDown(x, y)
                val firstMove = event?.changes?.firstOrNull { it.id == first.id }
                if (firstMove != null && !firstMove.pressed) { onUp(); return@awaitEachGesture }
                fun step(p: Offset) { val (nx, ny) = led(p); if ((nx != x || ny != y) && onMove != null) { onMove?.invoke(x, y, nx, ny); x = nx; y = ny } }
                if (firstMove != null) { step(firstMove.position); firstMove.consume() } else step(last)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                    if (!c.pressed) break
                    step(c.position)
                    c.consume()
                }
                onUp()
            }
        },
    ) {
        val cell = size.width / width * zoom
        picture?.let {
            drawImage(it, dstOffset = IntOffset((-ox * cell).roundToInt(), (-oy * cell).roundToInt()),
                dstSize = IntSize((width * cell).roundToInt(), (height * cell).roundToInt()), alpha = ghost, filterQuality = FilterQuality.None)
        }
        if (grid) {
            // Every LED's edge once they are big enough to aim at, else every eighth.
            val every = if (zoom >= 2f) 1 else 8
            for (i in 0..width step every) ((i - ox) * cell).let { if (it in 0f..size.width) drawLine(lines, Offset(it, 0f), Offset(it, size.height)) }
            for (i in 0..height step every) ((i - oy) * cell).let { if (it in 0f..size.height) drawLine(lines, Offset(0f, it), Offset(size.width, it)) }
        }
    }
    if (zoom > 1f) FilledTonalButton({ zoom = 1f; ox = 0f; oy = 0f }, Modifier.align(Alignment.TopEnd).padding(6.dp), contentPadding = PaddingValues(horizontal = 10.dp)) { Text("1×") }
    }
}

private const val PINCH_WAIT_MS = 90L
private const val MOST_ZOOM = 8f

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
