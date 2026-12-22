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
    /** How close the phone is to the backpack, from its Bluetooth signal: 0 far, 1 right by it. */
    data class Near(val level: Float) : Input
    /** A line from another phone's half of a game played across backpacks. */
    data class Court(val line: String) : Input
    /** A colour a player photographed, as 0xRRGGBB. */
    data class Colour(val player: Int, val rgb: Int) : Input
    /** The Start button on the phone's intro card. */
    data object Start : Input
}

/** Which buttons the phone shows. */
/**
 * [STICK] is a thumb joystick on the screen; it sends [Input.Tilt] as if the phone leaned that way. [LETTERS] is a
 * keyboard: [Input.Button] 0 to 25 for A to Z, [KEY_BACK] and [KEY_ENTER]. [CROWD] shows the game's own phone picture
 * and sends taps on it as [Input.Touch]. [PHOTO] takes a picture and sends its colour.
 * [BATS] is a strip for each player to slide a finger along, sent as [Input.Touch].
 */
enum class Controls { BATS, HALVES, TOUCH, STEER, COLOURS, AIM, TILT, STICK, SHAKE, RAISE, DRAW, LETTERS, CROWD, PHOTO, CARDS, SAND, SIGNAL }

const val KEY_BACK = 26
const val KEY_ENTER = 27

/** A game the phone runs and draws on the backpack. No Android in it, so each can be tested on its own. */
abstract class LiveGame(protected val random: Random) {
    abstract fun input(e: Input, now: Long)
    open fun tick(now: Long) {}
    abstract fun draw(s: Screen)
    /** What a player's own half of the phone says, for games played on halves. */
    open fun feedback(player: Int): Feedback? = null
    /** Who won: 0 or 1, -1 for a draw or the end of a game for one; null while it is on. */
    open fun result(): Int? = null
    /** A picture of the game's own for the phone, for games where the phone shows something the backpack does not. */
    open fun phone(): Screen? = null
    /** The picture for [player]'s own phone, when each player has one (party mode). */
    open fun phone(player: Int): Screen? = if (player == 0) phone() else null
    /** What [player]'s own backpack should show, when it differs from the main one (two backpacks in party mode). */
    open fun backpack(player: Int): Screen? = null
    /** For keyboard games: a colour for each letter A to Z, 0 for not tried yet. */
    open fun keys(): IntArray? = null
    /** For card games: what [player]'s phone shows of their own hand. */
    open fun hand(player: Int): Hand? = null
}

/**
 * A player's cards, which of them can go now, whether it is their go, whether they must pick a colour, whose go it is,
 * and, on a shared phone, whether the hand is showing ([shown] false: hand the phone over, then tap).
 */
data class Hand(val cards: List<Int>, val playable: List<Boolean>, val myTurn: Boolean, val choosing: Boolean, val turn: Int, val shown: Boolean, /** The card on the pile and the colour to match, -1 for not shown. */ val top: Int = -1, val colour: Int = -1)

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
data class Setup(val vsPhone: Boolean = false, val tricky: Boolean = true, /** Explain it on the backpack first. */ val intro: Boolean = true, /** For party games: this phone and the ones that joined. */ val players: Int = 1, /** A friend's own backpack shows the other half. */ val apart: Boolean = false, /** Players sharing this phone, for games played on its halves or corners. */ val seats: Int = 2, /** A word someone typed for the others to guess. */ val word: String? = null, /** Pictures of the player's own for the crowd. */ val faces: List<Face> = emptyList(), /** For light patterns run live: their colour. */ val colour: Int = 0x2070FF, /** For the Game of Life: LEDs per cell side. */ val scale: Int = 1, /** For live light effects: which [Effect]. */ val effect: Int = 0, /** For Pixel guess: 64 × 64 pictures to guess from. */ val pictures: List<IntArray> = emptyList(), /** For Maze with friends: this phone sees the map and guides the others through the dark. */ val guide: Boolean = false, /** For Maze's hard mode: no look at the walls at all. */ val hidden: Boolean = false)

/** A picture for the crowd: [small] is [Face.SMALL] square for the phone, [big] [Face.BIG] square for the backpack. */
class Face(val small: IntArray, val big: IntArray) {
    companion object { const val SMALL = 12; const val BIG = 30 }
}

/** Where taps go for a game played by tapping: [cols] × [rows] cells of [cell] LEDs from the top left. */
data class TapGrid(val cols: Int, val rows: Int, val cellW: Int, val cellH: Int = cellW) {
    fun centre(col: Int, row: Int) = Input.Touch(col * cellW + cellW / 2, row * cellH + cellH / 2)
}

