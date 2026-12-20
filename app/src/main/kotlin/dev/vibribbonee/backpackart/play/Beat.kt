package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * Rhythm taps: notes fall down every player's lane at the same time, to the same beat, and you tap your half as each
 * one reaches the line. Right on it is worth 3, close 1; a tap with no note near costs 1. Most points after [GAME_MS].
 */
class RhythmTaps(random: Random, now: Long, players: Int = 2) : LiveGame(random) {
    private val players = players.coerceIn(1, 4)
    val score = IntArray(this.players)
    private val start = now
    private var now = now
    /** When each note reaches the line; every lane gets the same ones. */
    val notes: List<Long>
    private val hit = Array(this.players) { BooleanArray(0) }
    private val flash = LongArray(this.players) { -1_000 }
    private val good = IntArray(this.players)

    init {
        val beat = 60_000L / listOf(96, 108, 120).random(random)
        val half = beat / 2
        val list = mutableListOf<Long>()
        var t = start + FALL_MS + 500
        while (t < start + GAME_MS - 500) {
            // Mostly on the beat, sometimes the half beat between, now and then a rest.
            when (random.nextInt(8)) { 0 -> {} 1 -> { list += t; list += t + half } else -> list += t }
            t += beat
        }
        notes = list
        for (p in 0 until this.players) hit[p] = BooleanArray(notes.size)
    }

    override fun result() = if (now - start >= GAME_MS) leader(score) else null
    override fun feedback(player: Int) = if (player < players) Feedback(score[player], when {
        result() != null -> if (result() == player || players == 1) News.WON else News.LOST
        now - flash[player] < 200 -> if (good[player] > 0) News.POINT else News.MISSED
        else -> News.NONE
    }) else null

    override fun tick(now: Long) { this.now = now }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Down || e.player !in 0 until players || result() != null) return
        val p = e.player
        val i = notes.indices.filter { !hit[p][it] }.minByOrNull { kotlin.math.abs(notes[it] - now) }
        val off = i?.let { kotlin.math.abs(notes[it] - now) } ?: Long.MAX_VALUE
        good[p] = when { off <= PERFECT_MS -> 3; off <= CLOSE_MS -> 1; else -> 0 }
        if (good[p] > 0) hit[p][i!!] = true
        score[p] = (score[p] + if (good[p] > 0) good[p] else -1).coerceAtLeast(0)
        flash[p] = now
    }

    override fun draw(s: Screen) {
        result()?.let { w -> return if (w < 0) { s.clear(); s.centred("A DRAW", 26, Colours.WHITE, 2) } else s.wins(w, if (players == 1) "${score[0]}" else PLAYER_NAMES[w]) }
        s.clear()
        val lane = 64 / players
        for (p in 0 until players) {
            val x = p * lane
            val c = Colours.PLAYER[p]
            if (p > 0) s.fill(x, 0, 1, 64, Colours.DIM)
            // The line, lit when tapped: white for a good tap, grey for a miss.
            val lit = now - flash[p] < 150
            s.fill(x + 1, LINE, lane - 2, 2, if (lit) (if (good[p] > 0) Colours.WHITE else Colours.GREY) else dim(c))
            for (i in notes.indices) {
                if (hit[p][i]) continue
                val left = notes[i] - now
                if (left > FALL_MS || left < -CLOSE_MS) continue
                val y = LINE - (left * LINE / FALL_MS).toInt()
                s.fill(x + 2, y - 2, lane - 4, 3, c)
            }
            s.text("${score[p]}", x + 1, 58, c)
        }
        s.fill(0, 63, ((GAME_MS - (now - start)).coerceAtLeast(0) * 64 / GAME_MS).toInt(), 1, Colours.YELLOW)
    }

    private fun dim(c: Int) = ((c shr 16 and 0xFF) / 4 shl 16) or ((c shr 8 and 0xFF) / 4 shl 8) or ((c and 0xFF) / 4)

    companion object {
        const val GAME_MS = 45_000L
        const val FALL_MS = 1500L
        const val PERFECT_MS = 90L
        const val CLOSE_MS = 180L
        const val LINE = 52
    }
}

