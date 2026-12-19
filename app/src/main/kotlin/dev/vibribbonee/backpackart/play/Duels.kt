package dev.vibribbonee.backpackart.play

import kotlin.random.Random

private const val FIRST_TO = FIRST_TO_WIN

/** Scores along the top, in each player's colour, and the winner at the end. */
private fun Screen.scores(score: IntArray) {
    text("${score[0]}", 2, 2, Colours.RED, 2)
    text("${score[1]}", width - 2 - textWidth("${score[1]}", 2), 2, Colours.BLUE, 2)
}

private fun Screen.winner(score: IntArray): Boolean {
    val w = score.indexOfFirst { it >= FIRST_TO }
    if (w < 0) return false
    clear(Colours.PLAYER[w]); centred(if (w == 0) "RED" else "BLUE", 20, Colours.WHITE, 2); centred("WINS", 36, Colours.WHITE, 2)
    return true
}

/**
 * Tap your half when the circle turns green. With tricks on it may first turn another colour, or blink: tapping then
 * gives the point away. Tapping too early does too.
 */
class ReactionDuel(random: Random, private val tricky: Boolean, now: Long) : LiveGame(random) {
    override fun result() = score.indexOfFirst { it >= FIRST_TO }.takeIf { it >= 0 }
    val score = IntArray(2)
    private var phase = Phase.WAIT
    private var until = now + 1500
    private var colour = Colours.GREY
    private var lastPoint = -1
    private var fault = -1
    private enum class Phase { WAIT, FAKE, GO, POINT }

    override fun feedback(player: Int) = duelNews(player, score, lastPoint, fault, phase == Phase.POINT)

    private fun next(now: Long) { phase = Phase.WAIT; colour = Colours.GREY; until = now + 1500 + random.nextLong(3000) }

    override fun tick(now: Long) {
        if (score.any { it >= FIRST_TO } || now < until) return
        when (phase) {
            Phase.WAIT -> if (tricky && random.nextInt(3) == 0) {
                phase = Phase.FAKE; colour = listOf(Colours.RED, Colours.BLUE, Colours.YELLOW, Colours.WHITE).random(random); until = now + 700
            } else { phase = Phase.GO; colour = Colours.GREEN; until = now + 3000 }
            Phase.FAKE -> { phase = Phase.WAIT; colour = Colours.GREY; until = now + 600 + random.nextLong(1500) }
            Phase.GO -> next(now) // nobody tapped
            Phase.POINT -> next(now)
        }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Down || phase == Phase.POINT || score.any { it >= FIRST_TO }) return
        lastPoint = if (phase == Phase.GO) e.player else 1 - e.player
        fault = if (phase == Phase.GO) -1 else e.player
        score[lastPoint]++
        phase = Phase.POINT; colour = Colours.PLAYER[lastPoint]; until = now + 1500
    }

    override fun draw(s: Screen) {
        s.clear()
        if (s.winner(score)) return
        s.scores(score)
        s.disc(32, 36, 18, colour)
        if (phase == Phase.POINT) s.centred("+1", 33, Colours.WHITE)
    }
}

/**
 * Both keep a thumb down. "Draw!" comes after a while: the first to lift wins the round. Lifting before, or on a
 * fake-out with tricks on, loses it. A round starts when both thumbs are down.
 */
class QuickDraw(random: Random, private val tricky: Boolean, now: Long) : LiveGame(random) {
    override fun result() = score.indexOfFirst { it >= FIRST_TO }.takeIf { it >= 0 }
    val score = IntArray(2)
    private val down = BooleanArray(2)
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
        if (score.any { it >= FIRST_TO }) return
        when (phase) {
            Phase.HOLD -> if (down.all { it }) { phase = Phase.READY; until = now + 2000 + random.nextLong(4000) }
            Phase.READY -> if (now >= until) {
                if (tricky && random.nextInt(3) == 0) { phase = Phase.FAKE; word = listOf("DRAT", "DRAG", "DROP", "WAIT").random(random); until = now + 900 }
                else { phase = Phase.DRAW; word = "DRAW!" }
            }
            Phase.FAKE -> if (now >= until) { phase = Phase.READY; until = now + 800 + random.nextLong(2500) }
            Phase.DRAW -> {}
            Phase.POINT -> if (now >= until) { phase = Phase.HOLD }
        }
    }

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Down -> down[e.player] = true
            is Input.Up -> {
                down[e.player] = false
                val w = when (phase) { Phase.DRAW -> e.player; Phase.READY, Phase.FAKE -> 1 - e.player; else -> return }
                score[w]++; roundWinner = w; fault = if (phase == Phase.DRAW) -1 else e.player; phase = Phase.POINT; until = now + 2000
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
                for (p in 0..1) s.disc(if (p == 0) 16 else 48, 50, 5, if (down[p]) Colours.PLAYER[p] else Colours.DIM) }
            Phase.READY -> s.centred("READY", 30, Colours.GREY, 2)
            Phase.FAKE -> s.centred(word, 28, Colours.YELLOW, 2)
            Phase.DRAW -> { s.clear(Colours.WHITE); s.centred(word, 28, Colours.BLACK, 2) }
            Phase.POINT -> { s.fill(0, 16, 64, 48, Colours.PLAYER[roundWinner]); s.centred("+1", 34, Colours.WHITE, 2) }
        }
    }
}

/** Tap your half as fast as you can: every tap pulls the line your way. */
class TugOfWar(random: Random, now: Long) : LiveGame(random) {
    override fun result() = winner.takeIf { it >= 0 }
    var rope = 0; private set
    private var winner = -1
    private val start = now + 3000
    private var now = now

    override fun tick(now: Long) { this.now = now }
    override fun feedback(player: Int) = Feedback(if (player == 0) -rope else rope, when {
        winner >= 0 -> if (winner == player) News.WON else News.LOST
        now < start -> News.READY
        else -> News.NONE
    })
    override fun input(e: Input, now: Long) {
        if (e !is Input.Down || winner >= 0 || now < start) return
        rope += if (e.player == 0) -1 else 1
        if (rope <= -WIN) winner = 0 else if (rope >= WIN) winner = 1
    }

    override fun draw(s: Screen) {
        s.clear()
        if (winner >= 0) { s.clear(Colours.PLAYER[winner]); s.centred(if (winner == 0) "RED" else "BLUE", 20, Colours.WHITE, 2); s.centred("WINS", 36, Colours.WHITE, 2); return }
        val mid = 32 + rope * 30 / WIN
        s.fill(0, 24, mid, 16, Colours.RED); s.fill(mid, 24, 64 - mid, 16, Colours.BLUE)
        s.fill(31, 20, 2, 24, Colours.WHITE)
        if (now < start) s.centred("${(start - now + 999) / 1000}", 4, Colours.WHITE, 2) else s.centred("PULL!", 6, Colours.WHITE, 2)
    }

    companion object { const val WIN = 30 }
}
