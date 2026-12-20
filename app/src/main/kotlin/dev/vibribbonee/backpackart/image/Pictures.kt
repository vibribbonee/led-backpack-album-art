package dev.vibribbonee.backpackart.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import dev.vibribbonee.backpackart.protocol.Ystp
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt

/** A picture already scaled to the panel. One frame means still. Colours are what the user sees, before gamma. */
class PanelPicture(val width: Int, val height: Int, val frames: List<GifEncoder.Frame>) {
    val animated get() = frames.size > 1
    fun first() = PanelPicture(width, height, frames.take(1))

    fun gif() = GifEncoder.encode(width, height, frames)

    companion object {
        const val LED_GAMMA = 1.6f
        private const val MAX_GAIN = 1.8f
        fun black(width: Int, height: Int) = PanelPicture(width, height, listOf(GifEncoder.Frame(IntArray(width * height), 0)))
    }

    /**
     * The file that goes to the backpack. Stills keep full colour; animations share 256. A still with few colours
     * (text, a drawing, a clock) goes as a GIF without losing any, which is a fraction of the size and so sends in
     * one or two packets instead of thirteen.
     */
    fun encode(gamma: Float): ByteArray {
        val p = darkened(gamma)
        val first = p.frames[0].rgb
        if (animated) return p.gif()
        if (first.all { it == first[0] }) return Ystp.solid(width, height, first[0])
        val full = Ystp.still(width, height, first)
        if (!fewColours(first)) return full
        val gif = p.gif()
        return if (gif.size < full.size) gif else full
    }

    private fun fewColours(rgb: IntArray): Boolean {
        val seen = HashSet<Int>()
        for (c in rgb) if (seen.add(c and 0xFFFFFF) && seen.size > 256) return false
        return true
    }

    /**
     * Roughly how [gamma] looks on the LEDs, for a phone screen. LEDs show mid-tones too bright, which [LED_GAMMA]
     * makes up for: at that setting the panel looks like the original, below it paler, above it deeper.
     */
    fun asSeen(gamma: Float) = if (gamma == LED_GAMMA) this else darkened(gamma / LED_GAMMA)

