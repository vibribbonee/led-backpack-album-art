package dev.vibribbonee.backpackart.image

/** Two moving pictures made into one, each in its own time: split in two, or one over the other. */
object Zones {
    const val STRIP = 16
    private const val MAX_FRAMES = 120

    /** [picture] should be square, [STRIP] rows shorter than the screen; [strip] the full width and [STRIP] high. */
    fun stack(picture: PanelPicture, strip: PanelPicture, width: Int, height: Int): PanelPicture {
        val left = (width - picture.width) / 2
        val top = (height - STRIP - picture.height).coerceAtLeast(0) / 2
        return merge(picture, strip, width, height) { a, b ->
            val px = IntArray(width * height)
            for (y in 0 until picture.height) for (x in 0 until picture.width) {
                val xx = left + x; val yy = top + y
                if (xx in 0 until width && yy in 0 until height - STRIP) px[yy * width + xx] = a[y * picture.width + x]
            }
            for (y in 0 until minOf(STRIP, strip.height)) for (x in 0 until minOf(width, strip.width)) px[(height - STRIP + y) * width + x] = b[y * strip.width + x]
            px
        }
    }

    /** [front] where it is lit, over [back] dimmed to [shade] so the front stays readable. Both full size. */
    fun over(front: PanelPicture, back: PanelPicture, shade: Float = 0.35f): PanelPicture =
        merge(front, back, front.width, front.height) { a, b ->
            IntArray(a.size) { i ->
                if (a[i] and 0xFFFFFF != 0) a[i]
                else { val c = b[i]; ((c shr 16 and 255) * shade).toInt() shl 16 or (((c shr 8 and 255) * shade).toInt() shl 8) or ((c and 255) * shade).toInt() }
            }
        }

    /** Frames at every moment either picture changes, long enough for the longer to go round once. */
    private fun merge(a: PanelPicture, b: PanelPicture, width: Int, height: Int, paint: (IntArray, IntArray) -> IntArray): PanelPicture {
        fun at(p: PanelPicture, t: Long): IntArray {
            val total = p.frames.sumOf { it.delayMs.toLong() }.coerceAtLeast(1)
            var left = t % total
            for (f in p.frames) { if (left < f.delayMs) return f.rgb; left -= f.delayMs }
            return p.frames.last().rgb
        }
        fun length(p: PanelPicture) = if (p.frames.size < 2) 0L else p.frames.sumOf { it.delayMs.toLong() }
        fun changes(p: PanelPicture, until: Long): List<Long> {
            if (p.frames.size < 2) return emptyList()
            val list = mutableListOf<Long>(); var t = 0L
            while (t < until) for (f in p.frames) { list += t; t += f.delayMs; if (t >= until) break }
            return list
        }
        val until = maxOf(length(a), length(b))
        val times = (changes(a, until) + changes(b, until) + 0L).distinct().sorted().take(MAX_FRAMES)
        return PanelPicture(width, height, times.mapIndexed { i, t ->
            GifEncoder.Frame(paint(at(a, t), at(b, t)), ((times.getOrElse(i + 1) { if (until > t) until else t + 1000 }) - t).toInt().coerceAtLeast(20))
        })
    }
}
