package dev.vibribbonee.backpackart

import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/** A moment of the day, in minutes after midnight, and the brightness from then on. Level 0 is a dark panel. */
data class DayPoint(val minute: Int, val level: Int)

enum class DayShape { SMOOTH, STRAIGHT, STEPS }

/** How bright the backpack is through the day. The day goes round: the last point leads on to the first. */
data class DayBrightness(val points: List<DayPoint>, val shape: DayShape = DayShape.SMOOTH) {
    /** Where the curve is. [minute] may have a fraction. */
    fun at(minute: Float): Float {
        if (points.isEmpty()) return DEFAULT_LEVEL.toFloat()
        val next = points.indexOfFirst { it.minute > minute }.let { if (it < 0) 0 else it }
        val a = points[(next - 1).mod(points.size)]; val b = points[next]
        if (shape == DayShape.STEPS || a == b) return a.level.toFloat()
        val length = (b.minute - a.minute).mod(DAY)
        val part = (minute - a.minute).mod(DAY.toFloat()) / length
        return a.level + (b.level - a.level) * if (shape == DayShape.SMOOTH) part * part * (3 - 2 * part) else part
    }

    fun levelAt(minute: Int) = at(minute.toFloat()).roundToInt()

    /** Minutes until the level differs from the one at [minute]; a whole day if it never does. */
    fun untilChange(minute: Int): Int = levelAt(minute).let { now -> (1..DAY).firstOrNull { levelAt((minute + it) % DAY) != now } ?: DAY }

    /** Minutes until the next point, which is how long a change by hand lasts. */
    fun untilPoint(minute: Int): Int = points.minOfOrNull { (it.minute - minute - 1).mod(DAY) + 1 } ?: DAY

    fun with(p: DayPoint) = copy(points = (points.filter { it.minute != p.minute } + p).sortedBy { it.minute })

    /** Moves point [i], but not past its neighbours. */
    fun moved(i: Int, minute: Int, level: Int): DayBrightness {
        val from = if (i == 0) 0 else points[i - 1].minute + SNAP
        val to = if (i == points.lastIndex) DAY - 1 else points[i + 1].minute - SNAP
        // Points set by the minute can be closer together than that.
        val m = if (from > to) points[i].minute else minute.coerceIn(from, to)
        return copy(points = points.mapIndexed { n, p -> if (n == i) DayPoint(m, level.coerceIn(0, MAX)) else p })
    }

    fun text() = points.joinToString(",") { "${it.minute}:${it.level}" }

    companion object {
        const val DAY = 24 * 60
        const val MAX = 15
        const val SNAP = 15
        const val MAX_POINTS = 12
        private const val DEFAULT_LEVEL = 8

        private fun of(vararg p: Pair<Int, Int>) = p.map { (hour, level) -> DayPoint(hour * 60, level) }
        /** Starting points. Outside in daylight the LEDs need to be bright; in the dark the same level is blinding. */
        val DAYLIGHT = of(6 to 2, 9 to 12, 16 to 12, 19 to 5, 22 to 2)
        val EVENING = of(7 to 8, 18 to 8, 21 to 3)
        val NIGHT_OFF = of(7 to 5, 9 to 10, 18 to 8, 22 to 2, 23 to 0)

        /**
         * Sunrise and sunset in local minutes on [dayOfYear] at [lat], [lon] (NOAA's short formula, within a few
         * minutes). Null in polar day or night.
         */
        fun sun(dayOfYear: Int, lat: Double, lon: Double, offsetMinutes: Int): Pair<Int, Int>? {
            val g = 2 * Math.PI / 365 * (dayOfYear - 1)
            val eq = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
            val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) - 0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
            val la = Math.toRadians(lat)
            val c = cos(Math.toRadians(90.833)) / (cos(la) * cos(decl)) - tan(la) * tan(decl)
            if (c < -1 || c > 1) return null
            val ha = Math.toDegrees(acos(c))
            val rise = 720 - 4 * (lon + ha) - eq + offsetMinutes
            val set = 720 - 4 * (lon - ha) - eq + offsetMinutes
            return rise.roundToInt().mod(DAY) to set.roundToInt().mod(DAY)
        }

        /** Points that follow the sun: dim before sunrise, bright from an hour after, dimmer from an hour before sunset. */
        fun withSun(rise: Int, set: Int): List<DayPoint> {
            val p = listOf(rise - 30 to 2, rise + 60 to 12, set - 60 to 12, set + 30 to 5, set + 150 to 2)
            return p.map { (m, l) -> DayPoint(m.mod(DAY) / 5 * 5, l) }.distinctBy { it.minute }.sortedBy { it.minute }
        }

        fun parse(text: String?) = text?.split(',')?.mapNotNull { t ->
            val (m, l) = t.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
            if (m in 0 until DAY && l in 0..MAX) DayPoint(m, l) else null
        }?.distinctBy { it.minute }?.sortedBy { it.minute }?.ifEmpty { null }
    }
}
