package dev.vibribbonee.backpackart.image

import kotlin.math.abs

/** Colour sums used all over: one copy of each. */
object Rgb {
    /** [rgb] at [by] of its brightness, 0–1. */
    fun dim(rgb: Int, by: Float): Int = by.coerceIn(0f, 1f).let { b ->
        ((rgb shr 16 and 255) * b).toInt() shl 16 or (((rgb shr 8 and 255) * b).toInt() shl 8) or ((rgb and 255) * b).toInt()
    }

    /** [rgb] as bright as it goes, same hue: a photo's colours are dull next to an LED's. Black stays black. */
    fun vivid(rgb: Int): Int {
        val r = rgb shr 16 and 255; val g = rgb shr 8 and 255; val b = rgb and 255
        val top = maxOf(r, g, b)
        if (top < 8) return 0
        return (r * 255 / top) shl 16 or ((g * 255 / top) shl 8) or (b * 255 / top)
    }

    /** Full colours round the wheel, once per 1. */
    fun hue(turns: Float): Int {
        val h = ((turns % 1 + 1) % 1) * 6
        fun part(at: Float) = (abs((h - at + 6) % 6 - 3) - 1).coerceIn(0f, 1f)
        return (part(0f) * 255).toInt() shl 16 or ((part(2f) * 255).toInt() shl 8) or (part(4f) * 255).toInt()
    }
}
