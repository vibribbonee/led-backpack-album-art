package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * The backpack shows a picture in big blocks that get smaller every few seconds; the phone shows four pictures.
 * Tap the right one: the sooner, the more points. A wrong tap ends the round. With friends, the rounds go round.
 */
class PixelGuess(random: Random, pictures: List<IntArray>, players: Int, now: Long) : LiveGame(random) {
    // Without four pictures of its own, the crowd's creatures, as big as the screen.
    private val pictures = pictures.filter { it.size == 64 * 64 }.takeIf { it.size >= 4 } ?: List(Creatures.KINDS) { k ->
        val small = Creatures.small(k)
        IntArray(64 * 64) { i -> small[(i / 64 * Face.SMALL / 64) * Face.SMALL + i % 64 * Face.SMALL / 64].let { if (it < 0) 0 else it } }
    }
    private val turns = Turns(players.coerceIn(1, 4))
    val points = IntArray(turns.players)
    private var round = 0
    private var options = IntArray(4)
    var answer = 0; private set
    private var shownAt = now
    private var revealUntil = 0L
    private var picked = -1
    private var now = now

    init { deal(now) }

    private fun deal(now: Long) {
        options = pictures.indices.shuffled(random).take(4).toIntArray()
        answer = random.nextInt(options.size)
        shownAt = now; picked = -1; revealUntil = 0
    }

    /** How big the blocks are now: 32 down to 1 LED, a step every [STEP_MS]. */
    private fun block() = BLOCKS[((now - shownAt) / STEP_MS).toInt().coerceIn(0, BLOCKS.size - 1)]
    private val over get() = round >= ROUNDS

    override fun result() = if (!over) null else if (turns.players == 1) -1 else leader(points)
    override fun feedback(player: Int) = when {
        player >= turns.players -> null
        over -> Feedback(points[player], if (turns.players == 1 || result() == player) News.WON else News.LOST)
        else -> Feedback(points[player], if (turns.players > 1 && turns.turn == player && revealUntil == 0L) News.READY else News.NONE)
    }

    override fun tick(now: Long) {
        this.now = now
        if (over) return
        // Nobody tapped by the sharp picture's end: no points, on to the next.
        if (revealUntil == 0L && now - shownAt > STEP_MS * (BLOCKS.size + 1)) reveal(now)
        if (revealUntil != 0L && now >= revealUntil) { round++; turns.made++; if (!over) deal(now) }
    }

    private fun reveal(now: Long) { revealUntil = now + REVEAL_MS }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || over || revealUntil != 0L) return
        if (turns.players == 1 && e.player != 0) return
        picked = (e.y / 32).coerceIn(0, 1) * 2 + (e.x / 32).coerceIn(0, 1)
        // Sooner is more: 6 for the biggest blocks down to 1 for the sharp picture.
        if (picked == answer) points[turns.turn] += BLOCKS.size - BLOCKS.indexOf(block())
        reveal(now)
    }

    override fun phone(): Screen {
        val s = Screen(); s.clear(0x101018)
        for (k in options.indices) {
            val x0 = (k % 2) * 32; val y0 = (k / 2) * 32
            val px = pictures[options[k]]
            for (y in 0 until 30) for (x in 0 until 30) s.set(x0 + 1 + x, y0 + 1 + y, px[(y * 64 / 30) * 64 + x * 64 / 30])
            if (revealUntil != 0L && (k == answer || k == picked)) {
                val c = if (k == answer) Colours.GREEN else Colours.RED
                s.frame(x0, y0, 32, 32, c); s.frame(x0 + 1, y0 + 1, 30, 30, c)
            }
        }
        return s
    }

    override fun draw(s: Screen) {
        if (over) {
            val w = result()!!
            if (turns.players == 1) { s.clear(); s.centred("POINTS", 14, Colours.GREY); s.centred("${points[0]}", 26, Colours.WHITE, 3); return }
            if (w < 0) { s.clear(); s.centred("A DRAW", 26, Colours.WHITE, 2) } else s.wins(w)
            return
        }
        val px = pictures[options[answer]]
        val b = if (revealUntil != 0L) 1 else block()
        // Each block is the colour of its middle LED: plain and quick, and true to the picture.
        for (y in 0 until 64) for (x in 0 until 64) {
            val cx = minOf(63, x / b * b + b / 2); val cy = minOf(63, y / b * b + b / 2)
            s.set(x, y, px[cy * 64 + cx])
        }
        if (revealUntil != 0L) {
            val c = if (picked == answer) Colours.GREEN else Colours.RED
            s.frame(0, 0, 64, 64, c); s.frame(1, 1, 62, 62, c)
        } else turns.colour(turns.turn)?.let { s.fill(0, 63, 64, 1, it) }
    }

    companion object {
        val BLOCKS = intArrayOf(32, 16, 8, 4, 2, 1)
        const val STEP_MS = 2000L
        const val REVEAL_MS = 1500L
        const val ROUNDS = 8
    }
}
