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
}
