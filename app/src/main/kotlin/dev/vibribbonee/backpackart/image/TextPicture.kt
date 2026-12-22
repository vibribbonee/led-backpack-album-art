package dev.vibribbonee.backpackart.image

import androidx.annotation.StringRes
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.tr
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** What text does. All but [STILL] are short loops. */
enum class TextEffect(@StringRes private val res: Int) { STILL(R.string.effect_still), SCROLL(R.string.effect_scroll), BLINK(R.string.effect_blink), PULSE(R.string.effect_pulse), WAVE(R.string.effect_wave), TYPE(R.string.effect_type), RAINBOW(R.string.pattern_rainbow), RISE(R.string.effect_rise), WORDS(R.string.effect_words), SNOW(R.string.effect_snow), BUBBLES(R.string.effect_bubbles); val title get() = tr(res) }

/** Typefaces the phone already has, and the games' own 3×5 pixel letters (capitals only). */
enum class TextFont(@StringRes private val res: Int) {
    BOLD(R.string.font_bold), BLACK(R.string.font_black), NARROW(R.string.font_narrow), SERIF(R.string.font_serif),
    MONO(R.string.font_mono), SCRIPT(R.string.font_script), CASUAL(R.string.font_casual), PIXEL(R.string.font_pixel);
    val title get() = tr(res)
    val typeface: Typeface get() = when (this) {
        BLACK -> Typeface.create("sans-serif-black", Typeface.NORMAL)
        NARROW -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
        SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        MONO -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        SCRIPT -> Typeface.create("cursive", Typeface.BOLD)
        CASUAL -> Typeface.create("casual", Typeface.BOLD)
        else -> Typeface.DEFAULT_BOLD
    }
}

enum class TextAlign(@StringRes private val res: Int) { LEFT(R.string.align_left), CENTRE(R.string.align_centre), RIGHT(R.string.align_right); val title get() = tr(res) }

/** Many colours over the letters, as in LOY's "colourful colours" and gradient fills. */
enum class TextFill(@StringRes private val res: Int) { ONE(R.string.fill_one), ROWS(R.string.fill_rows), COLUMNS(R.string.fill_columns), GRADIENT(R.string.fill_gradient); val title get() = tr(res) }

/** Draws text for the panel. The backpack itself has no fonts. */
object TextPicture {
    private const val STEP_MS = 80
    private const val MAX_FRAMES = 110
    /** How long a page stays when text turns pages. */
    const val PAGE_MS = 2500
    private const val MAX_PAGES = 20

    fun draw(text: String, rgb: Int, scroll: Boolean, width: Int, height: Int): PanelPicture =
        if (scroll) moving(text.replace('\n', ' '), rgb, width, height) else still(text, rgb, width, height)

