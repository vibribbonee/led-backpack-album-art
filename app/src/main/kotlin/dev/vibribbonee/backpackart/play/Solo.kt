package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** The four Simon colours, in the order of the phone's buttons: top left, top right, bottom left, bottom right. */
val SIMON_COLOURS = intArrayOf(Colours.RED, Colours.GREEN, Colours.BLUE, Colours.YELLOW)
private val SIMON_WORDS = arrayOf("RED", "GREEN", "BLUE", "YELLOW")

private fun Screen.over(title: String, score: Int) {
    clear(); centred(title, 14, Colours.WHITE, 2); centred("$score", 32, Colours.YELLOW, 3)
}

/**
 * Remember the colours and press them back, one more each round. With tricks on it becomes a word game instead: the
 * backpack writes a colour name in another colour, and you press the colour of the ink, quicker each time.
 */
/** @param hard only the newest colour shows each round, so the rest is up to your memory */
class Simon(random: Random, private val tricky: Boolean, now: Long, private val hard: Boolean = false) : LiveGame(random) {
    override fun result() = if (phase == Phase.OVER) -1 else null
    val sequence = mutableListOf<Int>()
    private var shown = -1; private var lit = -1
    private var at = 0
    private var phase = Phase.SHOW
    private var until = now + 1000
    private var score = 0
    private var word = 0; private var ink = 0; private var limit = 2500L
    private enum class Phase { SHOW, PRESS, OVER }

    init { if (tricky) newWord(now) else sequence += random.nextInt(4) }

    private fun newWord(now: Long) {
        word = random.nextInt(4); ink = (word + 1 + random.nextInt(3)) % 4
        phase = Phase.PRESS; until = now + limit
    }

    override fun tick(now: Long) {
        if (phase == Phase.OVER) return
        if (tricky) { if (now >= until) phase = Phase.OVER; return }
        if (phase != Phase.SHOW || now < until) return
        if (lit >= 0) { lit = -1; until = now + 180; return }
        shown++
        if (shown < sequence.size) { lit = sequence[shown]; until = now + 520 }
        else { phase = Phase.PRESS; at = 0 }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Button) return
        if (phase == Phase.OVER) { restart(now); return }
        if (phase != Phase.PRESS) return
        if (tricky) {
            if (e.button == ink) { score++; limit = (limit * 0.94).toLong().coerceAtLeast(700); newWord(now) } else phase = Phase.OVER
            return
        }
        if (e.button != sequence[at]) { phase = Phase.OVER; return }
        lit = e.button
        if (++at == sequence.size) { score = sequence.size; sequence += random.nextInt(4); shown = if (hard) sequence.size - 2 else -1; lit = -1; phase = Phase.SHOW; until = now + 900 }
    }

    private fun restart(now: Long) {
        sequence.clear(); score = 0; limit = 2500; shown = -1; lit = -1
        if (tricky) newWord(now) else { sequence += random.nextInt(4); phase = Phase.SHOW; until = now + 1000 }
    }

    override fun draw(s: Screen) {
        if (phase == Phase.OVER) return s.over("SCORE", score)
        s.clear()
        if (tricky) {
            val w = SIMON_WORDS[word]
            s.centred(w, 26, SIMON_COLOURS[ink], if (w.length > 4) 2 else 3)
            s.text("$score", 1, 1, Colours.GREY)
            return
        }
        for (i in 0..3) {
            val x = i % 2 * 33; val y = i / 2 * 33
            s.fill(x, y, 31, 31, if (i == lit) SIMON_COLOURS[i] else dim(SIMON_COLOURS[i]))
        }
        if (phase == Phase.PRESS && lit < 0) s.fill(29, 29, 6, 6, Colours.WHITE)
    }

    private fun dim(c: Int) = (c shr 16 and 0xFF) / 6 shl 16 or ((c shr 8 and 0xFF) / 6 shl 8) or ((c and 0xFF) / 6)
}

