package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/* Games for party mode: every player holds a phone of their own, so each has a gyroscope and accelerometer. */

/** The player or players with the highest of [points]: the winner, or -1 for a tie. */
internal fun leader(points: IntArray): Int {
    val top = points.max()
    return points.indices.filter { points[it] == top }.singleOrNull() ?: -1
}

/** Player [p]'s news at the end, by [result]. */
private fun end(result: Int?, p: Int) = when (result) { null -> News.NONE; p -> News.WON; else -> News.LOST }

private fun Screen.winner(result: Int, points: IntArray, players: Int) {
    if (result < 0) { clear(); centred("A DRAW", 26, Colours.WHITE, 2); return }
    clear(Colours.PLAYER[result])
    centred("P${result + 1}", 10, Colours.WHITE, 2); centred("WINS", 24, Colours.WHITE, 2)
    for (p in 0 until players) text("${points[p]}", 6 + p * 15, 52, if (p == result) Colours.WHITE else Colours.BLACK)
}

/** One sight per player, aimed with their own phone, and shared birds. A minute; most hits wins. */
class ShootingRange(random: Random, private val players: Int, now: Long) : LiveGame(random) {
    val score = IntArray(players)
    val sights = Array(players) { floatArrayOf(16f + 32f * (it % 2), 20f + 24f * (it / 2)) }
    private class Bird(var x: Float, val y: Float, val speed: Float, val bob: Float)
    private val birds = mutableListOf<Bird>()
    private val flash = LongArray(players)
    private val hitUntil = LongArray(players)
    private val end = now + 60_000
    private var now = now; private var last = now

    override fun result() = if (now >= end) leader(score) else null
    override fun feedback(player: Int) = if (player >= players) null else Feedback(score[player], end(result(), player).takeIf { it != News.NONE } ?: if (now < hitUntil[player]) News.POINT else News.NONE)

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Aim -> if (e.player < players) sights[e.player].let { it[0] = (it[0] - e.dx * PX_PER_RAD).coerceIn(0f, 63f); it[1] = (it[1] - e.dy * PX_PER_RAD).coerceIn(0f, 63f) }
            is Input.Button -> if (now < end && e.player < players) shoot(e.player, now)
            else -> {}
        }
    }

    /** The bird nearest the sight, if it is close enough. */
    fun shoot(p: Int, now: Long) {
        flash[p] = now + 80
        val (sx, sy) = sights[p].let { it[0] to it[1] }
        birds.filter { abs(it.x - sx) <= 4 && abs(birdY(it) - sy) <= 4 }.minByOrNull { abs(it.x - sx) + abs(birdY(it) - sy) }?.let { birds -= it; score[p]++; hitUntil[p] = now + 400 }
    }

    /** For tests: a bird right under player [p]'s sight. */
    internal fun birdAtSight(p: Int) { birds += Bird(sights[p][0], sights[p][1], 0f, 0f) }

    private fun birdY(b: Bird) = b.y + sin(b.x / 6f) * b.bob

    override fun tick(now: Long) {
        val dt = (now - last).coerceIn(0, 200) / 1000f; last = now; this.now = now
        if (now >= end) return
        birds.forEach { it.x += it.speed * dt }
        birds.removeAll { it.x < -6 || it.x > 70 }
        // More birds for more players, faster as the minute goes on.
        if (birds.size < 1 + players && random.nextInt(10) == 0) {
            val right = random.nextBoolean()
            birds += Bird(if (right) -5f else 68f, 8f + random.nextInt(44), (12 + random.nextInt(18)) * (if (right) 1f else -1f) * (1 + (now - end + 60_000) / 60_000f), random.nextInt(5).toFloat())
        }
    }

    override fun draw(s: Screen) {
        result()?.let { return s.winner(it, score, players) }
        s.clear(0x081830)
        s.fill(0, 58, 64, 6, 0x0A300A)
        for (b in birds) {
            val x = b.x.toInt(); val y = birdY(b).toInt(); val up = (now / 150 % 2).toInt()
            s.fill(x - 1, y, 3, 2, Colours.WHITE); s.set(x - 2, y - up, Colours.WHITE); s.set(x + 2, y - up, Colours.WHITE); s.set(x - 3, y - 1 + up, Colours.WHITE); s.set(x + 3, y - 1 + up, Colours.WHITE)
        }
        for (p in 0 until players) {
            val k = if (now < flash[p]) Colours.WHITE else Colours.PLAYER[p]
            val x = sights[p][0].toInt(); val y = sights[p][1].toInt()
            s.fill(x - 4, y, 3, 1, k); s.fill(x + 2, y, 3, 1, k); s.fill(x, y - 4, 1, 3, k); s.fill(x, y + 2, 1, 3, k)
            s.text("${score[p]}", 1 + p * 16, 59, Colours.PLAYER[p])
        }
        s.fill(0, 0, ((end - now) * 64 / 60_000).toInt().coerceIn(0, 64), 1, Colours.GREY)
    }

    companion object { const val PX_PER_RAD = 90f }
}

