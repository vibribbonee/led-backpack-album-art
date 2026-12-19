package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/** What the phone gives a game. Players are 0 and 1. */
sealed interface Input {
    /** A thumb on a player's half of the screen, and off again. */
    data class Down(val player: Int) : Input
    data class Up(val player: Int) : Input
    /** A tap on the phone's copy of the backpack, in LEDs. */
    data class Touch(val x: Int, val y: Int, val player: Int = 0) : Input
    /** A numbered button: a turn (0 left, 1 right) or a colour. */
    data class Button(val player: Int, val button: Int) : Input
    /** How far the phone turned since last time, in radians: aiming. */
    data class Aim(val dx: Float, val dy: Float, val player: Int = 0) : Input
    /** Which way is down, from the phone's gravity sensor, in m/s². */
    data class Tilt(val x: Float, val y: Float, val player: Int = 0) : Input
    /** A shake of a player's phone, in m/s² above still. */
    data class Shake(val player: Int, val amount: Float) : Input
    /** The Start button on the phone's intro card. */
    data object Start : Input
}

/** Which buttons the phone shows. */
/** [STICK] is a thumb joystick on the screen; it sends [Input.Tilt] as if the phone leaned that way. */
enum class Controls { HALVES, TOUCH, TURNS, COLOURS, AIM, TILT, STICK, SHAKE, RAISE, DRAW }

/** A game the phone runs and draws on the backpack. No Android in it, so each can be tested on its own. */
abstract class LiveGame(protected val random: Random) {
    abstract fun input(e: Input, now: Long)
    open fun tick(now: Long) {}
    abstract fun draw(s: Screen)
    /** What a player's own half of the phone says, for games played on halves. */
    open fun feedback(player: Int): Feedback? = null
    /** Who won: 0 or 1, -1 for a draw or the end of a game for one; null while it is on. */
    open fun result(): Int? = null
}

/** A player's half of the phone: their score, and what just happened to them. */
data class Feedback(val score: Int, val news: News = News.NONE)
enum class News { NONE, HOLD, READY, POINT, EARLY, MISSED, WON, LOST }

/** The usual news in a game to [FIRST_TO_WIN] points, where [round] won the last round and [fault] lost it by being early. */
internal fun duelNews(player: Int, score: IntArray, round: Int, fault: Int, showing: Boolean) = Feedback(score[player], when {
    score.any { it >= FIRST_TO_WIN } -> if (score[player] >= FIRST_TO_WIN) News.WON else News.LOST
    !showing -> News.NONE
    fault == player -> News.EARLY
    round == player -> News.POINT
    else -> News.MISSED
})

internal const val FIRST_TO_WIN = 5

/** How a game is set up before it starts. */
data class Setup(val vsPhone: Boolean = false, val tricky: Boolean = true, /** Explain it on the backpack first. */ val intro: Boolean = true, /** For party games: this phone and the ones that joined. */ val players: Int = 1, /** Players sharing this phone, for games played on its halves or corners. */ val seats: Int = 2)

/** Where taps go for a game played by tapping: [cols] × [rows] cells of [cell] LEDs from the top left. */
data class TapGrid(val cols: Int, val rows: Int, val cellW: Int, val cellH: Int = cellW) {
    fun centre(col: Int, row: Int) = Input.Touch(col * cellW + cellW / 2, row * cellH + cellH / 2)
}

