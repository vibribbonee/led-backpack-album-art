package dev.vibribbonee.backpackart.image

/** Reads only the frame delays from a GIF; Android's decoder draws frames but does not report them. */
object GifTiming {
    /** Delay of each frame in ms, or empty if this is not a readable GIF. */
    fun delays(b: ByteArray): List<Int> {
        val out = ArrayList<Int>()
        fun u(i: Int) = b[i].toInt() and 0xFF
        try {
            if (b.size < 13 || String(b, 0, 3, Charsets.US_ASCII) != "GIF") return emptyList()
            var at = 13
            if (u(10) and 0x80 != 0) at += 3 shl ((u(10) and 7) + 1)
            var delay = 100
            while (true) when (u(at)) {
                0x21 -> {
                    if (u(at + 1) == 0xF9) {
                        val cs = u(at + 4) or (u(at + 5) shl 8)
                        delay = if (cs < 2) 100 else cs * 10 // browsers treat 0 and 1 as 10 fps too
                    }
                    at += 2
                    while (u(at) != 0) at += u(at) + 1
                    at++
                }
                0x2C -> {
                    val flags = u(at + 9)
                    at += 10
                    if (flags and 0x80 != 0) at += 3 shl ((flags and 7) + 1)
                    at++
                    while (u(at) != 0) at += u(at) + 1
                    at++
                    out += delay; delay = 100
                }
                else -> return out
            }
        } catch (_: IndexOutOfBoundsException) {
            return out // truncated file: the frames found so far are still usable
        }
    }
}
