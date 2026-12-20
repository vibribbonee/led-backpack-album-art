package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RideTest {
    @Test fun distanceAndSpeed() {
        val r = Ride(0)
        // 0.001° of latitude is about 111 m; ten seconds apart is about 40 km/h
        r.add(Ride.Fix(52.0, 5.0, 0, 5f))
        r.add(Ride.Fix(52.001, 5.0, 10_000, 5f))
        assertEquals(111.0, r.metres, 1.0)
        assertEquals(40, Ride.shown(r.speed, miles = false))
        assertEquals(25, Ride.shown(r.speed, miles = true))
        assertEquals(10, r.seconds(10_000))
    }

    @Test fun unsureFixesAndJitterAreLeftOut() {
        val r = Ride(0)
        r.add(Ride.Fix(52.0, 5.0, 0, 5f))
        r.add(Ride.Fix(52.01, 5.0, 1000, 80f)) // too unsure
        r.add(Ride.Fix(52.00001, 5.0, 2000, 10f)) // a metre: noise
        assertEquals(0.0, r.metres, 0.01)
        assertEquals(0.0, r.speed, 0.01)
        assertTrue(Ride.miles("us")); assertTrue(!Ride.miles("NL"))
    }

    @Test fun speedReplacesTheRearLight() {
        val g = Signs(Random(0), 0)
        g.input(Input.Button(0, Signs.SPEED + 23), 0)
        val s = Screen(); g.draw(s)
        assertTrue(s.pixels.any { it == 0xC00000 })
        g.input(Input.Button(0, Signs.SPEED_OFF), 0)
        val t = Screen(); g.draw(t)
        assertTrue(t.pixels.none { it == 0xC00000 })
    }
}
