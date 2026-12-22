package dev.vibribbonee.backpackart.image

/**
 * Four shades only, with a little ordered dithering: the look of old handheld cameras, which suits 64 LEDs.
 * Pure Kotlin, so it is tested.
 */
enum class Shades(val colours: IntArray?) {
    ALL(null),
    GREEN(intArrayOf(0x0F380F, 0x306230, 0x8BAC0F, 0xC4CF3A)),
    GREY(intArrayOf(0x000000, 0x555555, 0xAAAAAA, 0xFFFFFF));

    fun apply(p: PanelPicture): PanelPicture {
        val c = colours ?: return p
        return PanelPicture(p.width, p.height, p.frames.map { f -> GifEncoder.Frame(of(f.rgb, p.width, c), f.delayMs) })
    }

    private fun of(rgb: IntArray, width: Int, c: IntArray) = IntArray(rgb.size) { i ->
        val v = rgb[i]
        val light = (0.299 * (v shr 16 and 0xFF) + 0.587 * (v shr 8 and 0xFF) + 0.114 * (v and 0xFF)) / 255.0
        val step = BAYER[(i / width % 4) * 4 + i % width % 4] / 16.0 - 0.47
        c[(light * 3 + step * 0.9).toInt().coerceIn(0, 3)]
    }

    private companion object { val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5) }
}
