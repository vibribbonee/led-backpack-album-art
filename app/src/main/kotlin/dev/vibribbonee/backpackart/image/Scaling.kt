package dev.vibribbonee.backpackart.image

/** How a picture is made as small as the panel. */
enum class Scaling { SMOOTH, SHARP, PIXEL }

/**
 * Shrinking averages neighbouring pixels, which softens edges. This brings them back by moving every pixel away
 * from the average of its neighbours. [amount] is kept low: on LEDs, halos show sooner than on a screen.
 */
internal fun sharpen(px: IntArray, width: Int, height: Int, amount: Float = 0.6f) = IntArray(px.size) { i ->
    val x = i % width; val y = i / width
    var out = 0
    for (shift in intArrayOf(16, 8, 0)) {
        var sum = 0
        for (dy in -1..1) for (dx in -1..1) {
            sum += px[(y + dy).coerceIn(0, height - 1) * width + (x + dx).coerceIn(0, width - 1)] shr shift and 255
        }
        val c = px[i] shr shift and 255
        out = out or ((c + (c - sum / 9f) * amount).toInt().coerceIn(0, 255) shl shift)
    }
    out
}
