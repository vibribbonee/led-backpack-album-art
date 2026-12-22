package dev.vibribbonee.backpackart.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Games
import dev.vibribbonee.backpackart.play.LiveGames

/** Icons of our own, for games the standard set has nothing for: filled shapes and lines on 24 × 24. */
private fun drawn(fill: String = "", line: String = "", width: Float = 2.4f): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        val ink = SolidColor(Color.Black)
        if (fill.isNotEmpty()) addPath(addPathNodes(fill), fill = ink)
        if (line.isNotEmpty()) addPath(addPathNodes(line), stroke = ink, strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()

private fun disc(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"
private fun block(x: Float, y: Float, w: Float, h: Float = w) = "M$x ${y}h${w}v${h}h-${w}z"

private val TicTacToe = drawn(line = "M4 4l6 6M10 4l-6 6" + disc(16.5f, 16.5f, 3.5f))
private val FourInARow = drawn(disc(4.5f, 19.5f, 2.3f) + disc(9.5f, 14.5f, 2.3f) + disc(14.5f, 9.5f, 2.3f) + disc(19.5f, 4.5f, 2.3f))
private val FourLights = drawn(disc(7f, 7f, 4f) + disc(17f, 7f, 4f) + disc(7f, 17f, 4f) + disc(17f, 17f, 4f))
private val Draughts = drawn(disc(12f, 12f, 4f), disc(12f, 12f, 8.5f))
private val Stones = drawn(disc(8.5f, 8.5f, 5.5f), disc(16.5f, 16.5f, 4.3f), 2f)
private val DotsAndBoxes = drawn(disc(5f, 5f, 2f) + disc(19f, 5f, 2f) + disc(5f, 19f, 2f) + disc(19f, 19f, 2f), "M5 5H19M5 5V19M5 19H19", 2f)
private val Maze = drawn(line = "M20 20H4V4H20V15.5H8.5V8.5H15")
private val TwoCards = drawn(block(3f, 5.5f, 8f, 13f), "M14.2 6.7h5.6v10.6h-5.6z")
private val Bricks = drawn(block(3.5f, 6f, 5f) + block(9.5f, 6f, 5f) + block(15.5f, 6f, 5f) + block(9.5f, 12f, 5f))
private val Snake = drawn(disc(19f, 6f, 2.4f), "M4 18h11.5a3 3 0 0 0 0-6h-7a3 3 0 0 1 0-6H17", 3f)

internal val Games.icon get() = if (this == Games.TETRIS) Bricks else Snake

internal val LiveGames.icon get() = with(Icons.Filled) {
    when (this@icon) {
        LiveGames.REACTION -> Bolt; LiveGames.QUICK_DRAW -> TouchApp; LiveGames.TUG_OF_WAR -> Icons.AutoMirrored.Filled.CompareArrows; LiveGames.CYCLES -> TwoWheeler
        LiveGames.TIC_TAC_TOE -> TicTacToe; LiveGames.FOUR_IN_A_ROW -> FourInARow; LiveGames.SIMON -> FourLights; LiveGames.COLOUR_WORDS -> FormatColorText
        LiveGames.TARGETS -> Adjust; LiveGames.MAZE -> Maze; LiveGames.STAR_SWARM -> RocketLaunch; LiveGames.HOT_COLD -> Thermostat
        LiveGames.REVERSI -> Contrast; LiveGames.CHECKERS -> Draughts; LiveGames.GO -> Stones; LiveGames.DOTS_AND_BOXES -> DotsAndBoxes
        LiveGames.SHOOTING_RANGE -> GpsFixed; LiveGames.SHAKE_RACE -> Vibration; LiveGames.RAISE_DRAW -> BackHand
        LiveGames.CANVAS -> Brush; LiveGames.TILE_HOP -> Dashboard; LiveGames.RALLY -> SportsTennis; LiveGames.CODE_BREAKER -> Password; LiveGames.WORD_GUESS -> Abc
        LiveGames.HANGMAN -> QuestionMark; LiveGames.LOOKOUT -> PersonSearch; LiveGames.COLOUR_HUNT -> PhotoCamera; LiveGames.EVENING -> EmojiEvents
        LiveGames.SPOT_THE_DIFFERENCE -> Visibility; LiveGames.MEMORY -> TwoCards; LiveGames.PIXEL_GUESS -> BlurOn; LiveGames.SLIDING_PUZZLE -> Extension
        LiveGames.EFFECT -> AutoAwesome; LiveGames.SIGNS -> Icons.AutoMirrored.Filled.DirectionsBike; LiveGames.WHACK -> Hardware
        LiveGames.RHYTHM -> GraphicEq; LiveGames.CHAIRS -> Chair; LiveGames.MIRROR -> Flip
        LiveGames.LIFE -> Grain; LiveGames.EIGHTS -> Style; LiveGames.SEA_BATTLE -> DirectionsBoat; LiveGames.SAND -> HourglassBottom
    }
}

internal val MakeTool.icon get() = with(Icons.Filled) {
    when (this@icon) {
        MakeTool.FILE -> Image; MakeTool.TEXT -> TextFields; MakeTool.DRAW -> Draw; MakeTool.LIBRARY -> PhotoLibrary; MakeTool.LIGHT -> AutoAwesome
        MakeTool.CLOCK -> Schedule; MakeTool.SIGNS -> Icons.AutoMirrored.Filled.DirectionsBike; MakeTool.SCORE -> Scoreboard; MakeTool.TIMER -> Timer
        MakeTool.FUN -> Casino; MakeTool.QR -> QrCode2; MakeTool.SAVED -> Backpack
    }
}

/** The Make pages' small actions. */
internal object ToolSymbols {
    val CAMERA = Icons.Filled.PhotoCamera
    val REMOVE = Icons.Filled.Close
    val UNDO = Icons.AutoMirrored.Filled.Undo
    val CLEAR = Icons.Filled.DeleteOutline
    val FILL = Icons.Filled.FormatColorFill
    val FLIP = Icons.Filled.Flip
}
