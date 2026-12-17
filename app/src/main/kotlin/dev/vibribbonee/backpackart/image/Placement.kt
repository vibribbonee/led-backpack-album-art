package dev.vibribbonee.backpackart.image

import kotlin.math.max
import kotlin.math.min

/**
 * Which part of a picture goes on the panel. No Android in here.
 * @param zoom 1 just fills the panel, less leaves black bars @param x the point of the picture in the middle of the panel, 0 to 1
 * @param turns quarter turns clockwise
 */
data class Placement(val zoom: Float = 1f, val x: Float = 0.5f, val y: Float = 0.5f, val turns: Int = 0) {
    /** Sizes of the picture ([pw], [ph]) and the panel ([w], [h]). */
    data class Sizes(val pw: Int, val ph: Int, val w: Int, val h: Int)

    private fun across(s: Sizes) = if (turns % 2 == 0) s.w / s.pw.toFloat() else s.w / s.ph.toFloat()
    private fun down(s: Sizes) = if (turns % 2 == 0) s.h / s.ph.toFloat() else s.h / s.pw.toFloat()

    /** Panel pixels per picture pixel. */
    fun scale(s: Sizes) = max(across(s), down(s)) * zoom
    /** The zoom at which all of it is visible. */
    fun least(s: Sizes) = min(across(s), down(s)) / max(across(s), down(s))

    /** Keeps the picture over the panel, and in the middle where it is too small for that. */
    fun within(s: Sizes): Placement {
        val z = copy(zoom = zoom.coerceIn(least(s), MOST))
        val k = z.scale(s)
        fun keep(at: Float, panel: Int, picture: Int): Float {
            val half = panel / k / picture / 2
            return if (half >= 0.4999f) 0.5f else at.coerceIn(half, 1 - half)
        }
        return if (turns % 2 == 0) z.copy(x = keep(x, s.w, s.pw), y = keep(y, s.h, s.ph)) else z.copy(x = keep(x, s.h, s.pw), y = keep(y, s.w, s.ph))
    }

    /** Dragged by a finger, in panel pixels. */
    fun moved(dx: Float, dy: Float, s: Sizes): Placement {
        val k = scale(s)
        // The picture is turned, so turn the movement back.
        val (px, py) = when (turns) { 0 -> dx to dy; 1 -> dy to -dx; 2 -> -dx to -dy; else -> -dy to dx }
        return copy(x = x - px / k / s.pw, y = y - py / k / s.ph).within(s)
    }

    fun zoomed(by: Float, s: Sizes) = copy(zoom = zoom * by).within(s)
    fun turned(s: Sizes) = copy(turns = (turns + 1) % 4).within(s)

    companion object {
        const val MOST = 8f
        fun start(fill: Boolean, s: Sizes) = Placement(if (fill) 1f else Placement().least(s))
    }
}
