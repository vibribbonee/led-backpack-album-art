package dev.vibribbonee.backpackart.play

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class OnsetsTest {
    private val rate = 22_050
    private val block = 1024

    /** A kick drum (60 Hz, 60 ms) every [gapMs] over quiet hiss, fed in blocks; the times beats were heard. */
    private fun hear(gapMs: Int, seconds: Int = 8, loud: Double = 12_000.0): List<Long> {
        val o = Onsets(rate); val r = Random(1); val beats = mutableListOf<Long>()
        val total = rate * seconds
        var at = 0
        while (at + block <= total) {
            val s = ShortArray(block) { i ->
                val t = at + i; val ms = t * 1000L / rate; val into = ms % gapMs
                val kick = if (into < 60) loud * sin(2 * PI * 60 * t / rate) * (1 - into / 60.0) else 0.0
                (kick + r.nextInt(-300, 300)).toInt().toShort()
            }
            at += block
            val now = at * 1000L / rate
            if (o.feed(s, block, now)) beats += now
        }
        lastBpm = o.bpm()
        return beats
    }
    private var lastBpm = 0

    @Test fun hearsEachKickAndItsTempo() {
        val beats = hear(500) // 120 a minute
        assertTrue("${beats.size} beats", beats.size in 14..17)
        assertTrue("bpm $lastBpm", lastBpm in 115..125)
    }

    @Test fun aSlowBeatIsDoubledIntoRange() {
        hear(1500) // 40 a minute
        assertTrue("bpm $lastBpm", lastBpm in 75..85)
    }

    @Test fun aQuietRoomHasNoBeat() {
        assertEquals(0, hear(500, loud = 0.0).size)
    }

    @Test fun theSongsOwnTempoWinsAndTheMicOnlyPlacesTheBeat() {
        Tempo.set(128, 0)
        Tempo.heard(100, 5000, offsetMs = -120)
        assertEquals(128, Tempo.bpm); assertEquals(4880, Tempo.anchorMs)
        Tempo.clear()
        Tempo.heard(100, 6000)
        assertEquals(100, Tempo.bpm)
    }

    @After fun reset() = Tempo.clear()
}
