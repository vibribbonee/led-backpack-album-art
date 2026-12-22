package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadesTest {
    private fun ramp() = PanelPicture(64, 64, listOf(GifEncoder.Frame(IntArray(64 * 64) { i -> (i % 64 * 4).let { v -> v shl 16 or (v shl 8) or v } }, 100)))

    @Test fun fourShadesOnlyAndDarkStaysDark() {
        val p = Shades.GREEN.apply(ramp())
        val used = p.frames[0].rgb.toSet()
        assertTrue(used.size in 3..4)
        assertTrue(used.all { it in Shades.GREEN.colours!! })
        assertEquals(Shades.GREEN.colours!![0], p.frames[0].rgb[0])
        assertEquals(Shades.GREEN.colours!![3], p.frames[0].rgb[63])
        assertEquals(100, p.frames[0].delayMs)
    }

    @Test fun allLeavesItAlone() { val r = ramp(); assertSame(r, Shades.ALL.apply(r)) }
}
