package dev.vibribbonee.backpackart.image

import dev.vibribbonee.backpackart.protocol.Packets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternTest {
    @Test fun `every pattern moves, fits both displays and loops without a jump`() {
        for (p in Pattern.entries) for (size in listOf(64, 32)) {
            val all = p.draw(0x2070FF, size, size).frames.map { it.rgb }
            assertTrue("$p moves", all.distinctBy { it.contentHashCode() }.size > all.size / 3)
            fun change(a: IntArray, b: IntArray) = a.indices.sumOf { i -> (0..16 step 8).sumOf { s -> Math.abs((a[i] shr s and 255) - (b[i] shr s and 255)) } }
            val steps = all.zipWithNext(::change)
            assertTrue("$p at $size: end to start ${change(all.last(), all.first())}, most between frames ${steps.max()}", change(all.last(), all.first()) <= steps.max() * 1.3)
        }
    }

    @Test fun `is small enough to show without saving it`() {
        val large = Pattern.entries.associateWith { it.draw(0x2070FF, 64, 64).encode(1.6f).size }
        assertTrue(large.toString(), large.values.all { it <= Packets.MAX_PREVIEW })
    }

    @Test fun `goes round the colour wheel`() {
        assertEquals(listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFF0000), listOf(0f, 1 / 3f, 2 / 3f, 1f).map { c -> dev.vibribbonee.backpackart.image.Rgb.hue(c).let { rgb -> listOf(16, 8, 0).fold(0) { a, s -> a or ((if ((rgb shr s and 255) > 250) 255 else if ((rgb shr s and 255) < 5) 0 else 128) shl s) } } })
    }
}
