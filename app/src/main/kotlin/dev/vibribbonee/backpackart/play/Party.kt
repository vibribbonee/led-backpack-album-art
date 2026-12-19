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
 * Each player rolls a ball over a 16×16 field by tilting. A tile you roll onto turns your colour; roll onto your own
 * tile again and it gets stronger, and at the third time it is locked for good. Most tiles after 90 seconds wins.
 */
class Battleball(random: Random, private val players: Int, now: Long) : LiveGame(random) {
    /** Owner of each tile, -1 for none, and how strong it is: 1, 2, or 3 for locked. */
    val owner = IntArray(N * N) { -1 }
    val level = IntArray(N * N)
    val balls = Array(players) { p -> floatArrayOf(if (p % 2 == 0) 4f else 58f, if (p / 2 == 0) 4f else 58f, 0f, 0f) }
    private val tilt = Array(players) { floatArrayOf(0f, 0f) }
    private val on = IntArray(players) { -1 }
    private val end = now + 90_000
    private var now = now; private var last = now

    fun tiles(p: Int) = owner.count { it == p }
    override fun result() = if (now >= end) leader(IntArray(players, ::tiles)) else null
    override fun feedback(player: Int) = if (player >= players) null else Feedback(tiles(player), end(result(), player))

    override fun input(e: Input, now: Long) {
        if (e is Input.Tilt && e.player < players) { tilt[e.player][0] = -e.x; tilt[e.player][1] = e.y }
    }

    override fun tick(now: Long) {
        val dt = (now - last).coerceIn(0, 100) / 1000f; last = now; this.now = now
        if (now >= end) return
        for (p in 0 until players) {
            val b = balls[p]
            b[2] = (b[2] + tilt[p][0] * dt * 6f) * 0.96f; b[3] = (b[3] + tilt[p][1] * dt * 6f) * 0.96f
            b[0] += b[2] * dt; b[1] += b[3] * dt
            // Bounce off the edges.
            if (b[0] < 0f) { b[0] = 0f; b[2] = -b[2] * 0.5f }; if (b[0] > 61f) { b[0] = 61f; b[2] = -b[2] * 0.5f }
            if (b[1] < 0f) { b[1] = 0f; b[3] = -b[3] * 0.5f }; if (b[1] > 61f) { b[1] = 61f; b[3] = -b[3] * 0.5f }
            roll(p, ((b[1] + 1.5f) / CELL).toInt().coerceIn(0, N - 1) * N + ((b[0] + 1.5f) / CELL).toInt().coerceIn(0, N - 1))
        }
        // Balls that meet bounce apart.
        for (a in 0 until players) for (c in a + 1 until players) {
            val dx = balls[c][0] - balls[a][0]; val dy = balls[c][1] - balls[a][1]; val d = sqrt(dx * dx + dy * dy)
            if (d in 0.01f..3f) {
                val nx = dx / d; val ny = dy / d; val push = (3f - d) / 2
                balls[a][0] -= nx * push; balls[a][1] -= ny * push; balls[c][0] += nx * push; balls[c][1] += ny * push
                for (k in 2..3) { val t = balls[a][k]; balls[a][k] = balls[c][k]; balls[c][k] = t }
            }
        }
    }

    /** Player [p]'s ball is on [tile]; only arriving on a tile changes it. */
    fun roll(p: Int, tile: Int) {
        if (on[p] == tile) return
        on[p] = tile
        if (level[tile] >= 3) return // locked
        if (owner[tile] == p) level[tile]++ else { owner[tile] = p; level[tile] = 1 }
    }

    override fun draw(s: Screen) {
        result()?.let { return s.winner(it, IntArray(players, ::tiles), players) }
        s.clear()
        for (t in 0 until N * N) {
            val x = t % N * CELL; val y = t / N * CELL
            val c = if (owner[t] < 0) 0x101010 else shade(Colours.PLAYER[owner[t]], level[t])
            s.fill(x, y, CELL - 1, CELL - 1, c)
            if (level[t] >= 3) s.set(x + 1, y + 1, Colours.WHITE)
        }
        for (p in 0 until players) {
            val x = balls[p][0].toInt(); val y = balls[p][1].toInt()
            s.fill(x, y, 3, 3, Colours.WHITE); s.set(x + 1, y + 1, Colours.PLAYER[p])
        }
        s.fill(0, 63, ((end - now) * 64 / 90_000).toInt().coerceIn(0, 64), 1, Colours.GREY)
    }

    private fun shade(c: Int, level: Int): Int {
        val k = when (level) { 1 -> 3; 2 -> 2; else -> 1 }
        return (c shr 16 and 255) / k shl 16 or ((c shr 8 and 255) / k shl 8) or ((c and 255) / k)
    }

    companion object { const val N = 16; const val CELL = 4 }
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