enum class LiveGames(val controls: Controls, /** For the backpack. */ val name16: String, val intro: List<String>, val canVsPhone: Boolean = false, val hasTricks: Boolean = false, /** Whether [hasTricks] starts on. */ val tricksOn: Boolean = true, val grid: TapGrid? = null, val canPass: Boolean = false, /** Each player needs a phone of their own: see party mode. */ val party: Boolean = false, /** How many can share one phone. */ val seats: Int = 2, val make: (Random, Setup, Long) -> LiveGame) {
    REACTION(Controls.HALVES, "REACTION", listOf("TAP YOUR HALF", "ON GREEN", "TOO EARLY LOSES"), hasTricks = true, seats = 4, make = { r, s, t -> ReactionDuel(r, s.tricky, t, s.seats) }),
    QUICK_DRAW(Controls.HALVES, "QUICK DRAW", listOf("BOTH THUMBS", "DOWN. LIFT ON", "DRAW!"), hasTricks = true, seats = 4, make = { r, s, t -> QuickDraw(r, s.tricky, t, s.seats) }),
    TUG_OF_WAR(Controls.HALVES, "TUG OF WAR", listOf("TAP YOUR HALF", "FAST TO PULL", "THE ROPE"), seats = 4, make = { r, s, t -> TugOfWar(r, t, s.seats) }),
    CYCLES(Controls.TURNS, "LIGHT CYCLES", listOf("TURN LEFT OR", "RIGHT", "AVOID THE WALLS"), canVsPhone = true, make = { r, s, t -> LightCycles(r, s.vsPhone, t) }),
    TIC_TAC_TOE(Controls.TOUCH, "TIC TAC TOE", listOf("TAP A SQUARE", "THREE IN A ROW", "WINS"), canVsPhone = true, grid = TapGrid(3, 3, 21), make = { r, s, _ -> TicTacToe(r, s.vsPhone) }),
    FOUR_IN_A_ROW(Controls.TOUCH, "FOUR IN A ROW", listOf("TAP A COLUMN", "FOUR IN A LINE", "WINS"), canVsPhone = true, grid = TapGrid(7, 1, 9, 64), make = { r, s, _ -> FourInARow(r, s.vsPhone) }),
    SIMON(Controls.COLOURS, "SIMON SAYS", listOf("WATCH THE", "COLOURS THEN", "REPEAT THEM"), hasTricks = true, tricksOn = false, make = { r, s, t -> Simon(r, false, t, hard = s.tricky) }),
    COLOUR_WORDS(Controls.COLOURS, "COLOUR WORDS", listOf("PRESS THE INK", "COLOUR", "NOT THE WORD"), make = { r, _, t -> Simon(r, true, t) }),
    TARGETS(Controls.AIM, "TARGETS", listOf("POINT THE PHONE", "TO AIM", "TAP TO SHOOT"), make = { r, _, t -> Targets(r, t) }),
    MAZE(Controls.TILT, "MAZE", listOf("TILT THE PHONE", "TO ROLL", "FIND THE EXIT"), hasTricks = true, tricksOn = false, make = { r, s, t -> Maze(r, t, hard = s.tricky) }),
    REVERSI(Controls.TOUCH, "REVERSI", listOf("FLIP DISCS", "BETWEEN YOURS", "MOST WINS"), canVsPhone = true, grid = TapGrid(8, 8, 8), make = { r, s, _ -> Reversi(r, s.vsPhone) }),
    CHECKERS(Controls.TOUCH, "CHECKERS", listOf("TAP A PIECE", "THEN A SQUARE", "JUMPS A MUST"), canVsPhone = true, grid = TapGrid(8, 8, 8), make = { r, s, _ -> Checkers(r, s.vsPhone) }),
    GO(Controls.TOUCH, "GO", listOf("SURROUND", "STONES TO TAKE", "TWO PASSES END"), canVsPhone = true, grid = TapGrid(9, 9, 7), canPass = true, make = { r, s, _ -> Go(r, s.vsPhone) }),
    DOTS_AND_BOXES(Controls.TOUCH, "DOTS AND BOXES", listOf("TAP A LINE", "CLOSE A BOX TO", "GO AGAIN"), canVsPhone = true, grid = TapGrid(16, 16, 4), make = { r, s, _ -> DotsAndBoxes(r, s.vsPhone) }),
    SHOOTING_RANGE(Controls.AIM, "SHOOTING RANGE", listOf("POINT YOUR PHONE", "TO AIM", "TAP TO SHOOT"), party = true, make = { r, s, t -> ShootingRange(r, s.players, t) }),
    SHAKE_RACE(Controls.SHAKE, "SHAKE RACE", listOf("SHAKE YOUR PHONE", "TO FILL YOUR BAR", "FIRST TO THE TOP"), party = true, make = { r, s, t -> ShakeRace(r, s.players, t) }),
    RAISE_DRAW(Controls.RAISE, "RAISE DRAW", listOf("POINT PHONES DOWN", "RAISE IT ON", "DRAW!"), party = true, make = { r, s, t -> RaiseDraw(r, s.players, t) }),
    CANVAS(Controls.DRAW, "DRAW TOGETHER", listOf("DRAW ON YOUR", "PHONE, EVERYONE", "ON ONE PICTURE"), hasTricks = true, tricksOn = false, party = true, make = { r, s, t -> Canvas(r, s.tricky, t) }),
    BATTLEBALL(Controls.STICK, "BATTLEBALL", listOf("STEER TO ROLL", "PAINT THE TILES", "MOST TILES WINS"), party = true, make = { r, s, t -> Battleball(r, s.players, t) }),
    ;
    /** Played against the clock, so all start together after a countdown. Board games start at once. */
    val countdown get() = controls != Controls.TOUCH && controls != Controls.DRAW
}
