package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * Whack-a-mole for everyone at once: moles pop out of nine holes on the backpack, and the first to tap that hole on
 * their own phone gets it. A gold one is worth three; a bomb takes one off. It speeds up; most points after [GAME_MS].
 */
class Whack(random: Random, players: Int, now: Long) : LiveGame(random) {
    private val players = players.coerceIn(1, Staged.MAX_PLAYERS)
    val score = IntArray(this.players)
    private val start = now
    private var now = now
    private class Mole(val hole: Int, val kind: Int, val until: Long, var by: Int = -1, var at: Long = 0)
    private val moles = mutableListOf<Mole>()
    private var nextAt = now + 600

    override fun result() = if (now - start >= GAME_MS) leader(score) else null
    override fun feedback(player: Int) = if (player < players) Feedback(score[player], when {
        result() != null -> if (result() == player) News.WON else News.LOST
        moles.any { it.by == player && now - it.at < 300 } -> News.POINT
        else -> News.NONE
    }) else null

    override fun tick(now: Long) {
        this.now = now
        if (result() != null) return
        moles.removeAll { now > it.until + if (it.by >= 0) 300 else 0 }
        if (now >= nextAt) {
            val free = (0 until 9).filter { h -> moles.none { it.hole == h } }
            if (free.isNotEmpty()) {
                val left = (GAME_MS - (now - start)).coerceAtLeast(0)
                val stay = 500 + left * 700 / GAME_MS // 1.2 s at first, 0.5 s at the end
                val kind = when (random.nextInt(12)) { 0 -> GOLD; 1, 2 -> BOMB; else -> MOLE }
                moles += Mole(free.random(random), kind, now + stay)
            }
            nextAt = now + 250 + random.nextLong(0, 300 + (GAME_MS - (now - start)).coerceAtLeast(0) * 400 / GAME_MS)
        }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || e.player !in 0 until players || result() != null) return
        val hole = (e.y / ROW).coerceIn(0, 2) * 3 + (e.x / CELL).coerceIn(0, 2)
        val m = moles.firstOrNull { it.hole == hole && it.by < 0 && now <= it.until } ?: return
        m.by = e.player; m.at = now
        score[e.player] = (score[e.player] + when (m.kind) { GOLD -> 3; BOMB -> -1; else -> 1 }).coerceAtLeast(0)
    }

    override fun draw(s: Screen) {
        result()?.let { w -> return if (w < 0) { s.clear(); s.centred("A DRAW", 26, Colours.WHITE, 2) } else s.wins(w, if (players == 1) "${score[0]}" else PLAYER_NAMES[w]) }
        s.clear(0x0A1A08)
        for (h in 0 until 9) {
            val x = (h % 3) * CELL; val y = (h / 3) * ROW
            s.fill(x + 4, y + 14, CELL - 8, 5, 0x2A1A08) // the hole
            val m = moles.firstOrNull { it.hole == h } ?: continue
            if (m.by >= 0) { s.disc(x + CELL / 2, y + 10, 7, Colours.PLAYER[m.by]); continue } // whacked: the whacker's colour
            val c = when (m.kind) { GOLD -> 0xFFD020; BOMB -> 0x303030; else -> 0x9A6030 }
            s.disc(x + CELL / 2, y + 10, 6, c)
            if (m.kind == BOMB) { s.set(x + CELL / 2 + 3, y + 3, 0xFF4000); s.set(x + CELL / 2 + 4, y + 2, 0xFFD000) }
            else { s.set(x + CELL / 2 - 2, y + 8, 0); s.set(x + CELL / 2 + 2, y + 8, 0); s.fill(x + CELL / 2 - 1, y + 11, 3, 2, 0xE08080) }
        }
        // Scores along the bottom, and a bar for the time left.
        for (p in 0 until players) s.text("${score[p]}", 1 + p * 16, 58, Colours.PLAYER[p])
        s.fill(0, 63, ((GAME_MS - (now - start)).coerceAtLeast(0) * 64 / GAME_MS).toInt(), 1, Colours.YELLOW)
    }

    companion object {
        const val GAME_MS = 60_000L
        const val CELL = 21
        /** Rows a little lower than wide, to leave the bottom for the scores. */
        const val ROW = 19
        private const val MOLE = 0; private const val GOLD = 1; private const val BOMB = 2
    }
}
