package dev.vibribbonee.backpackart.image

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Pictures made of a few large numbers. */
object Faces {
    fun clock(now: LocalDateTime, hours24: Boolean, date: Boolean, rgb: Int, width: Int, height: Int): PanelPicture {
        val time = now.format(DateTimeFormatter.ofPattern(if (hours24) "HH:mm" else "h:mm"))
        val day = if (date) now.format(DateTimeFormatter.ofPattern("EEE d")) else null
        return TextPicture.lines(listOfNotNull(TextPicture.Line(time, rgb, if (date) 0.62f else 1f), day?.let { TextPicture.Line(it, dim(rgb), 0.38f) }), width, height)
    }

    fun score(left: Int, right: Int, leftRgb: Int, rightRgb: Int, width: Int, height: Int) =
        TextPicture.halves(left.toString(), right.toString(), leftRgb, rightRgb, width, height)

    private fun dim(rgb: Int) = (rgb shr 1) and 0x7F7F7F
}
