package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayBrightnessTest {
    private val points = listOf(DayPoint(6 * 60, 2), DayPoint(12 * 60, 12), DayPoint(22 * 60, 0))
    private fun day(s: DayShape) = DayBrightness(points, s)

    @Test fun `steps hold until the next point, past midnight too`() {
        val d = day(DayShape.STEPS)
        assertEquals(listOf(0, 0, 2, 2, 12, 0), listOf(0, 359, 360, 719, 720, 1439).map(d::levelAt))
    }

    @Test fun `lines go evenly from point to point`() {
        val d = day(DayShape.STRAIGHT)
        assertEquals(7, d.levelAt(9 * 60))
        assertEquals("halfway through the night", 1f, d.at(120f), 0.01f)
        assertEquals(2f, d.at(360f), 0.01f)
    }

    @Test fun `a smooth curve meets every point and never overshoots`() {
        val d = day(DayShape.SMOOTH)
        for (p in points) assertEquals(p.level.toFloat(), d.at(p.minute.toFloat()), 0.01f)
        assertTrue((0 until 1440).all { d.at(it.toFloat()) in 0f..12f })
    }

    @Test fun `knows when the next change is`() {
        for (s in DayShape.entries) for (m in 0 until 1440 step 7) {
            val d = day(s); val n = d.untilChange(m)
            assertTrue(d.levelAt((m + n) % 1440) != d.levelAt(m))
            assertEquals(d.levelAt(m), d.levelAt((m + n - 1) % 1440))
        }
        assertEquals(1440, DayBrightness(listOf(DayPoint(0, 5))).untilChange(100))
        assertEquals(60, day(DayShape.STEPS).untilPoint(300))
        assertEquals("at a point, the one after it", 360, day(DayShape.STEPS).untilPoint(360))
        assertEquals(1440, DayBrightness(listOf(DayPoint(5, 5))).untilPoint(5))
    }

    @Test fun `points keep their order while dragged`() {
        val d = day(DayShape.SMOOTH)
        assertEquals(12 * 60 - 15, d.moved(0, 1400, 99).points[0].minute)
        assertEquals(15, d.moved(0, 1400, 99).points[0].level)
        assertEquals(1439, d.moved(2, 5000, -3).points[2].minute)
    }

    @Test fun `survives being saved`() {
        assertEquals(points, DayBrightness.parse(day(DayShape.STEPS).text()))
        assertNull(DayBrightness.parse("nonsense,1:99"))
        assertNull(DayBrightness.parse(null))
    }
}
