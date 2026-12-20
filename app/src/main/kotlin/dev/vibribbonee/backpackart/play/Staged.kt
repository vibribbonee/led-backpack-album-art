package dev.vibribbonee.backpackart.play

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Where a game is, for the phone to follow. [count] is 3, 2, 1 during the countdown and 0 for "GO!". */
data class Stage(val step: Step, val count: Int = 0, val result: Int? = null, /** Over with nobody winning: out of tries or time. */ val lost: Boolean = false) {
    enum class Step { INTRO, COUNTDOWN, PLAYING, OVER }
}

/**
 * Puts a game on stage: its name and the gist of the rules first, a countdown for games against the clock, and
 * something to see when someone scores, is early or wins. After the end, a tap starts a new match.
 */
class Staged(private val kind: LiveGames, private val setup: Setup, random: Random, now: Long) : LiveGame(random) {
    private var game: LiveGame? = null
    private var introUntil = if (setup.intro) now + INTRO_MS else now
    private var countUntil = 0L
    private var overAt = 0L
    private var lastNews = Array(MAX_PLAYERS) { News.NONE }
    private var lastResult: Int? = null
    private var lost = false
    private var now = now
    private val bursts = mutableListOf<Burst>()
    private val bits = mutableListOf<Bit>()
    private var flash = 0L; private var flashColour = 0

    private class Burst(val x: Int, val y: Int, val colour: Int, val at: Long)
    private class Bit(var x: Float, var y: Float, var dx: Float, var dy: Float, val colour: Int, val until: Long)

    init { if (!setup.intro) begin(now) }

    val stage: Stage get() = when {
        game == null && now < introUntil -> Stage(Stage.Step.INTRO)
        now < countUntil -> Stage(Stage.Step.COUNTDOWN, ((countUntil - now + 999) / 1000 - 1).toInt().coerceAtLeast(0))
        lastResult != null -> Stage(Stage.Step.OVER, result = lastResult, lost = lost)
        else -> Stage(Stage.Step.PLAYING)
    }

    private fun begin(now: Long) {
        countUntil = if (kind.countdown) now + COUNT_MS else now
        // A game against the clock starts its own clock when "GO!" shows.
        game = kind.make(random, setup, countUntil - GO_MS)
        lastNews = Array(MAX_PLAYERS) { News.NONE }; lastResult = null; lost = false; bits.clear(); bursts.clear()
    }

    override fun input(e: Input, now: Long) {
        val g = game
        // Only a deliberate tap skips the rules: tilting or letting go is not one.
        val tap = e == Input.Start || e is Input.Down || e is Input.Touch || e is Input.Button
        if (g == null) { if (tap && (now > introUntil - INTRO_MS + 400 || e == Input.Start)) begin(now); return }
        if (e == Input.Start) return
        if (now < countUntil - GO_MS) return
        // After the end, give everyone a moment to see it, then a tap is a new match.
        if (lastResult != null) { if (now > overAt + 1500 && (e is Input.Down || e is Input.Touch || e is Input.Button)) begin(now); return }
        g.input(e, now)
    }

    override fun tick(now: Long) {
        val dt = (now - this.now).coerceIn(0, 200) / 1000f
        this.now = now
        if (game == null && now >= introUntil) begin(now)
        val g = game ?: return
        if (now >= countUntil - GO_MS) g.tick(now)
        for (p in 0 until MAX_PLAYERS) {
            val news = feedback(p)?.news ?: News.NONE // two-player games know only players 0 and 1
            if (news != lastNews[p]) when (news) {
                News.POINT -> bursts += Burst(32, 36, Colours.PLAYER[p], now)
                News.EARLY -> { flash = now + 500; flashColour = Colours.PLAYER[p] }
                else -> {}
            }
            lastNews[p] = news
        }
        val r = g.result()
        if (r != null && lastResult == null) {
            overAt = now
            // Nobody won: a player alone ran out, or everyone did. Rain then, not confetti.
            lost = r < 0 && feedback(0)?.news == News.LOST && (0 until MAX_PLAYERS).none { feedback(it)?.news == News.WON }
            if (lost) rain(now) else confetti(r, now)
        }
        lastResult = r
        bits.removeAll { now >= it.until }
        for (b in bits) { b.x += b.dx * dt; b.y += b.dy * dt; b.dy += 60f * dt }
        bursts.removeAll { now - it.at > BURST_MS }
    }