/** Shake your phone to fill your bar; the first to the top wins. */
class ShakeRace(random: Random, private val players: Int, now: Long) : LiveGame(random) {
    val bar = FloatArray(players)
    private var winner = -1
    private val shook = LongArray(players)
    private var now = now

    override fun result() = winner.takeIf { it >= 0 }
    override fun feedback(player: Int) = if (player >= players) null else Feedback((bar[player] * 100 / FULL).toInt(), end(result(), player))
    override fun tick(now: Long) { this.now = now }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Shake || e.player >= players || winner >= 0) return
        // Only real shakes count, and a big one no more than twice a small one.
        if (e.amount < 4f) return
        bar[e.player] += e.amount.coerceAtMost(25f) / 25f
        shook[e.player] = now
        if (bar[e.player] >= FULL) winner = e.player
    }

    override fun draw(s: Screen) {
        result()?.let { return s.winner(it, IntArray(players) { p -> (bar[p] * 100 / FULL).toInt().coerceAtMost(100) }, players) }
        s.clear()
        val w = 64 / players
        for (p in 0 until players) {
            val x = p * w; val h = (bar[p] / FULL * 56).toInt().coerceIn(0, 56)
            s.fill(x + 2, 6, w - 4, 56, Colours.DIM)
            s.fill(x + 2, 62 - h, w - 4, h, if (now - shook[p] < 120) Colours.WHITE else Colours.PLAYER[p])
            s.text("P${p + 1}", x + (w - 7) / 2, 0, Colours.PLAYER[p])
        }
        s.fill(0, 6, 64, 1, Colours.YELLOW) // the finish line
    }

    companion object { const val FULL = 40f }
}

/**
 * Everyone points their phone at the floor. After a while "DRAW!" shows, and the first to raise their phone wins the
 * round. Raising before that puts you out of the round. First to three.
 */
class RaiseDraw(random: Random, private val players: Int, now: Long) : LiveGame(random) {
    val score = IntArray(players)
    private val down = BooleanArray(players)
    private val out = BooleanArray(players)
    private var phase = Phase.HOLD
    private var until = now
    private var round = -1
    private var now = now
    private enum class Phase { HOLD, READY, DRAW, POINT }

    override fun result() = score.indexOfFirst { it >= TO_WIN }.takeIf { it >= 0 }
    override fun feedback(player: Int): Feedback? {
        if (player >= players) return null
        val news = when {
            result() != null -> end(result(), player)
            phase == Phase.POINT -> if (round == player) News.POINT else News.MISSED
            out[player] -> News.EARLY
            phase == Phase.HOLD && !down[player] -> News.HOLD
            phase == Phase.HOLD -> News.NONE
            else -> News.READY
        }
        return Feedback(score[player], news)
    }

    override fun tick(now: Long) {
        this.now = now
        if (result() != null) return
        when (phase) {
            Phase.HOLD -> if (down.all { it }) { phase = Phase.READY; out.fill(false); until = now + 2000 + random.nextLong(4000) }
            Phase.READY -> if (now >= until) phase = Phase.DRAW
            Phase.DRAW -> if (out.all { it }) next(now) // everyone jumped the gun
            Phase.POINT -> if (now >= until) next(now)
        }
    }

    private fun next(now: Long) { phase = Phase.HOLD; out.fill(false); round = -1; until = now }

    override fun input(e: Input, now: Long) {
        val p = when (e) { is Input.Down -> e.player; is Input.Up -> e.player; else -> return }
        if (p >= players || result() != null) return
        if (e is Input.Down) { down[p] = true; return }
        down[p] = false
        when (phase) {
            Phase.READY -> { out[p] = true; if (out.all { it }) next(now) }
            Phase.DRAW -> if (!out[p]) { score[p]++; round = p; phase = Phase.POINT; until = now + 2000 }
            else -> {}
        }
    }