/**
 * Musical chairs for phones: colours dance on the backpack while the "music" plays; when it stops, one chair fewer than
 * players lights up, and the first to tap a lit chair on their phone sits in it. Tapping while it plays, or sitting
 * too late, puts you out. Last one in wins; alone, it is how many rounds you last as the time to sit shrinks.
 */
class MusicalChairs(random: Random, players: Int, now: Long) : LiveGame(random) {
    private val players = players.coerceIn(1, Staged.MAX_PLAYERS)
    private val inGame = BooleanArray(this.players) { true }
    private val seat = IntArray(this.players) { -1 }
    var round = 0; private set
    private var now = now
    private var stopAt = 0L
    private var chairs = emptyList<Int>()
    private var until = 0L
    private var showUntil = 0L
    private var winner = -2

    init { nextRound(now) }

    val playing get() = now < stopAt
    private fun alive() = (0 until players).filter { inGame[it] }

    private fun nextRound(now: Long) {
        round++
        seat.fill(-1)
        stopAt = now + 2500 + random.nextLong(0, 5500)
        val count = if (players == 1) 1 else (alive().size - 1).coerceAtLeast(1)
        chairs = (0 until 9).shuffled(random).take(count)
        until = stopAt + (2500 - round * 200L).coerceAtLeast(700)
        showUntil = 0
    }

    override fun result(): Int? = winner.takeIf { it > -2 }
    override fun feedback(player: Int) = if (player < players) Feedback(if (players == 1) round - 1 else alive().size, when {
        result() != null -> if (result() == player || (players == 1 && round > 1)) News.WON else News.LOST
        !inGame[player] -> News.LOST
        seat[player] >= 0 -> News.POINT
        playing -> News.HOLD
        else -> News.READY
    }) else null

    override fun tick(now: Long) {
        this.now = now
        if (result() != null) return
        if (showUntil > 0) {
            if (now >= showUntil) {
                val left = alive()
                when {
                    players == 1 && left.isEmpty() -> winner = 0
                    players > 1 && left.size <= 1 -> winner = left.singleOrNull() ?: -1
                    else -> nextRound(now)
                }
            }
            return
        }
        // Everyone who could sit has, or time is up: whoever is standing is out.
        if (!playing && (now >= until || chairs.all { c -> seat.any { it == c } })) {
            for (p in alive()) if (seat[p] < 0) inGame[p] = false
            showUntil = now + 1500
        }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || e.player !in 0 until players || !inGame[e.player] || result() != null || showUntil > 0) return
        if (playing) { inGame[e.player] = false; return } // too early
        if (seat[e.player] >= 0) return
        val c = (e.y / CELL).coerceIn(0, 2) * 3 + (e.x / CELL).coerceIn(0, 2)
        if (c in chairs && seat.none { it == c }) seat[e.player] = c
    }

    override fun draw(s: Screen) {
        result()?.let { w -> return if (w < 0) { s.clear(); s.centred("NOBODY", 26, Colours.WHITE, 2) } else s.wins(w, if (players == 1) "${round - 1}" else PLAYER_NAMES[w % 4]) }
        if (playing) {
            // The music: bars bouncing in turning colours.
            s.clear()
            val t = now / 90
            for (i in 0 until 8) {
                val h = 8 + ((kotlin.math.sin((t + i * 3) * 0.7) + 1) * 22).toInt()
                s.fill(i * 8 + 1, 64 - h, 6, h, BARS[((t / 4 + i) % BARS.size).toInt()])
            }
            return
        }
        s.clear(0x100808)
        for (c in 0 until 9) {
            val x = (c % 3) * CELL; val y = (c / 3) * CELL
            if (c !in chairs) continue
            val by = seat.indexOfFirst { it == c }
            s.fill(x + 4, y + 4, CELL - 8, CELL - 8, if (by >= 0) Colours.PLAYER[by % 4] else 0xC08040)
            s.frame(x + 3, y + 3, CELL - 6, CELL - 6, Colours.WHITE)
        }
    }

    companion object {
        const val CELL = 21
        private val BARS = intArrayOf(0xFF2060, 0xFF9000, 0xFFE000, 0x40E040, 0x20A0FF, 0xA040FF)
    }
}