/** Moles pop up on a 3×3 field; tap their square on the phone before they hide. Half a minute. */
class Moles(random: Random, now: Long) : LiveGame(random) {
    override fun result() = if (now >= end) -1 else null
    var score = 0; private set
    private var end = now + 30_000
    private var mole = -1; private var hides = now + 800; private var hit = -1; private var hitUntil = 0L
    private var now = now

    override fun tick(now: Long) {
        this.now = now
        if (now >= end) { mole = -1; return }
        if (now >= hides) {
            mole = (mole + 1 + random.nextInt(8)) % 9
            hides = now + (1100 - (now - (end - 30_000)) / 30).coerceAtLeast(450)
        }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch) return
        if (now >= end + 1500) { score = 0; mole = -1; end = now + 30_000; hides = now + 800; return }
        if (now >= end) return
        val c = (e.x / 21).coerceIn(0, 2) + 3 * (e.y / 21).coerceIn(0, 2)
        if (c == mole) { score++; hit = c; hitUntil = now + 250; mole = -1; hides = now + 250 + random.nextLong(400) }
    }

    override fun draw(s: Screen) {
        if (now >= end) return s.over("MOLES", score)
        s.clear(0x0A2A0A)
        for (c in 0 until 9) {
            val x = c % 3 * 21 + 10; val y = c / 3 * 21 + 12
            s.fill(x - 7, y + 3, 15, 4, 0x2A1505)
            if (c == mole) { s.disc(x, y, 6, 0x8B5A2B); s.set(x - 2, y - 2, Colours.BLACK); s.set(x + 2, y - 2, Colours.BLACK); s.fill(x - 1, y + 1, 3, 2, 0xFF9999) }
            if (c == hit && now < hitUntil) s.disc(x, y, 7, Colours.YELLOW)
        }
        s.fill(0, 0, ((end - now) * 64 / 30_000).toInt().coerceIn(0, 64), 2, Colours.WHITE)
    }
}

/** Point the phone to move the sight, tap to shoot. One minute. */
class Targets(random: Random, now: Long) : LiveGame(random) {
    override fun result() = if (now >= end) -1 else null
    var score = 0; private set
    private var sx = 32f; private var sy = 32f
    private val end = now + 60_000
    private class Bird(var x: Float, val y: Float, val speed: Float, val bob: Float)
    private val birds = mutableListOf<Bird>()
    private var flash = 0L
    private var now = now; private var last = now

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Aim -> { sx = (sx - e.dx * PX_PER_RAD).coerceIn(0f, 63f); sy = (sy - e.dy * PX_PER_RAD).coerceIn(0f, 63f) }
            is Input.Button -> if (now < end) {
                flash = now + 80
                birds.firstOrNull { abs(it.x - sx) <= 4 && abs(birdY(it) - sy) <= 4 }?.let { birds -= it; score++ }
            }
            else -> {}
        }
    }

    private fun birdY(b: Bird) = b.y + sin(b.x / 6f) * b.bob

    override fun tick(now: Long) {
        val dt = (now - last).coerceIn(0, 200) / 1000f; last = now; this.now = now
        if (now >= end) return
        birds.forEach { it.x += it.speed * dt }
        birds.removeAll { it.x < -6 || it.x > 70 }
        if (birds.size < 2 && random.nextInt(12) == 0) {
            val right = random.nextBoolean()
            birds += Bird(if (right) -5f else 68f, 10f + random.nextInt(40), (12 + random.nextInt(18)) * (if (right) 1f else -1f) * (1 + (now - end + 60_000) / 60_000f), random.nextInt(5).toFloat())
        }
    }

    override fun draw(s: Screen) {
        if (now >= end) return s.over("HITS", score)
        s.clear(0x081830)
        s.fill(0, 56, 64, 8, 0x0A300A)
        for (b in birds) {
            val x = b.x.toInt(); val y = birdY(b).toInt(); val up = (now / 150 % 2).toInt()
            s.fill(x - 1, y, 3, 2, Colours.WHITE); s.set(x - 2, y - up, Colours.WHITE); s.set(x + 2, y - up, Colours.WHITE); s.set(x - 3, y - 1 + up, Colours.WHITE); s.set(x + 3, y - 1 + up, Colours.WHITE)
        }
        val k = if (now < flash) Colours.YELLOW else Colours.RED
        val x = sx.toInt(); val y = sy.toInt()
        s.fill(x - 4, y, 3, 1, k); s.fill(x + 2, y, 3, 1, k); s.fill(x, y - 4, 1, 3, k); s.fill(x, y + 2, 1, 3, k)
        s.text("$score", 1, 58, Colours.WHITE)
        s.fill(0, 0, ((end - now) * 64 / 60_000).toInt().coerceIn(0, 64), 1, Colours.GREY)
    }

    companion object { const val PX_PER_RAD = 90f }
}