    /** @param size lines this many LEDs tall (16, 24, 32), or null for as large as fits; text that does not fit then turns pages, still only. */
    fun draw(text: String, rgb: Int, effect: TextEffect, width: Int, height: Int, font: TextFont = TextFont.BOLD, align: TextAlign = TextAlign.CENTRE, size: Int? = null): PanelPicture {
        if (effect == TextEffect.SCROLL) return moving(text.replace('\n', ' '), rgb, width, height, font)
        fun still(text: String, rgb: Int, width: Int, height: Int, until: Int = text.length) =
            if (size == null) still(text, rgb, width, height, until, font, align)
            else PanelPicture(width, height, listOf(GifEncoder.Frame(pages(text, rgb, width, height, size, font, align, until)[0], 0)))
        if (size != null && effect == TextEffect.STILL) {
            val all = pages(text, rgb, width, height, size, font, align)
            return PanelPicture(width, height, all.map { GifEncoder.Frame(it, if (all.size > 1) PAGE_MS else 0) })
        }
        val still = still(text, rgb, width, height)
        val px = still.frames[0].rgb
        fun loop(n: Int, ms: Int, frame: (Int) -> IntArray) = PanelPicture(width, height, (0 until n).map { GifEncoder.Frame(frame(it), ms) })
        return when (effect) {
            TextEffect.BLINK -> loop(2, 500) { if (it == 0) px else IntArray(px.size) }
            TextEffect.PULSE -> loop(20, 80) { i -> val l = 0.15f + 0.85f * (1 + cos(i / 20f * 2 * PI).toFloat()) / 2; IntArray(px.size) { Rgb.dim(px[it], l) } }
            TextEffect.WAVE -> loop(20, 80) { i ->
                IntArray(px.size) { at ->
                    val x = at % width
                    val y = at / width + (sin((x * 1.5f / width + i / 20f) * 2 * PI) * height / 20).roundToInt()
                    if (y in 0 until height) px[y * width + x] else 0
                }
            }
            // The letters are drawn in white, so their brightness says how much of the colour to use.
            TextEffect.RAINBOW -> still(text, 0xFFFFFF, width, height).frames[0].rgb.let { mask ->
                loop(24, 80) { i -> IntArray(mask.size) { at -> Rgb.dim(Rgb.hue(((at % width + at / width) * 16 / (width + height)) / 16f - i / 24f), (mask[at] and 255) / 255f) } }
            }
            TextEffect.TYPE -> {
                val ends = text.codePoints().toArray().runningFold(0) { at, c -> at + Character.charCount(c) }
                val step = maxOf(1, ceil(ends.size / 50f).toInt())
                val shown = ends.filterIndexed { i, _ -> i % step == 0 } + text.length
                PanelPicture(width, height, shown.distinct().map { end ->
                    GifEncoder.Frame(if (end == 0) IntArray(px.size) else still(text, rgb, width, height, end).frames[0].rgb, if (end == text.length) 2000 else if (end == 0) 400 else 140)
                })
            }
            // Up from below, a pause, and on out at the top.
            TextEffect.RISE -> {
                val steps = height / 2
                PanelPicture(width, height, (0..steps * 2).map { k ->
                    val dy = height - k * 2 // from one screen below to one above
                    GifEncoder.Frame(IntArray(px.size).also { out ->
                        for (y in 0 until height) { val from = y - dy; if (from in 0 until height) System.arraycopy(px, from * width, out, y * width, width) }
                    }, if (k == steps) 1500 else 60)
                })
            }
            // Flakes falling, or bubbles rising, behind the letters. Each goes round a whole number of times, so it loops.
            TextEffect.SNOW, TextEffect.BUBBLES -> {
                val r = kotlin.random.Random(text.hashCode())
                val n = 32; val snow = effect == TextEffect.SNOW
                val bits = List(if (snow) width / 3 else width / 6) { Triple(r.nextInt(width), r.nextInt(height), 1 + r.nextInt(2)) }
                val colours = intArrayOf(0x2060C0, 0x20A0A0, 0x8040C0, 0x2080F0)
                loop(n, 90) { i ->
                    val out = IntArray(px.size)
                    bits.forEachIndexed { k, (x0, y0, speed) ->
                        val moved = i * speed * height / n
                        val y = (if (snow) y0 + moved else y0 - moved).mod(height)
                        val x = (x0 + if (snow) (sin((i.toFloat() / n + k) * 2 * PI) * 1.5).roundToInt() else 0).mod(width)
                        if (snow) out[y * width + x] = if (speed == 1) 0x606870 else 0xC0C8D0
                        else for (dy in -1..1) for (dx in -1..1) if (dx * dx + dy * dy == 1) {
                            val xx = x + dx; val yy = y + dy
                            if (xx in 0 until width && yy in 0 until height) out[yy * width + xx] = colours[k % colours.size]
                        }
                    }
                    for (at in px.indices) if (px[at] and 0xFFFFFF != 0) out[at] = px[at]
                    out
                }
            }
            // One word at a time, each as large as it fits.
            TextEffect.WORDS -> {
                val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (words.size < 2) still
                else PanelPicture(width, height, words.map { w -> GifEncoder.Frame(still(w, rgb, width, height).frames[0].rgb, 350 + 60 * w.length) } +
                    GifEncoder.Frame(IntArray(px.size), 400))
            }
            else -> still
        }
    }