    /**
     * Stretches brightness so the darkest parts are black and the brightest full, ignoring the outermost 1%.
     * All colours and frames change alike, which keeps hues and does not flicker. Limited, so a black cover stays black.
     */
    fun stretched(): PanelPicture {
        val count = IntArray(256)
        for (f in frames) for (c in f.rgb) count[(c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29 shr 8]++
        val edge = frames.size * width * height / 100
        fun from(steps: IntProgression): Int { var seen = 0; for (i in steps) { seen += count[i]; if (seen > edge) return i }; return steps.last }
        var low = from(0..255).coerceAtMost(64); val high = from(255 downTo 0)
        val gain = (255f / (high - low).coerceAtLeast(1)).coerceAtMost(MAX_GAIN)
        // The brightest part never gets darker. Otherwise one flat colour, all of it "darkest", would turn black.
        low = low.coerceAtMost((high * (1 - 1 / gain)).toInt()).coerceAtLeast(0)
        if (low == 0 && gain <= 1f) return this
        return mapped { ((it - low) * gain).roundToInt().coerceIn(0, 255) }
    }

    fun sameAs(o: PanelPicture) = width == o.width && height == o.height && frames.size == o.frames.size &&
        frames.indices.all { frames[it].delayMs == o.frames[it].delayMs && frames[it].rgb.contentEquals(o.frames[it].rgb) }

    /** For a display of another size. Keeps the whole picture, with black bars if the shape differs. */
    fun resized(w: Int, h: Int): PanelPicture {
        if (w == width && h == height) return this
        val scale = minOf(w.toFloat() / width, h.toFloat() / height)
        val left = (w - width * scale) / 2; val top = (h - height * scale) / 2
        fun from(at: Int, start: Float, size: Int) = ((at - start) / scale).let { a -> a.toInt() until maxOf(a.toInt() + 1, ((at + 1 - start) / scale).roundToInt()).coerceAtMost(size) }
        return PanelPicture(w, h, frames.map { f ->
            GifEncoder.Frame(IntArray(w * h) { i ->
                val x = i % w; val y = i / w
                if (x < left.toInt() || y < top.toInt() || x >= w - left.toInt() || y >= h - top.toInt()) return@IntArray 0
                var r = 0; var g = 0; var b = 0; var n = 0
                for (sy in from(y, top, height)) for (sx in from(x, left, width)) {
                    val c = f.rgb[sy * width + sx]; r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255; n++
                }
                if (n == 0) 0 else (r / n shl 16) or (g / n shl 8) or (b / n)
            }, f.delayMs)
        })
    }

    /** Quarter turns clockwise. Displays that are not square only turn upside down. */
    fun turned(quarters: Int): PanelPicture {
        val turn = quarters.mod(4).let { if (width != height && it % 2 == 1) 0 else it }
        if (turn == 0) return this
        return PanelPicture(width, height, frames.map { f ->
            GifEncoder.Frame(IntArray(f.rgb.size) { i ->
                val x = i % width; val y = i / width
                when (turn) {
                    1 -> f.rgb[(height - 1 - x) * width + y]
                    2 -> f.rgb[f.rgb.size - 1 - i]
                    else -> f.rgb[x * width + width - 1 - y]
                }
            }, f.delayMs)
        })
    }

    fun darkened(gamma: Float): PanelPicture {
        return mapped { ((it / 255f).pow(gamma) * 255).roundToInt() }
    }

    private fun mapped(change: (Int) -> Int): PanelPicture {
        val table = IntArray(256, change)
        return PanelPicture(width, height, frames.map { f ->
            GifEncoder.Frame(IntArray(f.rgb.size) { i ->
                val c = f.rgb[i]
                (table[c shr 16 and 255] shl 16) or (table[c shr 8 and 255] shl 8) or table[c and 255]
            }, f.delayMs)
        })
    }
}

/** Turns bitmaps, GIFs and videos into [PanelPicture]s. */
class Pictures(private val width: Int, private val height: Int, private val crop: Boolean, private val scaling: Scaling, private val autoContrast: Boolean = false) {
    private fun panel(frames: List<GifEncoder.Frame>) = PanelPicture(width, height, frames).let { if (autoContrast) it.stretched() else it }

    fun still(bitmap: Bitmap) = panel(listOf(GifEncoder.Frame(scale(bitmap), 0)))

