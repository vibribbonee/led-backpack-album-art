package dev.vibribbonee.backpackart.image

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Part of a file, small enough to keep in memory while the user arranges it. A still has one frame. */
class Clip(val frames: List<Bitmap>, val delays: List<Int>)

/** A file the user picked, from which parts can be read. Blocking; use it off the main thread. */
class Media private constructor(private val resolver: ContentResolver, private val uri: Uri, /** As it was, or null for a video. */ val file: ByteArray?, /** In milliseconds, 0 for a still. */ val length: Long, private val all: Clip?) {
    val moving get() = length > 0

    /** One frame, to look at while choosing. */
    fun at(start: Long): Bitmap? = if (all != null) all.frames[indexAt(start)] else retriever { it.frame(start) }

    /** @param step time between frames of a video */
    fun part(start: Long, long: Long, step: Int): Clip? {
        if (all != null) {
            if (!moving) return all
            val from = indexAt(start); val to = indexAt(start + long - 1).coerceAtLeast(from)
            return Clip(all.frames.subList(from, to + 1), all.delays.subList(from, to + 1))
        }
        val frames = ArrayList<Bitmap>()
        runCatching { resolver.openFileDescriptor(uri, "r")!!.use { VideoFrames.read(it.fileDescriptor, start, long, step, VIDEO) { b -> frames += b.copy(Bitmap.Config.ARGB_8888, false) } } }
        // Some videos only the slower way can read.
        if (frames.isEmpty()) retriever { r -> (start until minOf(length, start + long) step step.toLong()).mapNotNull { r.frame(it) } }?.let { frames += it }
        return if (frames.isEmpty()) null else Clip(frames, frames.map { step })
    }

    private fun indexAt(ms: Long): Int { var t = 0L; all!!.delays.forEachIndexed { i, d -> t += d; if (ms < t) return i }; return all.delays.lastIndex }

    private fun <T> retriever(use: (MediaMetadataRetriever) -> T): T? = runCatching { MediaMetadataRetriever().use { r -> resolver.openFileDescriptor(uri, "r")!!.use { r.setDataSource(it.fileDescriptor) }; use(r) } }.getOrNull()
    private fun MediaMetadataRetriever.frame(ms: Long) = getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, VIDEO, VIDEO)

    companion object {
        private const val VIDEO = 256
        private const val MOST_FRAMES = 360
        private const val BIGGEST_IMAGE = 64L * 1024 * 1024

        /** Not every app that hands out files says what they are, so what is no picture may still be a video. */
        fun open(resolver: ContentResolver, uri: Uri): Media? =
            (if (resolver.getType(uri)?.startsWith("video/") == true) null else runCatching { image(resolver, uri) }.getOrNull())
                ?: runCatching { video(resolver, uri) }.getOrNull()

        private fun video(resolver: ContentResolver, uri: Uri): Media? {
            val length = MediaMetadataRetriever().use { r ->
                resolver.openFileDescriptor(uri, "r")!!.use { r.setDataSource(it.fileDescriptor) }
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } ?: return null
            return Media(resolver, uri, null, length.coerceAtLeast(1), null)
        }

        private fun image(resolver: ContentResolver, uri: Uri): Media? {
            // A long video would not fit in memory.
            if ((resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0) > BIGGEST_IMAGE) return null
            val data = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val delays = GifTiming.delays(data)
            val gif = if (delays.size > 1) {
                val frames = ArrayList<Bitmap>()
                // Many frames have to be smaller to fit in memory.
                val size = if (delays.size > 60) 192f else 384f
                gifFrames(data, delays, MOST_FRAMES) { b -> frames += smaller(b, size) }?.let { Clip(frames, it) }
            } else null
            val clip = gif ?: Clip(listOf(still(data, 1024)), listOf(0))
            return Media(resolver, uri, data, if (clip.frames.size > 1) clip.delays.sumOf { it.toLong() } else 0, clip)
        }

        /** A photo read at about [most] pixels across, never at full size: a phone photo is too big to hold many of. */
        fun still(data: ByteArray, most: Int): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data))) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / most))
        }

        /** [still], from a file the user picked; null when it cannot be read. */
        fun still(resolver: ContentResolver, uri: Uri, most: Int): Bitmap? =
            runCatching { resolver.openInputStream(uri)?.use { it.readBytes() }?.let { still(it, most) } }.getOrNull()

        /** Always a copy, as [b] is used again for the next frame. */
        private fun smaller(b: Bitmap, most: Float): Bitmap {
            val k = minOf(1f, most / maxOf(b.width, b.height))
            return if (k == 1f) b.copy(Bitmap.Config.ARGB_8888, false) else Bitmap.createScaledBitmap(b, (b.width * k).roundToInt().coerceAtLeast(1), (b.height * k).roundToInt().coerceAtLeast(1), true)
        }
    }
}

/** Frames closer together than this are more than the panel can be fed. */
internal const val MIN_FRAME_MS = 80

/**
 * Draws the frames of a GIF in order, each into the same bitmap. Leaves out those that follow too soon, keeping the overall speed.
 * @return how long each frame it gave to [use] shows, or null when Android cannot read it
 */
@Suppress("DEPRECATION") // Movie is the only built-in way to draw a GIF at a chosen moment
internal fun gifFrames(data: ByteArray, delays: List<Int>, most: Int, use: (Bitmap) -> Unit): List<Int>? {
    val movie = Movie.decodeByteArray(data, 0, data.size) ?: return null
    if (movie.width() <= 0 || movie.height() <= 0) return null
    val bitmap = Bitmap.createBitmap(movie.width(), movie.height(), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val out = ArrayList<Int>()
    var start = 0; var carried = 0
    for (d in delays) {
        carried += d
        if (carried >= MIN_FRAME_MS) {
            movie.setTime(start)
            canvas.drawColor(Color.BLACK)
            movie.draw(canvas, 0f, 0f)
            use(bitmap); out += carried
            carried = 0
        }
        start += d
        if (out.size >= most) break
    }
    // Time of frames left out at the end.
    if (carried > 0 && out.isNotEmpty()) out[out.lastIndex] += carried
    bitmap.recycle()
    return out.ifEmpty { null }
}
