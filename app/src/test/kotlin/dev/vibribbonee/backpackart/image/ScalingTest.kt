package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScalingTest {
    @Test fun `flat areas stay as they are`() {
        val flat = IntArray(64) { 0x204060 }
        assertArrayEquals(flat, sharpen(flat, 8, 8))
    }

    @Test fun `edges get more contrast, within range`() {
        val edge = IntArray(64) { if (it % 8 < 4) 0x404040 else 0xF0F0F0 }
        val out = sharpen(edge, 8, 8)
        assertTrue(out[3] and 255 < 0x40)
        assertEquals(0xFFFFFF, out[4])
        assertEquals(0x404040, out[0])
    }

    @Test fun `the preview follows the contrast`() {
        val grey = PanelPicture(1, 1, listOf(GifEncoder.Frame(intArrayOf(0x808080), 0)))
        fun seen(gamma: Float) = grey.asSeen(gamma).frames[0].rgb[0] and 255
        assertEquals(0x80, seen(PanelPicture.LED_GAMMA))
        assertTrue(seen(1f) > 0x80)
        assertTrue(seen(2.6f) < 0x80)
    }

    @Test fun `auto contrast widens dull covers and leaves the rest`() {
        fun cover(vararg grey: Int) = PanelPicture(10, 10, listOf(GifEncoder.Frame(IntArray(100) { grey[it * grey.size / 100] * 0x10101 }, 0)))
        val dull = cover(60, 180).stretched().frames[0].rgb
        assertEquals(0, dull[0] and 255)
        assertTrue(dull[99] and 255 > 200)
        val full = cover(0, 255)
        assertTrue(full.stretched() === full)
        assertEquals(0, cover(0, 0).stretched().frames[0].rgb[0])
        assertTrue(cover(60).stretched().frames[0].rgb[0] and 255 >= 60) // one flat colour does not go black
    }
}
