package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SunTest {
    @Test fun midsummerInAmsterdam() {
        // Around 05:18 and 22:06 summer time on 21 June.
        val (rise, set) = DayBrightness.sun(172, 52.4, 4.9, 120)!!
        assertEquals(5 * 60 + 18.0, rise.toDouble(), 6.0)
        assertEquals(22 * 60 + 6.0, set.toDouble(), 6.0)
    }

    @Test fun polarNightHasNone() = assertNull(DayBrightness.sun(355, 78.0, 15.0, 60))

    @Test fun todayMovesThePoints() {
        val s = Settings(daySun = true, sunAt = "52.4,4.9")
        val winter = s.dayToday(LocalDate.of(2026, 12, 21), ZoneId.of("Europe/Amsterdam"))
        val summer = s.dayToday(LocalDate.of(2026, 6, 21), ZoneId.of("Europe/Amsterdam"))
        // Bright later in winter than in summer.
        assertEquals(true, winter.points.first { it.level == 12 }.minute > summer.points.first { it.level == 12 }.minute)
        assertEquals(s.day, s.copy(daySun = false).dayToday())
    }
}
