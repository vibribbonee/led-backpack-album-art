package dev.vibribbonee.backpackart.image

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.FileDescriptor

/**
 * Plays a video from start to end and hands out a frame every so often. MediaMetadataRetriever is simpler, but returns
 * the first frame over and over for videos that come in fragments, as Apple's do.
 */
internal object VideoFrames {
    private const val WAIT_US = 10_000L
    private const val GIVE_UP_NS = 20_000_000_000L

    /** Calls [use] with the frame shown at 0, [step], 2 x [step]... up to [length], in milliseconds. */
    fun read(data: ByteArray, length: Long, step: Int, use: (Bitmap) -> Unit) = read({ it.setDataSource(Memory(data)) }, 0, length, step, Int.MAX_VALUE, use)

    /** The same for a file, from [start] on. Frames are at most [most] pixels across, which is much quicker for big videos. */
    fun read(file: FileDescriptor, start: Long, length: Long, step: Int, most: Int, use: (Bitmap) -> Unit) = read({ it.setDataSource(file) }, start, length, step, most, use)

    private fun read(source: (MediaExtractor) -> Unit, start: Long, length: Long, step: Int, most: Int, use: (Bitmap) -> Unit) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            source(extractor)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("video/") } ?: return
            extractor.selectTrack(track)
            // Times count from the first frame, which is not always at 0.
            val origin = extractor.sampleTime
            if (start > 0) extractor.seekTo(origin + start * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val format = extractor.getTrackFormat(track)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!).also { codec = it }
            c.configure(format, null, null, 0); c.start()
            val info = MediaCodec.BufferInfo()
            var fed = false; var next = start
            val until = System.nanoTime() + GIVE_UP_NS
            while (next < start + length && System.nanoTime() < until) {
                if (!fed) c.dequeueInputBuffer(WAIT_US).let { i ->
                    if (i < 0) return@let
                    val n = extractor.readSampleData(c.getInputBuffer(i)!!, 0)
                    if (n < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true }
                    else { c.queueInputBuffer(i, 0, n, extractor.sampleTime, 0); extractor.advance() }
                }
                val o = c.dequeueOutputBuffer(info, WAIT_US)
                if (o < 0) continue
                if (info.size > 0) {
                    if ((info.presentationTimeUs - origin) / 1000 >= next) {
                        c.getOutputImage(o)?.let { image -> val b = bitmap(image, most); image.close(); use(b); b.recycle() }
                        next += step
                    }
                }
                c.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        } finally {
            codec?.let { runCatching { it.stop() }; it.release() }
            extractor.release()
        }
    }

    /** Video stores brightness per pixel and colour per four. These are the usual factors for HD video. */
    private fun bitmap(image: Image, most: Int): Bitmap {
        val r = image.cropRect
        // Every so many pixels, when that is plenty.
        val skip = maxOf(1, maxOf(r.width(), r.height()) / most)
        val w = r.width() / skip; val h = r.height() / skip
        val (py, pu, pv) = image.planes
        val y = py.buffer; val u = pu.buffer; val v = pv.buffer
        val px = IntArray(w * h)
        for (row in 0 until h) for (col in 0 until w) {
            val sx = col * skip + r.left; val sy = row * skip + r.top
            val light = 1.164f * ((y.get(sy * py.rowStride + sx * py.pixelStride).toInt() and 255) - 16)
            val at = (sy / 2) * pu.rowStride + (sx / 2) * pu.pixelStride
            val cb = (u.get(at).toInt() and 255) - 128
            val cr = (v.get((sy / 2) * pv.rowStride + (sx / 2) * pv.pixelStride).toInt() and 255) - 128
            fun part(f: Float) = f.toInt().coerceIn(0, 255)
            px[row * w + col] = (255 shl 24) or (part(light + 1.793f * cr) shl 16) or (part(light - 0.213f * cb - 0.533f * cr) shl 8) or part(light + 2.112f * cb)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private class Memory(private val data: ByteArray) : MediaDataSource() {
        override fun getSize() = data.size.toLong()
        override fun readAt(at: Long, to: ByteArray, offset: Int, size: Int): Int {
            if (at >= data.size) return -1
            return minOf(size, data.size - at.toInt()).also { System.arraycopy(data, at.toInt(), to, offset, it) }
        }
        override fun close() = Unit
    }
}
