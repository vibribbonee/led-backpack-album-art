package dev.vibribbonee.backpackart.protocol

import java.time.LocalTime
import java.util.zip.CRC32

/** Messages for LED panels that normally use iPixel Color. See docs/PANEL.md. */
object MatrixPackets {
    const val BLOCK = 12288
    private val SIZES = mapOf(
        0x80 to (64 to 64), 0x81 to (32 to 32), 0x82 to (32 to 16), 0x83 to (64 to 16), 0x84 to (96 to 16), 0x85 to (64 to 20),
        0x86 to (128 to 32), 0x87 to (144 to 16), 0x88 to (192 to 16), 0x89 to (48 to 24), 0x8A to (64 to 32), 0x8B to (96 to 32),
        0x8C to (128 to 32), 0x8D to (96 to 32), 0x8E to (160 to 32), 0x8F to (192 to 32), 0x90 to (256 to 32), 0x91 to (320 to 32),
        0x92 to (384 to 32), 0x93 to (448 to 32),
    )

    /** A picture that is shown without being stored. Wait for an answer after each block. */
    fun live(rgb: IntArray): List<ByteArray> {
        val bytes = ByteArray(rgb.size * 3) { (rgb[it / 3] shr (16 - 8 * (it % 3))).toByte() }
        return blocks(bytes) { part, first -> le(part.size + 9, 2) + byteArrayOf(0, 0, if (first) 0 else 2) + le(BLOCK, 4) + part }
    }

    /** A GIF of exactly the panel's size, which the panel keeps and plays by itself. */
    fun stored(gif: ByteArray): List<ByteArray> {
        val sum = CRC32().apply { update(gif) }.value.toInt()
        return blocks(gif) { part, first ->
            le(part.size + 15, 2) + byteArrayOf(3, 0, if (first) 0 else 2) + le(gif.size, 4) + le(sum, 4) + byteArrayOf(2, 0) + part
        }
    }

    /** Sets the clock. The panel answers with its type. */
    fun hello(now: LocalTime) = byteArrayOf(8, 0, 1, 0x80.toByte(), now.hour.toByte(), now.minute.toByte(), now.second.toByte(), 0)
    fun brightness(percent: Int) = byteArrayOf(5, 0, 4, 0x80.toByte(), percent.coerceIn(1, 100).toByte())
    fun power(on: Boolean) = byteArrayOf(5, 0, 7, 1, if (on) 1 else 0)
    /** Without this, a stored GIF keeps playing over live pictures. What is on show stays, both ways. */
    /** On clears the screen: some panels ignore the variant that keeps it (3) and let their own program paint over live pictures. */
    fun drawing(on: Boolean) = byteArrayOf(5, 0, 4, 1, if (on) 1 else 2)
    /** Out of drawing, and back to what is stored on the panel. */
    fun ownProgram() = byteArrayOf(5, 0, 4, 1, 0)

    fun isHello(answer: ByteArray) = answer.size > 5 && answer[2].toInt() == 1 && answer[3] == 0x80.toByte()
    /** Width and height, or null for a type nobody has described. */
    fun size(answer: ByteArray) = SIZES[answer[4].toInt() and 255]

    /** How [block] went: 0 refused, 1 go on, 2 no space, 3 complete. Null when it answers something else. */
    fun status(answer: ByteArray, block: ByteArray): Int? =
        if (answer.size == 5 && answer[0].toInt() == 5 && answer[2] == block[2] && answer[3] == block[3]) answer[4].toInt() else null

    private fun blocks(data: ByteArray, frame: (ByteArray, Boolean) -> ByteArray) =
        (data.indices step BLOCK).map { frame(data.copyOfRange(it, minOf(data.size, it + BLOCK)), it == 0) }
    private fun le(n: Int, size: Int) = ByteArray(size) { (n ushr (8 * it)).toByte() }
}
