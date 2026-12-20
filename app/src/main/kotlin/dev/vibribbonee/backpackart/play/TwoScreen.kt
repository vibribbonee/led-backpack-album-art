package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.random.Random

/** A little picture made of shapes and creatures, for games that need a scene. */
internal class Scene(val sky: Int, val ground: Int, val things: MutableList<Thing>) {
    data class Thing(val kind: Int, val x: Int, val y: Int, val size: Int, val colour: Int) {
        val box get() = if (kind == CREATURE) intArrayOf(x, y, x + Face.SMALL, y + Face.SMALL) else intArrayOf(x - size, y - size, x + size + 1, y + size + 1)
    }

    fun draw(s: Screen) {
        s.fill(0, 0, 64, 44, sky); s.fill(0, 44, 64, 20, ground)
        for (t in things) when (t.kind) {
            DISC -> s.disc(t.x, t.y, t.size, t.colour)
            SQUARE -> s.fill(t.x - t.size, t.y - t.size, t.size * 2 + 1, t.size * 2 + 1, t.colour)
            TRIANGLE -> for (j in 0..t.size * 2) s.fill(t.x - j / 2, t.y - t.size + j, j + 1, 1, t.colour)
            else -> { val px = Creatures.small(t.colour); for (y in 0 until Face.SMALL) for (x in 0 until Face.SMALL) px[y * Face.SMALL + x].let { if (it >= 0) s.set(t.x + x, t.y + y, it) } }
        }
    }

    fun copy() = Scene(sky, ground, things.toMutableList())

    companion object {
        const val DISC = 0; const val SQUARE = 1; const val TRIANGLE = 2; const val CREATURE = 3
        val COLOURS = intArrayOf(0xFF4040, 0xFFD020, 0x40D060, 0x4080FF, 0xFF80C0, 0xFFFFFF, 0xA060F0, 0xFF9020)
        private val SKIES = intArrayOf(0x103060, 0x401850, 0x205070, 0x302010)
        private val GROUNDS = intArrayOf(0x205020, 0x503020, 0x304050, 0x605030)

        fun random(r: Random, n: Int = 9): Scene {
            val sc = Scene(SKIES.random(r), GROUNDS.random(r), mutableListOf())
            repeat(n) { sc.things += thing(r) }
            return sc
        }

        fun thing(r: Random): Thing {
            val kind = r.nextInt(4)
            return if (kind == CREATURE) Thing(kind, r.nextInt(0, 52), r.nextInt(2, 50), 0, r.nextInt(Creatures.KINDS))
            else Thing(kind, r.nextInt(5, 59), r.nextInt(5, 59), r.nextInt(2, 6), COLOURS.random(r))
        }
    }
}

/**
 * Spot the difference: the backpack shows the picture, the phone a copy with [CHANGES] things changed. Tap them on the
 * phone. A finished picture adds time and brings the next; a wrong tap costs some.
 */
class SpotTheDifference(random: Random, now: Long) : LiveGame(random) {
    private lateinit var original: Scene
    private lateinit var copy: Scene
    private val spots = mutableListOf<IntArray>()
    private val found = mutableListOf<IntArray>()
    private var deadline = now + START_MS
    private var now = now
    var score = 0; private set
    private var flashUntil = 0L; private var flashGood = true
    private val over get() = now >= deadline
    private val phoneScreen = Screen()

    init { next() }

    private fun next() {
        original = Scene.random(random, 10); copy = original.copy(); spots.clear(); found.clear()
        val picked = copy.things.indices.shuffled(random).take(CHANGES)
        for (i in picked) {
            val t = copy.things[i]
            val changed = when (random.nextInt(3)) {
                0 -> if (t.kind == Scene.CREATURE) t.copy(colour = (t.colour + 6) % Creatures.KINDS) else t.copy(colour = Scene.COLOURS.filter { it != t.colour }.random(random))
                1 -> null // gone
                else -> if (t.kind == Scene.CREATURE) t.copy(colour = (t.colour + 1) % Creatures.KINDS) else t.copy(size = if (t.size > 3) t.size - 2 else t.size + 2)
            }
            spots += union(t.box, changed?.box ?: t.box)
            if (changed == null) copy.things[i] = t.copy(size = -1) else copy.things[i] = changed
        }
        copy.things.removeAll { it.size < 0 }
    }

    private fun union(a: IntArray, b: IntArray) = intArrayOf(minOf(a[0], b[0]), minOf(a[1], b[1]), maxOf(a[2], b[2]), maxOf(a[3], b[3]))

    /** Where the differences are, for tests. */
    internal fun differences(): List<IntArray> = spots.filter { it !in found }

    override fun result() = if (over) -1 else null
    override fun feedback(player: Int) = if (player == 0) Feedback(score, if (now < flashUntil) (if (flashGood) News.POINT else News.EARLY) else if (over) News.LOST else News.NONE) else null

