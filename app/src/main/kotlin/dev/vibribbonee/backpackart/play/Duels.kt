package dev.vibribbonee.backpackart.play

import kotlin.random.Random

private const val FIRST_TO = FIRST_TO_WIN

/** Scores along the top, in each player's colour, and the winner at the end. */
private fun Screen.scores(score: IntArray) {
    text("${score[0]}", 2, 2, Colours.RED, 2)
    text("${score[1]}", width - 2 - textWidth("${score[1]}", 2), 2, Colours.BLUE, 2)
    if (score.size > 2) text("${score[2]}", 2, height - 12, Colours.GREEN, 2)
    if (score.size > 3) text("${score[3]}", width - 2 - textWidth("${score[3]}", 2), height - 12, Colours.YELLOW, 2)
}

internal val PLAYER_NAMES = listOf("RED", "BLUE", "GREEN", "YELLOW")

private fun Screen.winner(score: IntArray): Boolean {
    val w = score.indexOfFirst { it >= FIRST_TO }
    if (w < 0) return false
    wins(w); return true
}

/** The whole backpack in the winner's colour, saying so: the same for every game. */
internal fun Screen.wins(player: Int, name: String = PLAYER_NAMES[player]) { clear(Colours.PLAYER[player]); centred(name, 20, Colours.WHITE, 2); centred("WINS", 36, Colours.WHITE, 2) }

/** Being early: with two, the other gets the point; with more, you lose one. Returns who scored, or -1. */
private fun early(score: IntArray, who: Int): Int {
    if (score.size == 2) { score[1 - who]++; return 1 - who }
    if (score[who] > 0) score[who]--
    return -1
}

/**
 * Tap your half when the circle turns green. With tricks on it may first turn another colour, or blink: tapping then
 * gives the point away. Tapping too early does too.
 */
/** How fast the phone reacts as an opponent: like a quick person, beatable. */
private const val BOT_MIN_MS = 260L
private const val BOT_SPREAD_MS = 220L

class ReactionDuel(random: Random, private val tricky: Boolean, now: Long, players: Int = 2, /** Player 1 is the phone. */ private val bot: Boolean = false) : LiveGame(random) {
    private var botAt = Long.MAX_VALUE
    override fun result() = score.indexOfFirst { it >= FIRST_TO }.takeIf { it >= 0 }
    val score = IntArray(players.coerceIn(2, 4))
    private var phase = Phase.WAIT
    private var until = now + 1500
    private var colour = Colours.GREY
    private var lastPoint = -1
    private var fault = -1
    private enum class Phase { WAIT, FAKE, GO, POINT }

    override fun feedback(player: Int) = duelNews(player, score, lastPoint, fault, phase == Phase.POINT)

    private fun next(now: Long) { phase = Phase.WAIT; colour = Colours.GREY; until = now + 1500 + random.nextLong(3000) }

    override fun tick(now: Long) {
        if (bot && now >= botAt) { botAt = Long.MAX_VALUE; input(Input.Down(1), now) }
        if (score.any { it >= FIRST_TO } || now < until) return
        when (phase) {
            Phase.WAIT -> if (tricky && random.nextInt(3) == 0) {
                phase = Phase.FAKE; colour = listOf(Colours.RED, Colours.BLUE, Colours.YELLOW, Colours.WHITE).random(random); until = now + 700
                if (bot && random.nextInt(8) == 0) botAt = now + 250 + random.nextLong(200) // fooled now and then
            } else { phase = Phase.GO; colour = Colours.GREEN; until = now + 3000; if (bot) botAt = now + BOT_MIN_MS + random.nextLong(BOT_SPREAD_MS) }
            Phase.FAKE -> { phase = Phase.WAIT; colour = Colours.GREY; until = now + 600 + random.nextLong(1500) }
            Phase.GO -> next(now) // nobody tapped
            Phase.POINT -> next(now)
        }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Down || e.player >= score.size || phase == Phase.POINT || score.any { it >= FIRST_TO }) return
        if (phase == Phase.GO) { lastPoint = e.player; fault = -1; score[lastPoint]++ }
        else { fault = e.player; lastPoint = early(score, e.player) }
        phase = Phase.POINT; colour = if (lastPoint >= 0) Colours.PLAYER[lastPoint] else Colours.DIM; until = now + 1500
        botAt = Long.MAX_VALUE
    }

    override fun draw(s: Screen) {
        s.clear()
        if (s.winner(score)) return
        s.scores(score)
        s.disc(32, 36, 18, colour)
        if (phase == Phase.POINT) s.centred(if (lastPoint >= 0) "+1" else "-1", 33, Colours.WHITE)
    }
}

/**
 * Both keep a thumb down. "Draw!" comes after a while: the first to lift wins the round. Lifting before, or on a
 * fake-out with tricks on, loses it. A round starts when both thumbs are down.
 */
class QuickDraw(random: Random, private val tricky: Boolean, now: Long, players: Int = 2, /** Player 1 is the phone. */ private val bot: Boolean = false) : LiveGame(random) {
    private var botAt = Long.MAX_VALUE
    override fun result() = score.indexOfFirst { it >= FIRST_TO }.takeIf { it >= 0 }
    val score = IntArray(players.coerceIn(2, 4))
    private val down = BooleanArray(score.size)
    private var phase = Phase.HOLD
    private var until = now
    private var word = ""
    private var roundWinner = -1
    private var fault = -1
    private enum class Phase { HOLD, READY, FAKE, DRAW, POINT }

