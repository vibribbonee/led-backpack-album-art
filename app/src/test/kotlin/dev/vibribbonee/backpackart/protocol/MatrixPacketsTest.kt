package dev.vibribbonee.backpackart.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalTime

class MatrixPacketsTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02x".format(it) }

    @Test fun `a live picture is like the one the vendor app sends`() {
        val m = MatrixPackets.live(IntArray(1024) { 0x112233 }).single()
        assertEquals(3081, m.size)
        assertEquals("09 0c 00 00 00 00 30 00 00 11 22 33", hex(m.copyOf(12)))
    }

    @Test fun `a long GIF goes in blocks that each carry the whole length and checksum`() {
        val gif = ByteArray(13000) { it.toByte() }
        val (a, b) = MatrixPackets.stored(gif)
        assertEquals(12288 + 15, a.size); assertEquals(712 + 15, b.size)
        assertEquals("0f 30 03 00 00 c8 32 00 00", hex(a.copyOf(9)))
        assertEquals("d7 02 03 00 02 c8 32 00 00", hex(b.copyOf(9)))
        assertArrayEquals(a.copyOfRange(9, 15), b.copyOfRange(9, 15))
        assertArrayEquals(gif, a.drop(15).toByteArray() + b.drop(15))
    }

    @Test fun `small commands`() {
        assertEquals("08 00 01 80 0c 05 09 00", hex(MatrixPackets.hello(LocalTime.of(12, 5, 9))))
        assertEquals("05 00 04 80 64", hex(MatrixPackets.brightness(400)))
        assertEquals("05 00 07 01 00", hex(MatrixPackets.power(false)))
        assertEquals("05 00 04 01 03", hex(MatrixPackets.drawing(true)))
    }

    @Test fun `answers are matched to what was sent`() {
        val live = MatrixPackets.live(IntArray(1024))[0]
        assertEquals(1, MatrixPackets.status(byteArrayOf(5, 0, 0, 0, 1), live))
        assertNull(MatrixPackets.status(byteArrayOf(5, 0, 4, 1, 1), live)) // of the drawing command before it
        assertEquals(32 to 32, MatrixPackets.size(byteArrayOf(11, 0, 1, 0x80.toByte(), 0x81.toByte(), 0)))
    }
}