/** Tilt the phone to roll the marble out of the maze. */
class Maze(random: Random, now: Long) : LiveGame(random) {
    val wall = BooleanArray(64 * 64)
    private var x = 2.5f; private var y = 2.5f; private var vx = 0f; private var vy = 0f
    private var ax = 0f; private var ay = 0f
    private var start = now; private var done = 0L; private var last = now; private var now = now

    init { build() }

    private fun build() {
        wall.fill(false)
        for (k in 0..N) for (i in 0..63) { wall[(k * C).coerceAtMost(63) * 64 + i] = true; wall[i * 64 + (k * C).coerceAtMost(63)] = true }
        val seen = BooleanArray(N * N); val stack = ArrayDeque<Int>()
        seen[0] = true; stack += 0
        while (stack.isNotEmpty()) {
            val c = stack.last(); val cx = c % N; val cy = c / N
            val next = listOf(cx + 1 to cy, cx - 1 to cy, cx to cy + 1, cx to cy - 1)
                .filter { (i, j) -> i in 0 until N && j in 0 until N && !seen[j * N + i] }
            if (next.isEmpty()) { stack.removeLast(); continue }
            val (nx, ny) = next.random(random)
            if (nx != cx) { val wx = maxOf(cx, nx) * C; for (p in 1 until C) wall[(cy * C + p) * 64 + wx] = false }
            else { val wy = maxOf(cy, ny) * C; for (p in 1 until C) wall[wy * 64 + cx * C + p] = false }
            seen[ny * N + nx] = true; stack += ny * N + nx
        }
        x = 2.5f; y = 2.5f; vx = 0f; vy = 0f; done = 0L
    }

    private fun blocked(px: Float, py: Float): Boolean {
        for (j in 0..1) for (i in 0..1) {
            val a = (px + i).toInt(); val b = (py + j).toInt()
            if (a !in 0..63 || b !in 0..63 || wall[b * 64 + a]) return true
        }
        return false
    }

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Tilt -> { ax = -e.x; ay = e.y }
            is Input.Touch -> if (done != 0L) { build(); start = now }
            else -> {}
        }
    }

    override fun tick(now: Long) {
        val dt = (now - last).coerceIn(0, 100) / 1000f; last = now; this.now = now
        if (done != 0L) return
        vx = (vx + ax * dt * 4f) * 0.97f; vy = (vy + ay * dt * 4f) * 0.97f
        val steps = (maxOf(abs(vx), abs(vy)) * dt / 0.5f).toInt() + 1
        repeat(steps) {
            val nx = x + vx * dt / steps
            if (blocked(nx, y)) vx *= -0.3f else x = nx
            val ny = y + vy * dt / steps
            if (blocked(x, ny)) vy *= -0.3f else y = ny
        }
        if (x > (N - 1) * C && y > (N - 1) * C) done = now
    }

    override fun draw(s: Screen) {
        s.clear()
        for (i in wall.indices) if (wall[i]) s.pixels[i] = 0x203080
        s.fill((N - 1) * C + 2, (N - 1) * C + 2, C - 3, C - 3, Colours.GREEN)
        s.fill(x.toInt(), y.toInt(), 2, 2, Colours.YELLOW)
        if (done != 0L) { s.fill(4, 22, 56, 20, Colours.BLACK); s.centred("%.1f".format((done - start) / 1000f).replace(',', '.'), 26, Colours.WHITE, 2) }
    }

    companion object { const val N = 9; const val C = 7 }
}