    /** Any image file. GIFs keep their animation; null when Android cannot read it. */
    fun decode(data: ByteArray): PanelPicture? {
        val delays = GifTiming.delays(data)
        if (delays.size > 1) animatedGif(data, delays)?.let { return it }
        return try {
            still(ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data))) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                if (scaling != Scaling.PIXEL || info.size.width > 4096) d.setTargetSampleSize(maxOf(1, minOf(info.size.width / (width * 2), info.size.height / (height * 2))))
            })
        } catch (_: Exception) { null }
    }

    private fun animatedGif(data: ByteArray, delays: List<Int>): PanelPicture? {
        val drawn = ArrayList<IntArray>()
        val times = gifFrames(data, delays, MAX_FRAMES * 3) { drawn += scale(it) } ?: return null
        return moving(drawn.mapIndexed { i, px -> GifEncoder.Frame(px, times[i]) })
    }

    // Cutting a long one off would make it jump when it starts over.
    private fun moving(frames: List<GifEncoder.Frame>) = panel(LoopFinder.shorten(frames, MAX_FRAMES / 2, MAX_FRAMES))

    /** The part of each frame that [place] says. */
    fun arrange(clip: Clip, place: Placement): PanelPicture {
        val frames = clip.frames.mapIndexed { i, b -> GifEncoder.Frame(placed(b, place), clip.delays[i]) }
        return if (frames.size == 1) panel(listOf(GifEncoder.Frame(frames[0].rgb, 0))) else moving(frames)
    }

    private fun placed(source: Bitmap, place: Placement): IntArray {
        var b = source
        var k = place.scale(Placement.Sizes(b.width, b.height, width, height))
        if (scaling != Scaling.PIXEL) while (k <= 0.5f && b.width > 1 && b.height > 1) { b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true); k *= 2 }
        // Halving an odd size loses a pixel, so work from the size it has now.
        k = place.scale(Placement.Sizes(b.width, b.height, width, height))
        val panel = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(panel).apply {
            drawColor(Color.BLACK)
            translate(width / 2f, height / 2f); rotate(place.turns * 90f); scale(k, k); translate(-place.x * b.width, -place.y * b.height)
            drawBitmap(b, 0f, 0f, Paint().apply { isFilterBitmap = scaling != Scaling.PIXEL })
        }
        return finish(panel)
    }

    fun video(resolver: ContentResolver, uri: Uri): PanelPicture? = MediaMetadataRetriever().use { r ->
        resolver.openFileDescriptor(uri, "r")!!.use { r.setDataSource(it.fileDescriptor) }
        val length = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
        minOf(length, LONGEST_MS).let { frames(r, it, step(it)) }
    }

    /** A short loop out of a looping video in memory. Short, because it is sent while the song is already playing. */
    fun loop(data: ByteArray, smooth: Boolean = false): PanelPicture? {
        val step = if (smooth) MIN_FRAME_MS else COVER_FRAME_MS
        val frames = ArrayList<GifEncoder.Frame>()
        VideoFrames.read(data, LONGEST_LOOP_MS, step) { frames += GifEncoder.Frame(scale(it), step) }
        return if (frames.isEmpty()) null else panel(LoopFinder.shorten(frames, 3000 / step, 6000 / step))
    }

    private fun frames(r: MediaMetadataRetriever, length: Long, step: Int): PanelPicture? {
        val frames = (0 until length step step.toLong()).mapNotNull { ms ->
            r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, width * 4, height * 4)
                ?.let { b -> GifEncoder.Frame(scale(b), step).also { b.recycle() } }
        }
        return if (frames.isEmpty()) null else panel(frames)
    }

    /** Scales in halves first: one big jump to 64 pixels would skip most of the source. */
    private fun scale(source: Bitmap): IntArray {
        var b = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
        val ratio = width.toFloat() / height
        val src = if (!crop) Rect(0, 0, b.width, b.height) else {
            val w = minOf(b.width, (b.height * ratio).roundToInt()).coerceAtLeast(1)
            val h = minOf(b.height, (b.width / ratio).roundToInt()).coerceAtLeast(1)
            Rect((b.width - w) / 2, (b.height - h) / 2, (b.width + w) / 2, (b.height + h) / 2)
        }
        val fit = minOf(width.toFloat() / src.width(), height.toFloat() / src.height())
        val w = (src.width() * fit).roundToInt().coerceIn(1, width)
        val h = (src.height() * fit).roundToInt().coerceIn(1, height)
        var cw = src.width(); var ch = src.height()
        b = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.BLACK); drawBitmap(b, src, Rect(0, 0, cw, ch), null) }
        }
        if (scaling != Scaling.PIXEL) while (cw >= w * 2 && ch >= h * 2) { cw /= 2; ch /= 2; b = Bitmap.createScaledBitmap(b, cw, ch, true) }
        val panel = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(panel).apply {
            drawColor(Color.BLACK)
            val x = (width - w) / 2; val y = (height - h) / 2
            drawBitmap(b, Rect(0, 0, b.width, b.height), Rect(x, y, x + w, y + h), Paint().apply { isFilterBitmap = scaling != Scaling.PIXEL })
        }
        // One that has the panel's size already was made for it.
        return finish(panel, source.width != width || source.height != height)
    }

    private fun finish(panel: Bitmap, sharper: Boolean = true) =
        IntArray(width * height).also { panel.getPixels(it, 0, width, 0, 0, width, height); panel.recycle() }
            .let { if (sharper && scaling == Scaling.SHARP) sharpen(it, width, height) else it }
            .also { for (i in it.indices) it[i] = it[i] and 0xFFFFFF }

    companion object {
        private const val COVER_FRAME_MS = 125
        private const val LONGEST_LOOP_MS = 30_000L
        /** About ten seconds, and a few hundred KB: what Bluetooth can move in a reasonable time. */
        private const val MAX_FRAMES = 120
        const val LONGEST_MS = 15_000L
        /** Time between frames for a clip of [long] ms: smooth when short, never more than [MAX_FRAMES] frames. */
        fun step(long: Long) = maxOf(MIN_FRAME_MS, ((long / MAX_FRAMES + 9) / 10 * 10).toInt())
    }
}
