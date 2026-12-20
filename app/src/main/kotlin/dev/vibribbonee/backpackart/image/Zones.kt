package dev.vibribbonee.backpackart.image

/** The screen split in two: a picture on top, a strip of text under it, each moving in its own time. */
object Zones {
    const val STRIP = 16
    private const val MAX_FRAMES = 120

    /** [picture] should be square, [STRIP] rows shorter than the screen; [strip] the full width and [STRIP] high. */
    fun stack(picture: PanelPicture, strip: PanelPicture, width: Int, height: Int): PanelPicture {
        val left = (width - picture.width) / 2
        val top = (height - STRIP - picture.height).coerceAtLeast(0) / 2
        fun at(p: PanelPicture, t: Long): IntArray {
            val total = p.frames.sumOf { it.delayMs.toLong() }.coerceAtLeast(1)
            var left = t % total
            for (f in p.frames) { if (left < f.delayMs) return f.rgb; left -= f.delayMs }
            return p.frames.last().rgb
        }
        fun changes(p: PanelPicture, until: Long): List<Long> {
            if (p.frames.size < 2) return emptyList()
            val list = mutableListOf<Long>(); var t = 0L
            while (t < until) for (f in p.frames) { list += t; t += f.delayMs; if (t >= until) break }
            return list
        }
        fun length(p: PanelPicture) = if (p.frames.size < 2) 0L else p.frames.sumOf { it.delayMs.toLong() }
        // Long enough for the longer of the two to go round once.
        val until = maxOf(length(picture), length(strip))
        val times = (changes(picture, until) + changes(strip, until) + 0L).distinct().sorted().take(MAX_FRAMES)
        val frames = times.mapIndexed { i, t ->
            val px = IntArray(width * height)
            val a = at(picture, t)
            for (y in 0 until picture.height) for (x in 0 until picture.width) {
                val xx = left + x; val yy = top + y
                if (xx in 0 until width && yy in 0 until height - STRIP) px[yy * width + xx] = a[y * picture.width + x]
            }
            val b = at(strip, t)
            for (y in 0 until minOf(STRIP, strip.height)) for (x in 0 until minOf(width, strip.width)) px[(height - STRIP + y) * width + x] = b[y * strip.width + x]
            GifEncoder.Frame(px, ((times.getOrElse(i + 1) { if (until > t) until else t + 1000 }) - t).toInt().coerceAtLeast(20))
        }
        return PanelPicture(width, height, frames)
    }
}
