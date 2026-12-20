package dev.vibribbonee.backpackart.play

import kotlin.math.abs

/** What a game draws on: one 0xRRGGBB colour per LED. */
class Screen(val width: Int = 64, val height: Int = 64) {
    val pixels = IntArray(width * height)

    fun clear(colour: Int = 0) = pixels.fill(colour)
    operator fun get(x: Int, y: Int) = pixels[y * width + x]
    fun set(x: Int, y: Int, colour: Int) { if (x in 0 until width && y in 0 until height) pixels[y * width + x] = colour }

    fun fill(x: Int, y: Int, w: Int, h: Int, colour: Int) {
        for (j in y.coerceAtLeast(0) until (y + h).coerceAtMost(height))
            for (i in x.coerceAtLeast(0) until (x + w).coerceAtMost(width)) pixels[j * width + i] = colour
    }

    fun frame(x: Int, y: Int, w: Int, h: Int, colour: Int) {
        fill(x, y, w, 1, colour); fill(x, y + h - 1, w, 1, colour); fill(x, y, 1, h, colour); fill(x + w - 1, y, 1, h, colour)
    }

    fun disc(cx: Int, cy: Int, r: Int, colour: Int) {
        for (j in -r..r) for (i in -r..r) if (i * i + j * j <= r * r + r) set(cx + i, cy + j, colour)
    }

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, colour: Int) {
        val n = maxOf(abs(x1 - x0), abs(y1 - y0), 1)
        for (k in 0..n) set(x0 + (x1 - x0) * k / n, y0 + (y1 - y0) * k / n, colour)
    }

    /** Letters 3 wide and 5 high, times [scale]. */
    fun text(s: String, x: Int, y: Int, colour: Int, scale: Int = 1) {
        var at = x
        for (c in s.uppercase()) {
            val g = FONT[c] ?: FONT['?']!!
            for (row in 0 until 5) for (col in 0 until 3)
                if (g[row * 3 + col] == '1') fill(at + col * scale, y + row * scale, scale, scale, colour)
            at += 4 * scale
        }
    }

    fun textWidth(s: String, scale: Int = 1) = (s.length * 4 - 1) * scale
    fun centred(s: String, y: Int, colour: Int, scale: Int = 1) = text(s, (width - textWidth(s, scale)) / 2, y, colour, scale)

    companion object {
        private val FONT = mapOf(
            '0' to "111101101101111", '1' to "010110010010111", '2' to "111001111100111", '3' to "111001011001111",
            '4' to "101101111001001", '5' to "111100111001111", '6' to "111100111101111", '7' to "111001010010010",
            '8' to "111101111101111", '9' to "111101111001111",
            'A' to "010101111101101", 'B' to "110101110101110", 'C' to "011100100100011", 'D' to "110101101101110",
            'E' to "111100110100111", 'F' to "111100110100100", 'G' to "011100101101011", 'H' to "101101111101101",
            'I' to "111010010010111", 'J' to "001001001101010", 'K' to "101101110101101", 'L' to "100100100100111",
            'M' to "101111111101101", 'N' to "110101101101101", 'O' to "010101101101010", 'P' to "110101110100100",
            'Q' to "010101101110011", 'R' to "110101110101101", 'S' to "011100010001110", 'T' to "111010010010010",
            'U' to "101101101101111", 'V' to "101101101101010", 'W' to "101101111111101", 'X' to "101101010101101",
            'Y' to "101101010010010", 'Z' to "111001010100111",
            '!' to "010010010000010", '?' to "110001010000010", '-' to "000000111000000", '+' to "000010111010000", ':' to "000010000010000",
            '.' to "000000000000010", '/' to "001001010100100", ' ' to "000000000000000",
        )
    }
}

object Colours {
    const val BLACK = 0x000000
    const val WHITE = 0xFFFFFF
    const val RED = 0xFF2020
    const val BLUE = 0x2060FF
    const val GREEN = 0x20E040
    const val YELLOW = 0xFFD000
    const val GREY = 0x404040
    const val DIM = 0x181818
    val PLAYER = intArrayOf(RED, BLUE, GREEN, YELLOW)
    /** The colours to draw and write with, everywhere in the app. */
    val PENS = intArrayOf(WHITE, 0xFF2020, 0xFF8000, 0xFFE000, 0x20E040, 0x2070FF, 0xA020F0, 0x00D0D0, 0xFF40B0)
    /** Each player's own pen to start with: theirs among [PENS]. */
    val PLAYER_PEN = intArrayOf(1, 5, 4, 3)
}
