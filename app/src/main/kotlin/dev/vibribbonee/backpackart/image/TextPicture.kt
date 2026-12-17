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