    /** [p] on a coloured [background]: every dark pixel gets it. */
    fun behind(p: PanelPicture, background: Int): PanelPicture =
        if (background == 0) p else PanelPicture(p.width, p.height, p.frames.map { f -> GifEncoder.Frame(IntArray(f.rgb.size) { i -> if (f.rgb[i] and 0xFFFFFF == 0) background else f.rgb[i] }, f.delayMs) })

    /** [p] turned a quarter clockwise: draw for a screen on its side, then turn, for text that reads top to bottom. */
    fun turn(p: PanelPicture): PanelPicture {
        val w = p.width; val h = p.height
        return PanelPicture(h, w, p.frames.map { f ->
            // the turned picture is h wide and w high; its (x, y) comes from (y, h - 1 - x)
            GifEncoder.Frame(IntArray(w * h) { i -> val x = i % h; val y = i / h; f.rgb[(h - 1 - x) * w + y] }, f.delayMs)
        })
    }

    // Without smoothing, small letters stay readable on so few pixels.
    private fun paint(rgb: Int, size: Float, font: TextFont = TextFont.BOLD) = TextPaint().apply {
        color = Color.BLACK or rgb; textSize = size; typeface = font.typeface; isAntiAlias = size >= 16
    }

    /** Colours spread over the letters by [fill], each LED keeping its brightness. */
    fun fill(p: PanelPicture, fill: TextFill): PanelPicture {
        if (fill == TextFill.ONE) return p
        val w = p.width; val h = p.height
        fun hueAt(i: Int) = when (fill) {
            TextFill.ROWS -> (i / w / 8 % 7) / 7f
            TextFill.COLUMNS -> (i % w / 8 % 7) / 7f
            else -> (i % w + i / w).toFloat() / (w + h)
        }
        return PanelPicture(w, h, p.frames.map { f ->
            GifEncoder.Frame(IntArray(f.rgb.size) { i ->
                val c = f.rgb[i]
                val light = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255)
                if (light == 0) 0 else Rgb.dim(Rgb.hue(hueAt(i)), light / 255f)
            }, f.delayMs)
        })
    }

    /** As large as fits, without breaking words unless it has to. */
    private fun still(text: String, rgb: Int, width: Int, height: Int, until: Int = text.length, font: TextFont = TextFont.BOLD, align: TextAlign = TextAlign.CENTRE): PanelPicture {
        if (font == TextFont.PIXEL) return pixelStill(text, rgb, width, height, until, align)
        // Letters after [until] take their place but stay invisible, so the others do not move.
        val words = if (until == text.length) text else SpannableString(text).apply { setSpan(ForegroundColorSpan(Color.TRANSPARENT), until, text.length, 0) }
        val side = when (align) { TextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL; TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_CENTER }
        fun layout(size: Int) = paint(rgb, size.toFloat(), font).let { p ->
            StaticLayout.Builder.obtain(words, 0, text.length, p, width).setAlignment(side).setIncludePad(false).build()
        }
        val size = (height downTo 8).firstOrNull { s ->
            val p = paint(rgb, s.toFloat(), font)
            text.split(Regex("\\s+")).all { p.measureText(it) <= width } && layout(s).height <= height
        } ?: 8
        return PanelPicture(width, height, listOf(GifEncoder.Frame(pixels(width, height) { c ->
            layout(size).let { c.translate(0f, (height - it.height) / 2f); it.draw(c) }
        }, 0)))
    }

    /**
     * The text at a fixed [size], cut into as many screens as it needs, whole lines each, every one centred.
     * [size] is the height of a line, as in LOY's 16, 24 and 32 fonts: about 8, 5 or 4 letters a line on 64 LEDs.
     * The pixel letters come in whole steps, 4 LEDs wide each per step.
     */
    fun pages(text: String, rgb: Int, width: Int, height: Int, size: Int, font: TextFont = TextFont.BOLD, align: TextAlign = TextAlign.CENTRE, until: Int = text.length): List<IntArray> {
        if (font == TextFont.PIXEL) return pixelPages(text, rgb, width, height, (size / 8).coerceAtLeast(1), align, until)
        val words = if (until == text.length) text else SpannableString(text).apply { setSpan(ForegroundColorSpan(Color.TRANSPARENT), until, text.length, 0) }
        val side = when (align) { TextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL; TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE; else -> Layout.Alignment.ALIGN_CENTER }
        // The letters fill about four fifths of the line, the rest is the gap between lines.
        val layout = StaticLayout.Builder.obtain(words, 0, text.length, paint(rgb, size * 0.8f, font), width).setAlignment(side).setIncludePad(false).build()
        // Lines that fit one screen go together; a line taller than the screen gets one to itself.
        val groups = mutableListOf<IntRange>()
        var first = 0
        for (i in 0 until layout.lineCount) {
            if (i > first && layout.getLineBottom(i) - layout.getLineTop(first) > height) { groups += first until i; first = i }
        }
        groups += first until layout.lineCount
        return groups.take(MAX_PAGES).map { g ->
            val top = layout.getLineTop(g.first); val tall = layout.getLineBottom(g.last) - top
            pixels(width, height) { c ->
                c.clipRect(0, 0, width, height)
                c.translate(0f, (height - tall) / 2f - top)
                c.clipRect(0, top, width, top + tall)
                layout.draw(c)
            }
        }
    }

    internal fun pixelPages(text: String, rgb: Int, width: Int, height: Int, scale: Int, align: TextAlign, until: Int): List<IntArray> {
        val words = text.uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val perLine = maxOf(1, (width + scale) / (4 * scale))
        val lines = mutableListOf<String>()
        for (w in words) for (piece in w.chunked(perLine)) {
            val joined = lines.lastOrNull()?.let { "$it $piece" }
            if (joined != null && joined.length <= perLine) lines[lines.size - 1] = joined else lines += piece
        }
        if (lines.isEmpty()) lines += ""
        val perPage = maxOf(1, (height + scale) / (6 * scale))
        var shown = until
        return lines.chunked(perPage).take(MAX_PAGES).map { page ->
            val s = dev.vibribbonee.backpackart.play.Screen(width, height)
            var top = (height - (page.size * 6 * scale - scale)) / 2
            for (l in page) {
                val w = (l.length * 4 - 1) * scale
                val left = when (align) { TextAlign.LEFT -> 0; TextAlign.RIGHT -> width - w; else -> (width - w) / 2 }
                l.forEachIndexed { k, ch -> if (shown-- > 0) s.text(ch.toString(), left + k * 4 * scale, top, rgb, scale) }
                shown--
                top += 6 * scale
            }
            s.pixels.copyOf()
        }
    }

    class Line(val text: String, val rgb: Int, val share: Float)

    /** Single lines below each other, each as large as its [Line.share] of the height and the width allow. */
    fun lines(all: List<Line>, width: Int, height: Int) = PanelPicture(width, height, listOf(GifEncoder.Frame(pixels(width, height) { c ->
        var top = 0f
        for (l in all) { centred(c, l.text, l.rgb, 0f, top, width.toFloat(), height * l.share); top += height * l.share }
    }, 0)))

    /** Two texts side by side with a line between them. */
    fun halves(left: String, right: String, leftRgb: Int, rightRgb: Int, width: Int, height: Int) =
        PanelPicture(width, height, listOf(GifEncoder.Frame(pixels(width, height) { c ->
            val half = width / 2f
            // One size for both, fitted to the longer as if all 8s: a 1 is not bigger than an 8, nor a 9 than a 10.
            val size = fit("8".repeat(maxOf(left.length, right.length)), half - 1, height.toFloat())
            centred(c, left, leftRgb, 0f, 0f, half - 1, height.toFloat(), size)
            centred(c, right, rightRgb, half + 1, 0f, half - 1, height.toFloat(), size)
            c.drawRect(half - 1, height * 0.2f, half + 1, height * 0.8f, paint(0x606060, 8f))
        }, 0)))

    /** The biggest text size at which [text] fits in [w] × [h]. */
    private fun fit(text: String, w: Float, h: Float): Float {
        val box = android.graphics.Rect()
        return (h.toInt() * 2 downTo 6).firstOrNull { s -> paint(0, s.toFloat()).let { it.getTextBounds(text, 0, text.length, box); box.width() <= w - 2 && box.height() <= h - 4 } }?.toFloat() ?: 6f
    }

    private fun centred(c: Canvas, text: String, rgb: Int, x: Float, y: Float, w: Float, h: Float, size: Float = fit(text, w, h)) {
        val box = android.graphics.Rect()
        val p = paint(rgb, size).also { it.getTextBounds(text, 0, text.length, box) }
        c.drawText(text, x + (w - box.width()) / 2 - box.left, y + (h - box.height()) / 2 - box.top, p)
    }

    /** The pixel letters, as big as fits: words wrap, and lines are 6 LEDs apart per size step. */
    private fun pixelStill(text: String, rgb: Int, width: Int, height: Int, until: Int, align: TextAlign): PanelPicture {
        val words = text.uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun wrap(scale: Int): List<String>? {
            val lines = mutableListOf<String>()
            for (w in words) {
                if ((w.length * 4 - 1) * scale > width) return null
                val joined = lines.lastOrNull()?.let { "$it $w" }
                if (joined != null && (joined.length * 4 - 1) * scale <= width) lines[lines.size - 1] = joined else lines += w
            }
            return lines.takeIf { it.size * 6 * scale - scale <= height }
        }
        val scale = (8 downTo 1).firstOrNull { wrap(it) != null } ?: 1
        val lines = wrap(scale) ?: words
        val s = dev.vibribbonee.backpackart.play.Screen(width, height)
        var top = (height - (lines.size * 6 * scale - scale)) / 2
        var shown = until
        for (l in lines) {
            val w = (l.length * 4 - 1) * scale
            val left = when (align) { TextAlign.LEFT -> 0; TextAlign.RIGHT -> width - w; else -> (width - w) / 2 }
            l.forEachIndexed { k, c -> if (shown-- > 0) s.text(c.toString(), left + k * 4 * scale, top, rgb, scale) }
            shown-- // the space between lines
            top += 6 * scale
        }
        return PanelPicture(width, height, listOf(GifEncoder.Frame(s.pixels.copyOf(), 0)))
    }

    private fun moving(text: String, rgb: Int, width: Int, height: Int, font: TextFont = TextFont.BOLD): PanelPicture {
        if (font == TextFont.PIXEL) {
            val scale = maxOf(1, height * 6 / 10 / 5)
            val t = text.uppercase(); val textW = (t.length * 4 - 1) * scale
            val way = width + textW
            val step = maxOf(scale, ceil(way / MAX_FRAMES.toFloat()).toInt())
            return PanelPicture(width, height, (0 until way step step).map { x ->
                val s = dev.vibribbonee.backpackart.play.Screen(width, height); s.text(t, width - x, (height - 5 * scale) / 2, rgb, scale)
                GifEncoder.Frame(s.pixels.copyOf(), STEP_MS)
            })
        }
        val p = paint(rgb, height * 0.6f, font)
        val way = width + ceil(p.measureText(text)).toInt()
        val step = maxOf(2, ceil(way / MAX_FRAMES.toFloat()).toInt())
        val y = height / 2f - (p.ascent() + p.descent()) / 2
        return PanelPicture(width, height, (0 until way step step).map { x ->
            GifEncoder.Frame(pixels(width, height) { it.drawText(text, (width - x).toFloat(), y, p) }, STEP_MS)
        })
    }

    private fun pixels(width: Int, height: Int, draw: (Canvas) -> Unit): IntArray {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(b).apply { drawColor(Color.BLACK); draw(this) }
        return IntArray(width * height).also { b.getPixels(it, 0, width, 0, 0, width, height); b.recycle() }.also { for (i in it.indices) it[i] = it[i] and 0xFFFFFF }
    }
}