    /** Slow grey drops from the top. */
    private fun rain(now: Long) {
        repeat(40) {
            bits += Bit(random.nextInt(0, 63).toFloat(), -random.nextInt(0, 40).toFloat(), 0f, random.nextDouble(8.0, 20.0).toFloat(), if (it % 3 == 0) 0x304870 else 0x383840, now + random.nextLong(2200, 3400))
        }
    }

    private fun confetti(winner: Int, now: Long) {
        // Winning screens are in the winner's colour, so the bits are light.
        val colours = if (winner >= 0) intArrayOf(Colours.WHITE, Colours.YELLOW, 0xFFF0A0) else intArrayOf(Colours.YELLOW, Colours.WHITE, Colours.GREEN, Colours.RED, Colours.BLUE)
        repeat(60) {
            val angle = random.nextDouble(-2.4, -0.7) // upwards, fanned out
            val speed = random.nextDouble(35.0, 80.0)
            bits += Bit(random.nextInt(8, 56).toFloat(), 63f, (cos(angle) * speed).toFloat(), (sin(angle) * speed).toFloat(), colours[it % colours.size], now + random.nextLong(1800, 3200))
        }
    }

    // Games for one phone know only the players sitting at it.
    override fun feedback(player: Int) = if (player >= maxOf(setup.seats, setup.players) && !kind.party) null else game?.feedback(player)
    override fun result() = lastResult
    override fun phone() = game?.phone()
    override fun keys() = game?.keys()
    override fun hand(player: Int) = game?.hand(player)

    override fun draw(s: Screen) {
        val g = game
        if (g == null) return drawIntro(s)
        g.draw(s)
        if (now < countUntil) {
            val left = countUntil - now
            if (left > GO_MS) { s.clear(); s.centred("${(left - GO_MS + 999) / 1000}", 22, Colours.WHITE, 4) }
            else { s.clear(Colours.GREEN); s.centred("GO!", 24, Colours.BLACK, 3) }
        }
        for (b in bursts) {
            val t = (now - b.at).toFloat() / BURST_MS
            ring(s, b.x, b.y, 4 + t * 40, b.colour)
            ring(s, b.x, b.y, t * 28, Colours.WHITE)
        }
        if (now < flash && (now / 80) % 2 == 0L) for (k in 0..2) s.frame(k, k, 64 - 2 * k, 64 - 2 * k, flashColour)
        for (b in bits) if (lost) s.fill(b.x.toInt(), b.y.toInt(), 1, 3, b.colour) else s.fill(b.x.toInt(), b.y.toInt(), 2, 2, b.colour)
        if (lastResult != null && now > overAt + 1500 && (now / 500) % 2 == 0L) s.centred("TAP: AGAIN", 58, Colours.GREY)
    }

    private fun drawIntro(s: Screen) {
        s.clear()
        s.centred(kind.name16, 8, Colours.YELLOW)
        s.fill(8, 16, 48, 1, Colours.GREY)
        kind.intro.forEachIndexed { i, line -> s.centred(line, 22 + i * 9, Colours.WHITE) }
        // How long until it starts by itself.
        val left = (introUntil - now).coerceAtLeast(0) * 64 / INTRO_MS
        s.fill(0, 62, left.toInt(), 2, Colours.YELLOW)
    }

    private fun ring(s: Screen, cx: Int, cy: Int, r: Float, colour: Int) {
        if (r < 1) return
        val n = (r * 7).toInt().coerceAtLeast(12)
        for (k in 0 until n) {
            val a = k * 2 * Math.PI / n
            s.set((cx + cos(a) * r).toInt(), (cy + sin(a) * r).toInt(), colour)
        }
    }

    companion object {
        const val MAX_PLAYERS = 4
        const val INTRO_MS = 6000L
        const val COUNT_MS = 3600L
        const val GO_MS = 600L
        const val BURST_MS = 600L
    }
}