enum class LiveGames(val controls: Controls, /** For the backpack. */ val name16: String, val intro: List<String>, val canVsPhone: Boolean = false, val hasTricks: Boolean = false, /** Whether [hasTricks] starts on. */ val tricksOn: Boolean = true, val grid: TapGrid? = null, val canPass: Boolean = false, /** Each player needs a phone of their own: see party mode. */ val party: Boolean = false, /** How many can share one phone. */ val seats: Int = 2, /** The fewest that can play it on one phone. */ val minSeats: Int = 2, /** Shown elsewhere, not in the games list. */ val hidden: Boolean = false, val make: (Random, Setup, Long) -> LiveGame) {
    REACTION(Controls.HALVES, "REACTION", listOf("TAP YOUR HALF", "ON GREEN", "TOO EARLY LOSES"), canVsPhone = true, hasTricks = true, seats = 4, make = { r, s, t -> ReactionDuel(r, s.tricky, t, if (s.vsPhone) 2 else s.seats, bot = s.vsPhone) }),
    QUICK_DRAW(Controls.HALVES, "QUICK DRAW", listOf("BOTH THUMBS", "DOWN. LIFT ON", "DRAW!"), canVsPhone = true, hasTricks = true, seats = 4, make = { r, s, t -> QuickDraw(r, s.tricky, t, if (s.vsPhone) 2 else s.seats, bot = s.vsPhone) }),
    TUG_OF_WAR(Controls.HALVES, "TUG OF WAR", listOf("TAP YOUR HALF", "FAST TO PULL", "THE ROPE"), canVsPhone = true, seats = 4, make = { r, s, t -> TugOfWar(r, t, if (s.vsPhone) 2 else s.seats, bot = s.vsPhone) }),
    CYCLES(Controls.STEER, "LIGHT CYCLES", listOf("TAP OR SWIPE", "WHERE TO GO", "AVOID THE WALLS"), canVsPhone = true, seats = 4, make = { r, s, t -> LightCycles(r, s.seats, if (s.vsPhone) 1 else s.seats, t) }),
    TIC_TAC_TOE(Controls.TOUCH, "TIC TAC TOE", listOf("TAP A SQUARE", "THREE IN A ROW", "WINS"), canVsPhone = true, grid = TapGrid(3, 3, 21), make = { r, s, _ -> TicTacToe(r, s.vsPhone) }),
    FOUR_IN_A_ROW(Controls.TOUCH, "FOUR IN A ROW", listOf("TAP A COLUMN", "FOUR IN A LINE", "WINS"), canVsPhone = true, grid = TapGrid(7, 1, 9, 64), make = { r, s, _ -> FourInARow(r, s.vsPhone) }),
    SIMON(Controls.COLOURS, "SIMON SAYS", listOf("WATCH THE", "COLOURS THEN", "REPEAT THEM"), hasTricks = true, tricksOn = false, make = { r, s, t -> Simon(r, false, t, hard = s.tricky) }),
    COLOUR_WORDS(Controls.COLOURS, "COLOUR WORDS", listOf("PRESS THE INK", "COLOUR", "NOT THE WORD"), make = { r, _, t -> Simon(r, true, t) }),
    TARGETS(Controls.AIM, "TARGETS", listOf("POINT THE PHONE", "TO AIM", "TAP TO SHOOT"), make = { r, _, t -> Targets(r, t) }),
    HOT_COLD(Controls.SIGNAL, "HOT OR COLD", listOf("HIDE ME. THEN", "WALK ABOUT: I", "GET CLEARER"), make = { r, s, t -> HotCold(r, s.pictures, s.tricky, t) }, hasTricks = true, tricksOn = false),
    STAR_SWARM(Controls.STICK, "STAR SWARM", listOf("STEER WITH THE", "STICK. YOU FIRE", "BY YOURSELF"), make = { r, _, t -> StarSwarm(r, t) }),
    MAZE(Controls.TILT, "MAZE", listOf("TILT THE PHONE", "TO ROLL", "FIND THE EXIT"), hasTricks = true, tricksOn = false, make = { r, s, t -> Maze(r, t, hard = s.tricky, players = s.players, guide = s.guide, hidden = s.tricky && s.hidden) }),
    REVERSI(Controls.TOUCH, "REVERSI", listOf("FLIP DISCS", "BETWEEN YOURS", "MOST WINS"), canVsPhone = true, grid = TapGrid(8, 8, 8), make = { r, s, _ -> Reversi(r, s.vsPhone) }),
    CHECKERS(Controls.TOUCH, "CHECKERS", listOf("TAP A PIECE", "THEN A SQUARE", "JUMPS A MUST"), canVsPhone = true, grid = TapGrid(8, 8, 8), make = { r, s, _ -> Checkers(r, s.vsPhone) }),
    GO(Controls.TOUCH, "GO", listOf("SURROUND", "STONES TO TAKE", "TWO PASSES END"), canVsPhone = true, grid = TapGrid(9, 9, 7), canPass = true, make = { r, s, _ -> Go(r, s.vsPhone) }),
    DOTS_AND_BOXES(Controls.TOUCH, "DOTS AND BOXES", listOf("TAP A LINE", "CLOSE A BOX TO", "GO AGAIN"), canVsPhone = true, grid = TapGrid(16, 16, 4), make = { r, s, _ -> DotsAndBoxes(r, s.vsPhone) }),
    SHOOTING_RANGE(Controls.AIM, "SHOOTING RANGE", listOf("POINT YOUR PHONE", "TO AIM", "TAP TO SHOOT"), party = true, make = { r, s, t -> ShootingRange(r, s.players, t) }),
    SHAKE_RACE(Controls.SHAKE, "SHAKE RACE", listOf("SHAKE YOUR PHONE", "TO FILL YOUR BAR", "FIRST TO THE TOP"), party = true, make = { r, s, t -> ShakeRace(r, s.players, t) }),
    RAISE_DRAW(Controls.RAISE, "RAISE DRAW", listOf("POINT PHONES DOWN", "RAISE IT ON", "DRAW!"), party = true, make = { r, s, t -> RaiseDraw(r, s.players, t) }),
    CANVAS(Controls.DRAW, "DRAW TOGETHER", listOf("DRAW ON YOUR", "PHONE, EVERYONE", "ON ONE PICTURE"), hasTricks = true, tricksOn = false, party = true, make = { r, s, t -> Canvas(r, s.tricky, t) }),
    RALLY(Controls.BATS, "RALLY", listOf("SLIDE A FINGER", "TO MOVE YOUR BAT", "FIRST TO 5 WINS"), canVsPhone = true, make = { r, s, t -> Rally(r, t, s.vsPhone, s.apart) }),
    TILE_HOP(Controls.STICK, "TILE HOP", listOf("HOP TILE TO TILE", "3 HOPS: IT IS", "YOURS FOR GOOD"), party = true, make = { r, s, t -> TileHop(r, s.players, t) }),
    CODE_BREAKER(Controls.COLOURS, "CODE BREAKER", listOf("FIND THE HIDDEN", "FOUR COLOURS", "IN EIGHT TRIES"), seats = 4, minSeats = 1, make = { r, s, _ -> CodeBreaker(r, s.seats) }),
    WORD_GUESS(Controls.LETTERS, "WORD GUESS", listOf("GUESS THE FIVE", "LETTER WORD", "IN SIX TRIES"), seats = 4, minSeats = 1, make = { r, s, t -> WordGuess(r, t, s.seats) }),
    HANGMAN(Controls.LETTERS, "HANGMAN", listOf("GUESS LETTERS", "BEFORE THE", "DRAWING IS DONE"), make = { r, s, _ -> Hangman(r, s.word) }),
    LOOKOUT(Controls.CROWD, "LOOKOUT", listOf("FIND THIS ONE", "IN THE CROWD", "ON YOUR PHONE"), make = { r, s, t -> Lookout(r, s.faces, t) }),
    WHACK(Controls.TOUCH, "WHACK A MOLE", listOf("TAP THE HOLE", "ON YOUR PHONE", "GOLD 3, BOMB -1"), grid = TapGrid(3, 3, Whack.CELL, Whack.ROW), party = true, make = { r, s, t -> Whack(r, s.players, t) }),
    RHYTHM(Controls.HALVES, "RHYTHM TAPS", listOf("TAP YOUR HALF", "AS EACH NOTE", "HITS THE LINE"), seats = 4, minSeats = 1, make = { r, s, t -> RhythmTaps(r, t, s.seats) }),
    CHAIRS(Controls.TOUCH, "MUSICAL CHAIRS", listOf("WHEN IT STOPS", "TAP A LIT CHAIR", "NOT BEFORE!"), grid = TapGrid(3, 3, MusicalChairs.CELL), party = true, make = { r, s, t -> MusicalChairs(r, s.players, t) }),
    COLOUR_HUNT(Controls.PHOTO, "COLOUR HUNT", listOf("FIND THIS COLOUR", "AND TAKE A", "PHOTO OF IT"), party = true, make = { r, s, t -> ColourHunt(r, s.players, t) }),
    EVENING(Controls.HALVES, "GAME NIGHT", listOf("A FEW GAMES", "IN A ROW", "3 STARS WINS"), hasTricks = true, seats = 4, make = { r, s, t -> Evening(r, s, t) }),
    SPOT_THE_DIFFERENCE(Controls.CROWD, "SPOT THE DIFF", listOf("THE PHONE HAS", "FIVE CHANGES", "TAP THEM"), make = { r, _, t -> SpotTheDifference(r, t) }),
    PIXEL_GUESS(Controls.CROWD, "PIXEL GUESS", listOf("WHAT IS IT?", "TAP IT ON", "THE PHONE"), seats = 4, minSeats = 1, make = { r, s, t -> PixelGuess(r, s.pictures, s.seats, t) }),
    MEMORY(Controls.CROWD, "MEMORY PAIRS", listOf("TURN CARDS ON", "THE PHONE, LOOK", "UP TO SEE THEM"), seats = 4, minSeats = 1, make = { r, s, _ -> MemoryPairs(r, s.seats) }),
    SLIDING_PUZZLE(Controls.CROWD, "SLIDING PUZZLE", listOf("SLIDE THE TILES", "TO MAKE THE", "PICTURE"), make = { r, _, _ -> SlidingPuzzle(r) }),
    /** A live light effect from the Light page; not in the games list. */
    EFFECT(Controls.CROWD, "LIGHT", listOf("", "", ""), hidden = true, make = { r, s, t -> Effect.entries[s.effect.coerceIn(0, Effect.entries.size - 1)].make(r, s.colour, t) }),
    SEA_BATTLE(Controls.CROWD, "SEA BATTLE", listOf("HIDE YOUR SHIPS", "ON THE PHONE", "SINK ALL THEIRS"), canVsPhone = true, make = { r, s, t -> SeaBattle(r, s.vsPhone, t, apart = !s.vsPhone && s.players >= 2) }),
    /** A party guest's own backpack showing the host's game; not in the games list. */
    MIRROR(Controls.CROWD, "MIRROR", listOf("", "", ""), hidden = true, make = { r, _, _ -> Mirror(r) }),
    /** Bike signs from Make; not in the games list. */
    SIGNS(Controls.CROWD, "SIGNS", listOf("", "", ""), hidden = true, make = { r, _, t -> Signs(r, t) }),
    SAND(Controls.SAND, "SAND BOX", listOf("POUR SAND, WATER", "FIRE AND MORE", "WITH A FINGER"), make = { r, _, _ -> FallingSand(r) }),
    LIFE(Controls.CROWD, "GAME OF LIFE", listOf("CELLS LIVE ON", "WITH 2 OR 3", "TAP TO SOW"), hidden = true, make = { r, s, t -> Life(r, s.colour, t, s.scale) }),
    EIGHTS(Controls.CARDS, "EIGHTS", listOf("MATCH COLOUR", "OR SIGN. 8 WILD", "+2 SKIP TURN"), canVsPhone = true, seats = 4, make = { r, s, _ ->
        // Friends with phones of their own each hold their hand; otherwise one phone goes round, or plays against the phone.
        val own = s.players > 1
        val humans = if (own) s.players else if (s.vsPhone) 1 else s.seats
        Eights(r, humans, if (s.vsPhone) (if (own) 1 else (s.seats - 1).coerceAtLeast(1)) else 0, passAround = !own && humans > 1)
    }),
    ;
    /** Friends can join in with phones of their own. */
    val friends get() = party || this == EIGHTS || this == SEA_BATTLE || this == RALLY || this == SAND || this == MAZE
    /** Played against the clock, so all start together after a countdown. Board games start at once. */
    val countdown get() = (controls != Controls.TOUCH || this == WHACK || this == CHAIRS) && controls != Controls.DRAW && controls != Controls.LETTERS && this != CODE_BREAKER && this != EVENING && this != EIGHTS && this != MEMORY && this != SLIDING_PUZZLE && this != LIFE && this != EFFECT && this != SIGNS && this != MIRROR && this != SAND && this != SEA_BATTLE
}