    override fun draw(s: Screen) {
        result()?.let { return s.winner(it, score, players) }
        when (phase) {
            Phase.DRAW -> { s.clear(Colours.WHITE); s.centred("DRAW!", 24, Colours.BLACK, 3) }
            Phase.POINT -> { s.clear(Colours.PLAYER[round]); s.centred("P${round + 1}", 22, Colours.WHITE, 3) }
            else -> {
                s.clear()
                s.centred(if (phase == Phase.HOLD) "PHONES DOWN" else "READY...", 22, Colours.GREY)
                // A dot per player, lit while their phone points down; crossed out when out of the round.
                for (p in 0 until players) {
                    val x = 32 - players * 7 + p * 14 + 7
                    s.disc(x, 40, 4, if (out[p]) Colours.DIM else if (down[p]) Colours.PLAYER[p] else Colours.GREY)
                }
            }
        }
        for (p in 0 until players) s.text("${score[p]}", 2 + p * 16, 1, Colours.PLAYER[p])
    }

    companion object { const val TO_WIN = 3 }
}

/**
 * Tile hop: everyone hops round a grid of tiles, one tile at a time. A tile you land on takes your colour; land on
 * your own again and it gets stronger, and the third time it is locked: others can still hop across it, but it stays
 * yours. Nobody can hop onto a tile someone stands on. Most tiles when the time is up, or when every tile is locked, wins.
 */
class TileHop(random: Random, private val players: Int, now: Long) : LiveGame(random) {
    /** Owner of each tile, -1 for none, and how strong it is: 1, 2, or 3 for locked. */
    val owner = IntArray(N * N) { -1 }
    val level = IntArray(N * N)
    /** Which tile each player is on: they start in the corners. */
    val at = IntArray(players) { p -> (if (p / 2 == 0) 0 else N - 1) * N + if (p % 2 == 0) 0 else N - 1 }
    private val heading = IntArray(players) { -1 }
    private val nextHop = LongArray(players)
    private val end = now + GAME_MS
    private var now = now
    private var allLocked = false

    init { for (p in 0 until players) land(p, at[p]) }

    fun tiles(p: Int) = owner.count { it == p }
    override fun result() = if (now >= end || allLocked) leader(IntArray(players, ::tiles)) else null
    override fun feedback(player: Int) = if (player >= players) null else Feedback(tiles(player), end(result(), player))

    override fun input(e: Input, now: Long) {
        if (result() != null) return
        when (e) {
            // The thumb stick: hold a way to keep hopping that way.
            is Input.Tilt -> if (e.player < players) {
                val x = -e.x; val y = e.y
                val dir = if (maxOf(abs(x), abs(y)) < 3f) -1 else if (abs(x) > abs(y)) (if (x > 0) RIGHT else LEFT) else (if (y > 0) DOWN else UP)
                if (dir != heading[e.player]) { heading[e.player] = dir; if (dir >= 0 && now >= nextHop[e.player] - HOP_MS / 2) hop(e.player, dir, now) }
            }
            // A single hop, for arrow keys.
            is Input.Button -> if (e.player < players && e.button in 0..3) hop(e.player, e.button, now)
            else -> {}
        }
    }

    override fun tick(now: Long) {
        this.now = now
        if (result() != null) return
        for (p in 0 until players) if (heading[p] >= 0 && now >= nextHop[p]) hop(p, heading[p], now)
    }

    /** Player [p] hops one tile [dir]: 0 up, 1 right, 2 down, 3 left. Returns whether they moved. */
    fun hop(p: Int, dir: Int, now: Long = this.now): Boolean {
        val x = at[p] % N; val y = at[p] / N
        val nx = x + when (dir) { RIGHT -> 1; LEFT -> -1; else -> 0 }; val ny = y + when (dir) { DOWN -> 1; UP -> -1; else -> 0 }
        nextHop[p] = now + HOP_MS
        if (nx !in 0 until N || ny !in 0 until N) return false
        val to = ny * N + nx
        if ((0 until players).any { it != p && at[it] == to }) return false // taken
        at[p] = to; land(p, to)
        return true
    }

    private fun land(p: Int, tile: Int) {
        if (level[tile] >= 3) return // locked: crossed, never taken over
        if (owner[tile] == p) level[tile]++ else { owner[tile] = p; level[tile] = 1 }
        if (level[tile] >= 3) enclose(p, tile)
        allLocked = level.all { it >= 3 }
    }

