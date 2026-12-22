package dev.vibribbonee.backpackart.play

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HeartTest {
    @Test fun readsBothSizesOfMeasurement() {
        assertEquals(72, Heart.measured(byteArrayOf(0x00, 72)))
        assertEquals(72, Heart.measured(byteArrayOf(0x06, 72, 0x10, 0x02))) // contact bits and an energy field after it
        assertEquals(300, Heart.measured(byteArrayOf(0x01, 0x2C, 0x01)))
        assertNull(Heart.measured(byteArrayOf(0x01, 0x2C)))
        assertNull(Heart.measured(byteArrayOf()))
    }

    @Test fun oddPulsesAreNotShown() {
        Heart.set(0); assertEquals(0, Heart.bpm.value)
        Heart.set(400); assertEquals(0, Heart.bpm.value)
        Heart.set(90); assertEquals(90, Heart.bpm.value)
    }

    private fun lit(g: LiveGame, t: Long): Int { g.tick(t); val s = Screen(); g.draw(s); return s.pixels.count { it != 0 } }

    @Test fun beatsFasterWithAFasterPulse() {
        fun beats(bpm: Int): Int {
            Heart.set(bpm)
            val g = HeartBeat(Random(1), 0xFF2040, 0)
            var n = 0; var was = 0
            for (t in 0L..10_000L step 20) { val now = lit(g, t); if (now > was + 40) n++; was = now }
            return n
        }
        val slow = beats(60); val fast = beats(150)
        assertTrue("slow $slow fast $fast", fast > slow * 2)
    }

    @Test fun showsThePulseOnlyWhenKnown() {
        Heart.clear()
        val g = HeartBeat(Random(1), 0xFF2040, 0); g.tick(0)
        val s = Screen(); g.draw(s)
        assertTrue((0 until 64).none { x -> s.pixels[56 * 64 + x] != 0 })
        Heart.set(88); val s2 = Screen(); g.draw(s2)
        assertTrue((0 until 64).any { x -> s2.pixels[56 * 64 + x] != 0 })
    }

    @After fun reset() = Heart.clear()
}
