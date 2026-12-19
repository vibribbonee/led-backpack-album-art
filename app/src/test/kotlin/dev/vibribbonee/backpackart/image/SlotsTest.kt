package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SlotsTest {
    @Test fun answersFollowTheReelsAndJackpotsHappen() {
        val answers = (0 until 300).map { ChancePicture.roll(Chance.SLOTS, Random(it)).answer }
        assertEquals(setOf("JACKPOT", "TWO OF A KIND", "NO LUCK"), answers.toSet())
        assertTrue(answers.count { it == "JACKPOT" } in 30..90)
    }

    @Test fun fitsAPreview() {
        val sizes = (0 until 20).map { ChancePicture.roll(Chance.SLOTS, Random(it)).picture.encode(1.6f).size }
        assertTrue(sizes.toString(), sizes.all { it <= dev.vibribbonee.backpackart.protocol.Packets.MAX_PREVIEW })
    }
}
