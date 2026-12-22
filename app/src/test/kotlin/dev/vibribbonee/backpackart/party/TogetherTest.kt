package dev.vibribbonee.backpackart.party

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The host's lines, heard by a joined phone: pictures once, then each step shows that phone's own copy. */
class TogetherTest {
    private val shown = mutableListOf<Int?>()
    private var copied: Pair<Long, List<ByteArray>>? = null
    private fun hear(line: String) = Together.heard(line, { id, files -> copied = id to files }, { shown += it })

    private val round = Together.Round(42, "Party", listOf(5, 3, 9), listOf(byteArrayOf(1), byteArrayOf(2, 2), byteArrayOf(3)), 10_000)

    @Test fun picturesFirstThenItFollowsTheSteps() {
        for (l in Together.lines(round)) assertTrue(hear(l))
        assertEquals(42L, copied!!.first)
        assertEquals(listOf(1, 2, 2, 3), copied!!.second.flatMap { it.toList() }.map { it.toInt() })
        assertEquals(Together.Follow.Copying(0, 3), Together.following.value)
        // A step before the copies are on the backpack is remembered, then shown once they are.
        hear(Together.step(round, 1))
        assertEquals(emptyList<Int?>(), shown)
        Together.ready(42, listOf(60, 61, 62)) { shown += it }
        assertEquals(listOf<Int?>(61), shown)
        assertEquals(Together.Follow.Playing, Together.following.value)
        hear(Together.step(round, 2)); hear(Together.step(round, 0))
        assertEquals(listOf<Int?>(61, 62, 60), shown)
        hear(Together.STOP)
        assertEquals(null, shown.last()); assertEquals(null, Together.following.value)
    }

    @Test fun anOldRoundAndOtherLinesAreLeftAlone() {
        for (l in Together.lines(round)) hear(l)
        Together.ready(41, listOf(1, 2, 3)) { shown += it } // not this round
        hear("K 41 0")
        assertEquals(emptyList<Int?>(), shown)
        assertFalse(hear("C abc")); assertFalse(hear("Y 1")); assertFalse(hear("Q 1 2"))
        assertTrue(hear("L 7 9999 10")) // too many pictures: taken, but ignored
        assertTrue(hear("J 7 0 !!notbase64"))
    }

    @After fun reset() { Together.left { } }
}
