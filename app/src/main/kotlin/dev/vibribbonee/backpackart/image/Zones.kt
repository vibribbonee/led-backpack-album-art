package dev.vibribbonee.backpackart.image

/** Two moving pictures made into one, each in its own time: split in two, or one over the other. */
object Zones {
    const val STRIP = 16
    private const val MAX_FRAMES = 120

    /** [picture] should be square, [STRIP] rows shorter than the screen; [strip] the full width and [STRIP] high, below it or, with [above], on top. */
    fun stack(picture: PanelPicture, strip: PanelPicture, width: Int, height: Int, above: Boolean = false): PanelPicture {
        val left = (width - picture.width) / 2
        val gap = (height - STRIP - picture.height).coerceAtLeast(0) / 2
        val pictureTop = if (above) STRIP + gap else gap
        val stripTop = if (above) 0 else height - STRIP
        return merge(picture, strip, width, height) { a, b ->
            val px = IntArray(width * height)
            for (y in 0 until picture.height) for (x in 0 until picture.width) {
                val xx = left + x; val yy = pictureTop + y
                if (xx in 0 until width && yy in 0 until height && (yy < stripTop || yy >= stripTop + STRIP)) px[yy * width + xx] = a[y * picture.width + x]
            }
            for (y in 0 until minOf(STRIP, strip.height)) for (x in 0 until minOf(width, strip.width)) px[(stripTop + y) * width + x] = b[y * strip.width + x]
            px
        }
    }

    /** [front] where it is lit, over [back] dimmed to [shade] so the front stays readable. Both full size. */
    fun over(front: PanelPicture, back: PanelPicture, shade: Float = 0.35f): PanelPicture =
        merge(front, back, front.width, front.height) { a, b ->
            IntArray(a.size) { i ->
                if (a[i] and 0xFFFFFF != 0) a[i]
                else Rgb.dim(b[i], shade)
            }
        }

    /** Where each of up to four pictures goes in [grid]: two side by side, three or four in quarters. */
    fun cells(count: Int, width: Int, height: Int): List<IntArray> =
        if (count <= 2) listOf(intArrayOf(0, 0, width / 2, height), intArrayOf(width / 2, 0, width - width / 2, height)).take(count.coerceAtLeast(1))
        else listOf(intArrayOf(0, 0, width / 2, height / 2), intArrayOf(width / 2, 0, width - width / 2, height / 2),
            intArrayOf(0, height / 2, width / 2, height - height / 2), intArrayOf(width / 2, height / 2, width - width / 2, height - height / 2)).take(count)

    /** [parts] made to [cells]' sizes, each moving in its own time, as one picture. */
    fun grid(parts: List<PanelPicture>, width: Int, height: Int): PanelPicture {
        val at = cells(parts.size, width, height)
        return mergeAll(parts, width, height) { frames ->
            val px = IntArray(width * height)
            frames.forEachIndexed { i, f ->
                val (cx, cy, cw, ch) = at[i]; val p = parts[i]
                // Centred in its cell when it is smaller.
                val ox = cx + (cw - p.width) / 2; val oy = cy + (ch - p.height) / 2
                for (y in 0 until p.height) for (x in 0 until p.width) {
                    val xx = ox + x; val yy = oy + y
                    if (xx in cx until cx + cw && yy in cy until cy + ch) px[yy * width + xx] = f[y * p.width + x]
                }
            }
            px
        }
    }

    private fun merge(a: PanelPicture, b: PanelPicture, width: Int, height: Int, paint: (IntArray, IntArray) -> IntArray) =
        mergeAll(listOf(a, b), width, height) { paint(it[0], it[1]) }

    /** Frames at every moment any picture changes, long enough for the longest to go round once. */
    private fun mergeAll(pictures: List<PanelPicture>, width: Int, height: Int, paint: (List<IntArray>) -> IntArray): PanelPicture {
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
        val until = pictures.maxOf { length(it) }
        val times = (pictures.flatMap { changes(it, until) } + 0L).distinct().sorted().take(MAX_FRAMES)
        return PanelPicture(width, height, times.mapIndexed { i, t ->
            GifEncoder.Frame(paint(pictures.map { at(it, t) }), ((times.getOrElse(i + 1) { if (until > t) until else t + 1000 }) - t).toInt().coerceAtLeast(20))
        })
    }
}