    override fun tick(now: Long) { this.now = now }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || e.player != 0 || over) return
        val hit = spots.firstOrNull { it !in found && e.x in it[0] - 3 until it[2] + 3 && e.y in it[1] - 3 until it[3] + 3 }
        if (hit != null) {
            found += hit; score++; flashGood = true; flashUntil = now + 400
            if (found.size == spots.size) { deadline = (deadline + BONUS_MS).coerceAtMost(now + MAX_MS); next() }
        } else { deadline -= PENALTY_MS; flashGood = false; flashUntil = now + 400 }
    }

    private fun marks(s: Screen) { for (b in found) s.frame(b[0] - 2, b[1] - 2, b[2] - b[0] + 4, b[3] - b[1] + 4, Colours.WHITE) }

    override fun phone(): Screen {
        val s = phoneScreen; s.clear(); copy.draw(s); marks(s)
        if (over) { s.fill(0, 24, 64, 16, 0); s.centred("TIME UP", 29, Colours.WHITE) }
        return s
    }

    override fun draw(s: Screen) {
        original.draw(s); marks(s)
        val left = ((deadline - now).coerceAtLeast(0) + 999) / 1000
        s.fill(0, 57, 64, 7, 0)
        s.text("$left", 2, 58, if (left <= 5) Colours.RED else Colours.WHITE)
        for (i in 0 until CHANGES) s.fill(40 + i * 5, 59, 3, 3, if (i < found.size) Colours.YELLOW else Colours.GREY)
        if (now < flashUntil && !flashGood) s.frame(0, 0, 64, 57, Colours.RED)
        if (over) { s.fill(0, 20, 64, 18, 0); s.centred("FOUND $score", 26, Colours.WHITE) }
    }

    companion object { const val CHANGES = 5; const val START_MS = 60_000L; const val BONUS_MS = 25_000L; const val PENALTY_MS = 5_000L; const val MAX_MS = 120_000L }
}

/** Memory pairs: the cards lie on the phone, but a turned card shows only on the backpack. Find all eight pairs. */
class MemoryPairs(random: Random, players: Int = 1) : LiveGame(random) {
    /** With friends, the phone goes round: a pair found plays again, a miss passes it on. */
    private val turns = Turns(players.coerceIn(1, 4))
    val pairs = IntArray(turns.players)
    private val cards = (0 until PAIRS).flatMap { listOf(it, it) }.shuffled(random)
    private val kinds = (0 until Creatures.KINDS).shuffled(random).take(PAIRS)
    private val matched = BooleanArray(cards.size)
    private val open = mutableListOf<Int>()
    private var closeAt = 0L
    var moves = 0; private set
    private var now = 0L
    private val phoneScreen = Screen()

    /** The pair of [i], for tests. */
    internal fun partner(i: Int) = cards.indices.first { it != i && cards[it] == cards[i] }

    override fun result() = if (!matched.all { it }) null else if (turns.players == 1) -1 else leader(pairs)
    override fun feedback(player: Int) = if (turns.players == 1) (if (player == 0) Feedback(moves, if (result() != null) News.WON else News.NONE) else null)
        else if (player >= turns.players) null
        else Feedback(pairs[player], when { result() != null -> if (result() == player) News.WON else News.LOST; turns.turn == player -> News.READY; else -> News.NONE })

