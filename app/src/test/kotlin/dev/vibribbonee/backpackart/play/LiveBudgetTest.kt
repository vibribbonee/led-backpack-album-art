package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveBudgetTest {
    /** A frame in many colours over the whole screen, like a fire effect. */
    private fun busy(seed: Int) = IntArray(64 * 64) { (it * 2654435761L.toInt() + seed).let { v -> v and 0xFFFFFF } }

    @Test fun aBigFrameGoesOutInPartsAndArrivesWhole() {
        val target = LiveDiff.thin(busy(1), LiveBudget.FINE)
        var shown: IntArray? = null
        var turn = 0
        var bursts = 0
        while (true) {
            val all = LiveDiff.pieces(shown, target)
            if (all.isEmpty()) break
            val sent = LiveDiff.pick(all, 20, turn++)
            assertTrue(sent.size <= 20)
            shown = LiveDiff.applied(shown, sent, target.size)
            bursts++
            assertTrue("never converges", bursts < 10_000)
        }
        assertTrue(shown!!.contentEquals(target))
        assertTrue(bursts > 1)
    }

    @Test fun everyStripGetsATurn() {
        val before = IntArray(64 * 64)
        val now = before.copyOf().also { for (i in it.indices) it[i] = if ((i / 64) % 2 == 0) 0xFF0000 else 0x00FF00 }
        val all = LiveDiff.pieces(before, now)
        val strips = (0 until 8).map { turn -> LiveDiff.pick(all, 1, turn).single().strip }.toSet()
        assertEquals(8, strips.size)
    }

    @Test fun theScreenFillAlwaysGoesFirst() {
        val all = LiveDiff.pieces(null, busy(2))
        assertEquals(-1, LiveDiff.pick(all, 4, 5).first().strip)
    }

    @Test fun thinKeepsFullAndOffAndMergesShades() {
        val t = LiveDiff.thin(intArrayOf(0xFF0000, 0x000000, 0xFFFFFF, 0x818181, 0x848484), 16)
        assertEquals(0xFF0000, t[0]); assertEquals(0, t[1]); assertEquals(0xFFFFFF, t[2])
        assertEquals(t[3], t[4])
        assertTrue(LiveDiff.thin(busy(3), 16).toSet().size <= 16 * 16 * 16)
    }

    @Test fun aFailedBurstMarksOnlyItsOwnLedsUnknown() {
        val before = IntArray(64 * 64)
        val now = before.copyOf().also { it[5] = 0xFF0000; it[3000] = 0x0000FF }
        val sent = LiveDiff.pick(LiveDiff.pieces(before, now), 1, 0)
        val unsure = LiveDiff.unsure(before, sent)
        assertEquals(1, unsure.count { it == LiveDiff.UNKNOWN })
    }

    @Test fun budgetLearnsWhatFitsAndBacksOffOnFailure() {
        val b = LiveBudget()
        repeat(10) { b.after(b.packets, 300, true, b.packets) } // slow backpack: twice the target time
        assertTrue(b.packets in LiveBudget.MIN..8)
        val before = b.packets
        b.after(b.packets, 2000, false, 100)
        assertTrue(b.packets <= maxOf(LiveBudget.MIN, before / 2))
        repeat(30) { b.after(b.packets, 20, true, b.packets) } // quick one
        assertEquals(LiveBudget.MAX, b.packets)
    }

    @Test fun coloursGetCoarserWhenFramesKeepNotFittingAndComeBack() {
        val b = LiveBudget()
        repeat(6) { b.after(b.packets, 150, true, 500) }
        assertEquals(LiveBudget.COARSE, b.levels)
        repeat(LiveBudget.CALM_BURSTS + 1) { b.after(4, 150, true, 4) }
        assertEquals(LiveBudget.FINE, b.levels)
    }
}