    override fun feedback(player: Int) = duelNews(player, score, roundWinner, fault, phase == Phase.POINT).let {
        if (it.news != News.NONE) it else it.copy(news = if (phase == Phase.HOLD && !down[player]) News.HOLD else if (phase == Phase.HOLD) News.NONE else News.READY)
    }

    override fun tick(now: Long) {
        if (bot) { if (phase == Phase.HOLD && !down[1]) down[1] = true; if (now >= botAt) { botAt = Long.MAX_VALUE; input(Input.Up(1), now) } }
        if (score.any { it >= FIRST_TO }) return
        when (phase) {
            Phase.HOLD -> if (down.all { it }) { phase = Phase.READY; until = now + 2000 + random.nextLong(4000) }
            Phase.READY -> if (now >= until) {
                if (tricky && random.nextInt(3) == 0) { phase = Phase.FAKE; word = listOf("DRAT", "DRAG", "DROP", "WAIT").random(random); until = now + 900; if (bot && random.nextInt(8) == 0) botAt = now + 300 }
                else { phase = Phase.DRAW; word = "DRAW!"; if (bot) botAt = now + BOT_MIN_MS + random.nextLong(BOT_SPREAD_MS) }
            }
            Phase.FAKE -> if (now >= until) { phase = Phase.READY; until = now + 800 + random.nextLong(2500) }
            Phase.DRAW -> {}
            Phase.POINT -> if (now >= until) { phase = Phase.HOLD }
        }
    }

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Down -> if (e.player < down.size) down[e.player] = true
            is Input.Up -> {
                if (e.player >= down.size) return
                down[e.player] = false
                when (phase) {
                    Phase.DRAW -> { score[e.player]++; roundWinner = e.player; fault = -1 }
                    Phase.READY, Phase.FAKE -> { fault = e.player; roundWinner = early(score, e.player) }
                    else -> return
                }
                phase = Phase.POINT; until = now + 2000; botAt = Long.MAX_VALUE
            }
            else -> {}
        }
    }

    override fun draw(s: Screen) {
        s.clear()
        if (s.winner(score)) return
        s.scores(score)
        when (phase) {
            Phase.HOLD -> { s.centred("THUMBS", 24, Colours.GREY); s.centred("DOWN", 32, Colours.GREY)
                for (p in down.indices) s.disc(8 + p * 48 / maxOf(1, down.size - 1), 50, 5, if (down[p]) Colours.PLAYER[p] else Colours.DIM) }
            Phase.READY -> s.centred("READY", 30, Colours.GREY, 2)
            Phase.FAKE -> s.centred(word, 28, Colours.YELLOW, 2)
            Phase.DRAW -> { s.clear(Colours.WHITE); s.centred(word, 28, Colours.BLACK, 2) }
            Phase.POINT -> { s.fill(0, 16, 64, 32, if (roundWinner >= 0) Colours.PLAYER[roundWinner] else Colours.DIM); s.centred(if (roundWinner >= 0) "+1" else "-1", 26, Colours.WHITE, 2) }
        }
    }
}

/** Tap your half as fast as you can: every tap pulls the line your way. With four, red and green pull against blue and yellow. */
class TugOfWar(random: Random, now: Long, players: Int = 2, /** Player 1 is the phone, pulling about 7 times a second. */ private val bot: Boolean = false) : LiveGame(random) {
    private var botAt = now + 3000
    private val win = WIN * ((players.coerceIn(2, 4) + 1) / 2)
    override fun result() = winner.takeIf { it >= 0 }
    var rope = 0; private set
    private var winner = -1
    private val start = now + 3000
    private var now = now

    override fun tick(now: Long) {
        this.now = now
        if (bot && now >= botAt && winner < 0) { input(Input.Down(1), now); botAt = now + 110 + random.nextLong(80) }
    }
    override fun feedback(player: Int) = Feedback(if (player % 2 == 0) -rope else rope, when {
        winner >= 0 -> if (winner == player % 2) News.WON else News.LOST
        now < start -> News.READY
        else -> News.NONE
    })
    override fun input(e: Input, now: Long) {
        if (e !is Input.Down || winner >= 0 || now < start) return
        rope += if (e.player % 2 == 0) -1 else 1
        if (rope <= -win) winner = 0 else if (rope >= win) winner = 1
    }

    override fun draw(s: Screen) {
        s.clear()
        if (winner >= 0) return s.wins(winner)
        val mid = 32 + rope * 30 / win
        s.fill(0, 24, mid, 16, Colours.RED); s.fill(mid, 24, 64 - mid, 16, Colours.BLUE)
        s.fill(31, 20, 2, 24, Colours.WHITE)
        if (now < start) s.centred("${(start - now + 999) / 1000}", 4, Colours.WHITE, 2) else s.centred("PULL!", 6, Colours.WHITE, 2)
    }

    companion object { const val WIN = 30 }
}