    override fun tick(now: Long) {
        this.now = now
        if (closeAt != 0L && now >= closeAt) { open.clear(); closeAt = 0 }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || e.player != 0 || result() != null) return
        if (closeAt != 0L) { open.clear(); closeAt = 0 }
        val i = (e.y / CELL).coerceIn(0, 3) * 4 + (e.x / CELL).coerceIn(0, 3)
        if (matched[i] || i in open) return
        open += i
        if (open.size == 2) {
            moves++
            if (cards[open[0]] == cards[open[1]]) { matched[open[0]] = true; matched[open[1]] = true; open.clear(); pairs[turns.turn]++ }
            else { closeAt = now + SHOW_MS; turns.made++ }
        }
    }

    override fun phone(): Screen {
        val s = phoneScreen; s.clear(turns.colour(turns.turn)?.let { dev.vibribbonee.backpackart.image.Rgb.dim(it, 0.2f) } ?: 0x101018)
        for (i in cards.indices) {
            val x = (i % 4) * CELL; val y = (i / 4) * CELL
            when {
                matched[i] -> paint(s, Creatures.small(kinds[cards[i]]), x + 2, y + 2)
                i in open -> s.frame(x + 1, y + 1, CELL - 2, CELL - 2, Colours.WHITE)
                else -> { s.fill(x + 1, y + 1, CELL - 2, CELL - 2, 0x3040A0); s.frame(x + 3, y + 3, CELL - 6, CELL - 6, 0x6070D0) }
            }
        }
        return s
    }

    override fun draw(s: Screen) {
        if (result() != null && turns.players > 1) { val w = result()!!; if (w < 0) { s.clear(); s.centred("A DRAW", 26, Colours.WHITE, 2) } else s.wins(w); return }
        if (result() != null) { s.centred("ALL PAIRS", 16, Colours.YELLOW); s.centred("$moves", 26, Colours.WHITE, 3); s.centred("MOVES", 46, Colours.GREY); return }
        for ((k, i) in open.withIndex()) {
            val x = 2 + k * 31
            s.frame(x - 1, 9, 30, 32, Colours.WHITE)
            paint(s, Creatures.big(kinds[cards[i]]), x, 10, Face.BIG)
        }
        if (open.isEmpty()) s.centred("TAP A CARD", 22, Colours.GREY)
        if (turns.players > 1) {
            // Each player's pairs along the bottom, whose turn it is underlined.
            for (p in 0 until turns.players) {
                val x = 2 + p * 16
                s.text("${pairs[p]}", x, 56, Colours.PLAYER[p])
                if (p == turns.turn) s.fill(x, 62, 7, 1, Colours.PLAYER[p])
            }
            return
        }
        s.text("$moves", 2, 57, Colours.WHITE)
        val found = matched.count { it } / 2
        s.text("$found/$PAIRS", 62 - s.textWidth("$found/$PAIRS"), 57, Colours.YELLOW)
    }

    private fun paint(s: Screen, px: IntArray, x0: Int, y0: Int, side: Int = Face.SMALL) {
        for (y in 0 until side) for (x in 0 until side) px[y * side + x].let { if (it >= 0) s.set(x0 + x, y0 + y, it) }
    }

    companion object { const val PAIRS = 8; const val CELL = 16; const val SHOW_MS = 1200L }
}

/** A sliding puzzle: the finished picture on the backpack, the mixed-up tiles on the phone. */
class SlidingPuzzle(random: Random) : LiveGame(random) {
    private val picture = Screen().also { Scene.random(random, 12).draw(it) }
    /** Which tile is in each place; [EMPTY] is the gap. */
    val places = IntArray(16) { it }
    var moves = 0; private set
    private val phoneScreen = Screen()

    init {
        var gap = EMPTY; var last = -1
        repeat(SHUFFLE) {
            val next = neighbours(gap).filter { it != last }.random(random)
            places[gap] = places[next]; places[next] = EMPTY; last = gap; gap = next
        }
        if (solved()) { places[gap] = places[gap - 1]; places[gap - 1] = EMPTY }
    }

    private fun neighbours(i: Int) = listOfNotNull(if (i % 4 > 0) i - 1 else null, if (i % 4 < 3) i + 1 else null, if (i >= 4) i - 4 else null, if (i < 12) i + 4 else null)
    fun solved() = places.withIndex().all { (i, t) -> i == t }

    override fun result() = if (solved()) -1 else null
    override fun feedback(player: Int) = if (player == 0) Feedback(moves, if (solved()) News.WON else News.NONE) else null

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || e.player != 0 || solved()) return
        slide((e.y / 16).coerceIn(0, 3) * 4 + (e.x / 16).coerceIn(0, 3))
    }

    /** Moves the tile at [i], and any between it and the gap on the same row or column. */
    fun slide(i: Int) {
        val gap = places.indexOf(EMPTY)
        val step = when {
            i / 4 == gap / 4 && i != gap -> if (i < gap) -1 else 1
            i % 4 == gap % 4 && i != gap -> if (i < gap) -4 else 4
            else -> return
        }
        var g = gap
        while (g != i) { places[g] = places[g + step]; g += step }
        places[i] = EMPTY; moves++
    }

    override fun phone(): Screen {
        val s = phoneScreen; s.clear()
        for (p in 0 until 16) {
            val t = places[p]; if (t == EMPTY && !solved()) continue
            val sx = (t % 4) * 16; val sy = (t / 4) * 16; val dx = (p % 4) * 16; val dy = (p / 4) * 16
            for (y in 0 until 16) for (x in 0 until 16) s.set(dx + x, dy + y, picture[sx + x, sy + y])
            if (!solved()) s.frame(dx, dy, 16, 16, 0)
        }
        return s
    }

    override fun draw(s: Screen) {
        for (y in 0 until 64) for (x in 0 until 64) s.set(x, y, picture[x, y])
        s.fill(0, 57, 64, 7, 0)
        s.text("$moves", 2, 58, Colours.WHITE)
        if (solved()) s.text("DONE!", 40, 58, Colours.YELLOW)
    }

    companion object { const val EMPTY = 15; const val SHUFFLE = 120 }
}