    /**
     * A lock that closes a ring of [p]'s locked tiles fills what is inside with [p]'s locked colour, as in the
     * tile games this is based on. Inside means the area never reaches the board's edge; tiles already locked by
     * anyone keep their owner. Every side of the new lock is tried, so one lock can close two areas.
     */
    private fun enclose(p: Int, from: Int) {
        val wall = { t: Int -> owner[t] == p && level[t] >= 3 }
        val done = BooleanArray(N * N)
        val fx = from % N; val fy = from / N
        // All eight around it: a corner of a ring only touches the inside diagonally.
        val around = (-1..1).flatMap { dy -> (-1..1).map { dx -> fx + dx to fy + dy } }.filter { (x, y) -> x in 0 until N && y in 0 until N }.map { (x, y) -> y * N + x }
        for (start in around) {
            if (wall(start) || done[start]) continue
            val area = ArrayList<Int>(); val queue = ArrayDeque(listOf(start)); done[start] = true
            var open = false
            while (queue.isNotEmpty()) {
                val t = queue.removeFirst(); area += t
                val x = t % N; val y = t / N
                if (x == 0 || y == 0 || x == N - 1 || y == N - 1) open = true
                for (n in neighbours(t)) if (!done[n] && !wall(n)) { done[n] = true; queue += n }
            }
            if (!open) for (t in area) if (level[t] < 3) { owner[t] = p; level[t] = 3 }
        }
    }

    private fun neighbours(t: Int): List<Int> {
        val x = t % N; val y = t / N
        return listOfNotNull(if (y > 0) t - N else null, if (x < N - 1) t + 1 else null, if (y < N - 1) t + N else null, if (x > 0) t - 1 else null)
    }

    override fun draw(s: Screen) {
        result()?.let { return s.winner(it, IntArray(players, ::tiles), players) }
        s.clear()
        for (t in 0 until N * N) {
            val x = t % N * CELL; val y = t / N * CELL
            val c = if (owner[t] < 0) 0x161616 else shade(Colours.PLAYER[owner[t]], level[t])
            s.fill(x, y, CELL - 1, CELL - 1, c)
        }
        for (p in 0 until players) {
            val x = at[p] % N * CELL; val y = at[p] / N * CELL
            s.frame(x - 1, y - 1, CELL + 1, CELL + 1, Colours.WHITE)
            s.set(x + 1, y + 1, Colours.WHITE)
        }
        s.fill(0, 63, ((end - now) * 64 / GAME_MS).toInt().coerceIn(0, 64), 1, Colours.GREY)
    }

    private fun shade(c: Int, level: Int): Int {
        val k = when (level) { 1 -> 3; 2 -> 2; else -> 1 }
        return (c shr 16 and 255) / k shl 16 or ((c shr 8 and 255) / k shl 8) or ((c and 255) / k)
    }

    companion object {
        const val N = 16; const val CELL = 4
        const val UP = 0; const val RIGHT = 1; const val DOWN = 2; const val LEFT = 3
        const val HOP_MS = 220L; const val GAME_MS = 90_000L
    }
}

/** Colours for drawing together: the players' four first, then the rest. Black rubs out. */
val CANVAS_COLOURS = intArrayOf(Colours.RED, Colours.BLUE, Colours.GREEN, Colours.YELLOW, Colours.WHITE, 0xFF7000, 0xA020F0, 0x00D0D0, 0xFF60A0, Colours.BLACK)

/**
 * One canvas for everyone: each phone draws in the colour it picked. In [place] mode, as on r/place, each player may
 * set one pixel and then waits [PLACE_MS] for the next, so a picture only comes about by working together, or against
 * each other. Never ends; "Start over" wipes it.
 */
class Canvas(random: Random, private val place: Boolean, now: Long) : LiveGame(random) {
    val pixels = IntArray(64 * 64)
    private val colour = IntArray(Staged.MAX_PLAYERS) { it }
    private val next = LongArray(Staged.MAX_PLAYERS)
    private val placed = IntArray(Staged.MAX_PLAYERS)
    private var now = now

    override fun tick(now: Long) { this.now = now }
    override fun feedback(player: Int) = if (player !in placed.indices) null
        else Feedback(placed[player], if (!place) News.NONE else if (now >= next[player]) News.READY else News.HOLD)

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Button -> if (e.player in colour.indices) colour[e.player] = e.button.coerceIn(CANVAS_COLOURS.indices)
            is Input.Touch -> {
                val p = e.player.coerceIn(0, Staged.MAX_PLAYERS - 1)
                if (place && now < next[p]) return
                val i = e.y.coerceIn(0, 63) * 64 + e.x.coerceIn(0, 63)
                if (pixels[i] == CANVAS_COLOURS[colour[p]] && !place) return
                pixels[i] = CANVAS_COLOURS[colour[p]]; placed[p]++
                if (place) next[p] = now + PLACE_MS
            }
            else -> {}
        }
    }

    override fun draw(s: Screen) { pixels.copyInto(s.pixels) }

    companion object { const val PLACE_MS = 3000L }
}
