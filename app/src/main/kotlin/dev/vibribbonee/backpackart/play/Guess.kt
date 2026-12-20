package dev.vibribbonee.backpackart.play

import kotlin.random.Random

private const val EXACT = 0x20A040
private const val PRESENT = 0xC09A00
private const val ABSENT = 0x2A2A2A

/** Exact and in-the-wrong-place counts for [guess] against [secret], each place counted once. */
internal fun <T> marks(secret: List<T>, guess: List<T>): IntArray {
    val out = IntArray(guess.size) // 2 exact, 1 elsewhere, 0 not in it
    val left = secret.indices.filter { secret[it] != guess[it] }.map { secret[it] }.toMutableList()
    for (i in guess.indices) if (guess[i] == secret[i]) out[i] = 2
    for (i in guess.indices) if (out[i] == 0 && left.remove(guess[i])) out[i] = 1
    return out
}

/**
 * Players taking turns on one secret, on one phone that goes round: each try is the next player's, and whoever
 * solves it wins. With one player it is the usual game alone. The rows on the backpack start with the player's colour.
 */
internal class Turns(val players: Int) {
    var made = 0 // tries so far
    var winner = -1
    val turn get() = made % players

    fun feedback(player: Int, score: Int, over: Boolean, won: Boolean): Feedback? = when {
        player >= players -> null
        players == 1 -> Feedback(score, if (won) News.WON else if (over) News.LOST else News.NONE)
        else -> Feedback(score, if (winner == player) News.WON else if (over) News.LOST else if (turn == player) News.READY else News.NONE)
    }
    fun result(over: Boolean) = if (!over) null else if (players > 1 && winner >= 0) winner else -1

    /** The colour of row [row]'s player, or none alone. */
    fun colour(row: Int) = if (players == 1) null else Colours.PLAYER[row % players]
}

/**
 * Find the hidden row of four colours in eight tries. White dots: right colour, right place. Grey: right colour only.
 * Colours are put in one by one, taken back with [KEY_BACK] and tried with [KEY_ENTER].
 */
class CodeBreaker(random: Random, players: Int = 1) : LiveGame(random) {
    private val code = List(PEGS) { random.nextInt(4) }
    private val tries = mutableListOf<List<Int>>()
    private val typing = mutableListOf<Int>()
    private var won = false
    private val turns = Turns(players.coerceIn(1, Staged.MAX_PLAYERS))
    private val over get() = won || tries.size >= TRIES

    override fun result() = turns.result(over)
    override fun feedback(player: Int) = turns.feedback(player, tries.size, over, won)

    override fun input(e: Input, now: Long) {
        if (e !is Input.Button || over) return
        when (e.button) {
            in 0..3 -> if (typing.size < PEGS) typing += e.button
            KEY_BACK -> typing.removeLastOrNull()
            KEY_ENTER -> if (typing.size == PEGS) {
                tries += typing.toList(); won = typing == code; typing.clear()
                if (won) turns.winner = turns.turn
                turns.made++
            }
        }
    }

    override fun draw(s: Screen) {
        for (r in 0 until TRIES) {
            val y = r * 7
            turns.colour(r)?.let { if (r <= tries.size) s.fill(0, y + 1, 1, 5, it) }
            val row = tries.getOrNull(r) ?: if (r == tries.size && !over) typing else null
            for (i in 0 until PEGS) {
                val c = row?.getOrNull(i)
                if (c != null) s.fill(3 + i * 8, y + 1, 5, 5, SIMON_COLOURS[c]) else s.fill(5 + i * 8, y + 3, 1, 1, if (r == tries.size && !over) Colours.WHITE else Colours.DIM)
            }
            val done = tries.getOrNull(r) ?: continue
            val m = marks(code, done).sortedDescending()
            m.forEachIndexed { i, k -> if (k > 0) s.fill(40 + i * 5, y + 2, 3, 3, if (k == 2) Colours.WHITE else 0x606060) }
        }
        s.fill(0, 56, 64, 1, Colours.GREY)
        if (over) code.forEachIndexed { i, c -> s.fill(3 + i * 8, 58, 5, 5, SIMON_COLOURS[c]) } else s.text("????", 3, 58, Colours.GREY)
        if (over) s.text(if (won) "${tries.size}" else "X", 50, 58, if (won) Colours.GREEN else Colours.RED)
    }

    companion object { const val PEGS = 4; const val TRIES = 8 }
}

/** Guess the five-letter word in six tries. Green: right letter, right place. Yellow: in the word elsewhere. */
class WordGuess(random: Random, now: Long, players: Int = 1) : LiveGame(random) {
    val secret = Words.FIVE.random(random)
    private val tries = mutableListOf<String>()
    private val typing = StringBuilder()
    private var won = false
    private var overAt = 0L
    private var now = now
    private var shakeUntil = 0L
    private val turns = Turns(players.coerceIn(1, Staged.MAX_PLAYERS))
    private val over get() = won || tries.size >= ROWS

    override fun result() = turns.result(over)
    override fun feedback(player: Int) = turns.feedback(player, tries.size, over, won)

