package dev.vibribbonee.backpackart.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil

/** Draws text for the panel. The backpack itself has no fonts. */
object TextPicture {
    private const val STEP_MS = 80
    private const val MAX_FRAMES = 110

    fun draw(text: String, rgb: Int, scroll: Boolean, width: Int, height: Int): PanelPicture =
        if (scroll) moving(text.replace('\n', ' '), rgb, width, height) else still(text, rgb, width, height)

    // Without smoothing, small letters stay readable on so few pixels.
    private fun paint(rgb: Int, size: Float) = TextPaint().apply {
        color = Color.BLACK or rgb; textSize = size; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = size >= 16
    }

    /** As large as fits, without breaking words unless it has to. */
    private fun still(text: String, rgb: Int, width: Int, height: Int): PanelPicture {
        fun layout(size: Int) = paint(rgb, size.toFloat()).let { p ->
            StaticLayout.Builder.obtain(text, 0, text.length, p, width).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
        }
        val size = (height downTo 8).firstOrNull { s ->
            val p = paint(rgb, s.toFloat())
            text.split(Regex("\\s+")).all { p.measureText(it) <= width } && layout(s).height <= height
        } ?: 8
        return PanelPicture(width, height, listOf(GifEncoder.Frame(pixels(width, height) { c ->
            layout(size).let { c.translate(0f, (height - it.height) / 2f); it.draw(c) }
        }, 0)))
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
            centred(c, left, leftRgb, 0f, 0f, half - 1, height.toFloat())
            centred(c, right, rightRgb, half + 1, 0f, half - 1, height.toFloat())
            c.drawRect(half - 1, height * 0.2f, half + 1, height * 0.8f, paint(0x606060, 8f))
        }, 0)))

    private fun centred(c: Canvas, text: String, rgb: Int, x: Float, y: Float, w: Float, h: Float) {
        val box = android.graphics.Rect()
        val p = (h.toInt() * 2 downTo 6).firstNotNullOfOrNull { s ->
            paint(rgb, s.toFloat()).takeIf { it.getTextBounds(text, 0, text.length, box); box.width() <= w - 2 && box.height() <= h - 4 }
        } ?: paint(rgb, 6f).also { it.getTextBounds(text, 0, text.length, box) }
        c.drawText(text, x + (w - box.width()) / 2 - box.left, y + (h - box.height()) / 2 - box.top, p)
    }

    private fun moving(text: String, rgb: Int, width: Int, height: Int): PanelPicture {
        val p = paint(rgb, height * 0.6f)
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
