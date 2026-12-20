package dev.vibribbonee.backpackart.image

import kotlin.math.abs

/** Colour sums used all over: one copy of each. */
object Rgb {
    /** [rgb] at [by] of its brightness, 0–1. */
    fun dim(rgb: Int, by: Float): Int = by.coerceIn(0f, 1f).let { b ->
        ((rgb shr 16 and 255) * b).toInt() shl 16 or (((rgb shr 8 and 255) * b).toInt() shl 8) or ((rgb and 255) * b).toInt()
    }

    /** Full colours round the wheel, once per 1. */
    fun hue(turns: Float): Int {
        val h = ((turns % 1 + 1) % 1) * 6
        fun part(at: Float) = (abs((h - at + 6) % 6 - 3) - 1).coerceIn(0f, 1f)
        return (part(0f) * 255).toInt() shl 16 or ((part(2f) * 255).toInt() shl 8) or (part(4f) * 255).toInt()
    }
}
