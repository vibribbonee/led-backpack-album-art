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

/** [done] gets the pixels after every stroke, [px] stays as it was. */
@Composable
internal fun DrawPad(px: IntArray, width: Int, height: Int, rgb: Int, size: Int, done: (IntArray) -> Unit) {
    var live by remember(px) { mutableStateOf(px) }
    val finish by rememberUpdatedState(done)
    val image = remember(live) { bitmapOf(PanelPicture(width, height, listOf(GifEncoder.Frame(live, 0))), 0).asImageBitmap() }
    val lines = Color(0xFF2A2A2A)
    Canvas(Modifier.fillMaxWidth().aspectRatio(width.toFloat() / height).background(Color.Black)
        .semantics { contentDescription = tr(R.string.drawing_area) }
        .pointerInput(px, rgb, size) {
            fun led(o: Offset) = (o.x / this.size.width * width).toInt() to (o.y / this.size.height * height).toInt()
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume()
                var (x, y) = led(down.position)
                var now = px.copyOf()
                stroke(now, width, height, x, y, x, y, size, rgb); live = now
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val (nx, ny) = led(c.position)
                    if (nx != x || ny != y) { now = now.copyOf(); stroke(now, width, height, x, y, nx, ny, size, rgb); live = now; x = nx; y = ny }
                    c.consume()
                    if (!c.pressed) break
                }
                finish(now)
            }
        },
    ) {
        drawImage(image, dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()), filterQuality = FilterQuality.None)
        for (i in 0..width step 8) (i * this.size.width / width).let { drawLine(lines, Offset(it, 0f), Offset(it, this.size.height)) }
        for (i in 0..height step 8) (i * this.size.height / height).let { drawLine(lines, Offset(0f, it), Offset(this.size.width, it)) }
    }
}
