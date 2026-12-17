package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.random.Random

class GifTest {
    /** Java's own GIF reader, reached by reflection because Android's compile classpath leaves it out. */
    private class JavaGif(gif: ByteArray) {
        private val io = Class.forName("javax.imageio.ImageIO")
        private val type = Class.forName("javax.imageio.ImageReader")
        private val reader = (io.getMethod("getImageReadersByFormatName", String::class.java).invoke(null, "gif") as Iterator<*>).next()
        init {
            val input = io.getMethod("createImageInputStream", Any::class.java).invoke(null, ByteArrayInputStream(gif) as InputStream)
            type.getMethod("setInput", Any::class.java).invoke(reader, input)
        }
        val count get() = type.getMethod("getNumImages", Boolean::class.java).invoke(reader, true) as Int
        fun rgb(frame: Int, w: Int, h: Int): IntArray {
            val img = type.getMethod("read", Int::class.java).invoke(reader, frame)!!
            val get = Class.forName("java.awt.image.BufferedImage").getMethod("getRGB", Int::class.java, Int::class.java)
            return IntArray(w * h) { get.invoke(img, it % w, it / w) as Int and 0xFFFFFF }
        }
    }

    private fun roundTrip(w: Int, h: Int, frames: List<GifEncoder.Frame>, tolerance: Int) {
        val gif = GifEncoder.encode(w, h, frames)
        assertEquals(frames.map { it.delayMs }, GifTiming.delays(gif))
        val read = JavaGif(gif)
        assertEquals(frames.size, read.count)
        frames.forEachIndexed { n, f ->
            val got = read.rgb(n, w, h)
            for (i in f.rgb.indices) {
                val c = got[i]
                for (s in listOf(16, 8, 0)) {
                    val d = kotlin.math.abs((c shr s and 255) - (f.rgb[i] shr s and 255))
                    assertTrue("frame $n pixel $i off by $d", d <= tolerance)
                }
            }
        }
    }

    @Test fun flatColoursAreExact() =
        roundTrip(64, 64, List(3) { n -> GifEncoder.Frame(IntArray(4096) { if (it % 64 < 20 * n) 0xFF0000 else 0x0000FF }, 100) }, 0)

    @Test fun singleColour() = roundTrip(64, 64, listOf(GifEncoder.Frame(IntArray(4096), 100)), 0)

    @Test fun gradientStaysClose() =
        roundTrip(64, 64, listOf(GifEncoder.Frame(IntArray(4096) { (it % 64 * 4 shl 16) or (it / 64 * 4 shl 8) }, 50)), 24)

    /** Noise overflows the code table, which is where home-made encoders usually break. */
    @Test fun noiseFillsTheCodeTable() {
        val r = Random(1); val colours = IntArray(200) { r.nextInt(0x1000000) }
        val px = IntArray(16384) { colours[r.nextInt(200)] }
        val got = JavaGif(GifEncoder.encode(128, 128, listOf(GifEncoder.Frame(px, 100)))).rgb(0, 128, 128)
        val worst = px.indices.maxOf { i -> listOf(16, 8, 0).maxOf { kotlin.math.abs((px[i] shr it and 255) - (got[i] shr it and 255)) } }
        assertTrue("off by $worst", worst <= 8)
    }

    @Test fun notAGif() {
        assertEquals(emptyList<Int>(), GifTiming.delays(ByteArray(40)))
        assertEquals(emptyList<Int>(), GifTiming.delays("GIF89a".toByteArray()))
    }
}