    override fun tick(now: Long) { this.now = now }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Button || over) return
        when (e.button) {
            in 0..25 -> if (typing.length < 5) typing.append('A' + e.button)
            KEY_BACK -> if (typing.isNotEmpty()) typing.deleteCharAt(typing.length - 1)
            KEY_ENTER -> if (typing.length == 5) {
                tries += typing.toString(); won = typing.toString() == secret; typing.clear()
                if (won) turns.winner = turns.turn
                turns.made++
                if (over) overAt = now
            } else shakeUntil = now + 300
        }
    }

    override fun keys(): IntArray {
        val k = IntArray(26)
        for (t in tries) marks(secret.toList(), t.toList()).forEachIndexed { i, m ->
            val at = t[i] - 'A'
            val c = when (m) { 2 -> EXACT; 1 -> PRESENT; else -> ABSENT }
            if (k[at] != EXACT && !(k[at] == PRESENT && c == ABSENT)) k[at] = c
        }
        return k
    }

    override fun draw(s: Screen) {
        for (r in 0 until ROWS) {
            val word = tries.getOrNull(r)
            val m = word?.let { marks(secret.toList(), it.toList()) }
            val shown = word ?: if (r == tries.size) typing.toString() else ""
            val nudge = if (r == tries.size && now < shakeUntil) (if ((now / 50) % 2 == 0L) 1 else -1) else 0
            turns.colour(r)?.let { if (r <= tries.size) s.fill(0, 2 + r * 10, 1, 9, it) }
            for (c in 0 until 5) {
                val x = 2 + c * 12 + nudge; val y = 2 + r * 10
                if (m != null) s.fill(x, y, 11, 9, when (m[c]) { 2 -> EXACT; 1 -> PRESENT; else -> ABSENT })
                else s.frame(x, y, 11, 9, if (r == tries.size && c == shown.length) Colours.WHITE else Colours.GREY)
                shown.getOrNull(c)?.let { s.text("$it", x + 4, y + 2, Colours.WHITE) }
            }
        }
        if (over && !won && now > overAt + 1200) {
            s.fill(0, 22, 64, 20, Colours.BLACK); s.frame(0, 22, 64, 20, Colours.RED)
            s.centred(secret, 26, Colours.WHITE, 2)
        }
    }

    companion object { const val ROWS = 6 }
}

/** Guess the word a letter at a time, before the drawing is done. */
class Hangman(random: Random, word: String?) : LiveGame(random) {
    val secret: String = word?.uppercase()?.filter { it in 'A'..'Z' }?.takeIf { it.length in 2..MAX_LETTERS } ?: Words.LONG.filter { it.length <= MAX_LETTERS }.random(random)
    private val tried = mutableSetOf<Char>()
    private val wrong get() = tried.count { it !in secret }
    private val won get() = secret.all { it in tried }
    private val lost get() = wrong >= STEPS

    override fun result() = if (won || lost) -1 else null
    override fun feedback(player: Int) = if (player == 0) Feedback(STEPS - wrong, if (won) News.WON else if (lost) News.LOST else News.NONE) else null

    override fun input(e: Input, now: Long) {
        if (e !is Input.Button || e.player != 0 || e.button !in 0..25 || won || lost) return
        tried += 'A' + e.button
    }

    override fun keys() = IntArray(26) { val c = 'A' + it; if (c !in tried) 0 else if (c in secret) EXACT else ABSENT }

    override fun draw(s: Screen) {
        val ink = if (lost) Colours.RED else if (won) Colours.GREEN else Colours.WHITE
        // The drawing, a step per wrong letter.
        val steps = listOf<(Screen) -> Unit>(
            { it.fill(14, 33, 22, 1, 0xA07040) },
            { it.fill(18, 4, 1, 29, 0xA07040) },
            { it.fill(18, 4, 22, 1, 0xA07040); it.line(18, 9, 23, 4, 0xA07040) },
            { it.fill(38, 5, 1, 4, 0xC0C0C0) },
            { for (k in 0 until 20) { val a = k * Math.PI / 10; it.set((38 + Math.cos(a) * 3.5).toInt(), (12 + Math.sin(a) * 3.5).toInt(), ink) } },
            { it.fill(38, 16, 1, 8, ink) },
            { it.line(38, 18, 34, 22, ink); it.line(38, 18, 42, 22, ink) },
            { it.line(38, 23, 35, 29, ink); it.line(38, 23, 41, 29, ink) },
        )
        for (i in 0 until wrong.coerceAtMost(STEPS)) steps[i](s)
        // The word: blanks, letters as they are found, and all of it at the end.
        val w = secret.length * 5 - 1; val x0 = (64 - w) / 2
        secret.forEachIndexed { i, c ->
            val x = x0 + i * 5
            s.fill(x, 46, 4, 1, Colours.GREY)
            if (c in tried) s.text("$c", x, 39, Colours.WHITE) else if (lost) s.text("$c", x, 39, Colours.RED)
        }
        // Wrong letters so far.
        val misses = tried.filter { it !in secret }.joinToString("")
        s.centred(misses.take(8), 52, 0x808080)
        if (won) s.centred("SAVED!", 58, Colours.GREEN)
        else if (!lost) s.text("${STEPS - wrong}", 50, 20, Colours.YELLOW)
    }

    companion object { const val STEPS = 8; const val MAX_LETTERS = 12 }
}
