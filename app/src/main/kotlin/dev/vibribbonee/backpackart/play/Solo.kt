package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** The four Simon colours, in the order of the phone's buttons: top left, top right, bottom left, bottom right. */
val SIMON_COLOURS = intArrayOf(Colours.RED, Colours.GREEN, Colours.BLUE, Colours.YELLOW)
private val SIMON_WORDS = arrayOf("RED", "GREEN", "BLUE", "YELLOW")

internal fun Screen.over(title: String, score: Int) {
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

    private fun dim(c: Int) = dev.vibribbonee.backpackart.image.Rgb.dim(c, 1f / 6)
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

/**
 * Tilt the phone to roll the marble out of the maze. With friends it is a race, each tilting their own; with [guide],
 * this phone does not roll: it shows the whole maze, the backpack shows only the walls near each ball, and a tap on the
 * map flashes a marker there.
 * @param hard the walls fade away (they still stop you, and show where you bump them), and red holes end the run
 * @param hidden with [hard], the walls are dark from the start: no look first
 */
class Maze(random: Random, now: Long, private val hard: Boolean = false, players: Int = 1, guide: Boolean = false, private val hidden: Boolean = false) : LiveGame(random) {
    /** Only with someone to guide. */
    val guiding = guide && players >= 2
    val wall = BooleanArray(64 * 64)
    /** Top left corners of the 2×2 holes. */
    val holes = mutableListOf<Pair<Int, Int>>()
    /** One ball per phone: with friends it is a race, each tilting their own. */
    private class Ball { var x = 2.5f; var y = 2.5f; var vx = 0f; var vy = 0f; var ax = 0f; var ay = 0f; var fell = false; var home = 0L }
    private val balls = List(players.coerceIn(1, Staged.MAX_PLAYERS)) { Ball() }
    private var bumpX = 0f; private var bumpY = 0f; private var bumpUntil = 0L
    private var markX = 0; private var markY = 0; private var markUntil = 0L
    /** The guide has no ball. */
    private fun rolls(i: Int) = !(guiding && i == 0)
    /** On your own: -1 once home. In a race: the first home; -1 if nobody made it. */
    override fun result(): Int? = when {
        done == 0L -> null
        balls.size == 1 -> if (balls[0].fell) null else -1
        else -> winner
    }
    private var winner = -1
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
        // Racers start side by side in the first cell; they roll through each other.
        balls.forEachIndexed { i, b -> b.x = 1.5f + (i % 2) * 2; b.y = 1.5f + (i / 2) * 2; b.vx = 0f; b.vy = 0f; b.fell = false; b.home = 0L }
        if (balls.size == 1) { balls[0].x = 2.5f; balls[0].y = 2.5f }
        done = 0L; winner = -1
        holes.clear()
        // In the middle of a corridor, with just room to pass beside; never at the start or the end.
        if (hard) for (c in (1 until N * N - 1).shuffled(random).take(HOLES)) holes += (c % N * C + 3) to (c / N * C + 3)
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
            is Input.Tilt -> balls.getOrNull(e.player)?.let { it.ax = -e.x; it.ay = e.y }
            is Input.Touch -> when {
                done != 0L -> { build(); start = now }
                guiding && e.player == 0 -> { markX = e.x.coerceIn(0, 62); markY = e.y.coerceIn(0, 62); markUntil = now + MARK_MS }
            }
            else -> {}
        }
    }

    override fun tick(now: Long) {
        val dt = (now - last).coerceIn(0, 100) / 1000f; last = now; this.now = now
        if (done != 0L) return
        for ((i, b) in balls.withIndex()) {
            if (b.fell || b.home != 0L || !rolls(i)) continue
            b.vx = (b.vx + b.ax * dt * 4f) * 0.97f; b.vy = (b.vy + b.ay * dt * 4f) * 0.97f
            val steps = (maxOf(abs(b.vx), abs(b.vy)) * dt / 0.5f).toInt() + 1
            repeat(steps) {
                val nx = b.x + b.vx * dt / steps
                if (blocked(nx, b.y)) { bump(nx, b.y); b.vx *= -0.3f } else b.x = nx
                val ny = b.y + b.vy * dt / steps
                if (blocked(b.x, ny)) { bump(b.x, ny); b.vy *= -0.3f } else b.y = ny
            }
            if (holes.any { (hx, hy) -> b.x + 1.5f > hx && b.x < hx + 1.5f && b.y + 1.5f > hy && b.y < hy + 1.5f }) b.fell = true
            else if (b.x > (N - 1) * C && b.y > (N - 1) * C) { b.home = now; if (winner < 0) winner = i }
        }
        // Over when someone is home, or when every ball fell.
        if (winner >= 0 || balls.withIndex().all { (i, b) -> b.fell || !rolls(i) }) done = now
    }

    /** The guide's map: everything, always lit, and the marker. */
    override fun phone(): Screen? {
        if (!guiding) return null
        map.clear(); drawMaze(map, all = true)
        return map
    }
    private val map = Screen()

    override fun draw(s: Screen) = drawMaze(s, all = false)

    private fun drawMaze(s: Screen, all: Boolean) {
        s.clear()
        // In hard mode the walls fade out after two seconds; a bump lights the wall nearby for a moment.
        // Guided, the backpack shows only the walls a few steps round each ball, like a lantern.
        val fade = if (all) 1f else if (guiding) 0f else if (!hard) 1f else if (hidden) 0f else (1f - (now - start - 2000) / 8000f).coerceIn(0f, 1f)
        val near = now < bumpUntil
        val lanterns = if (guiding && !all) balls.withIndex().filter { (i, b) -> rolls(i) && !b.fell } .map { it.value } else emptyList()
        for (i in wall.indices) if (wall[i]) {
            val x = i % 64; val y = i / 64
            val lit = when {
                near && abs(x - bumpX) < 6 && abs(y - bumpY) < 6 -> 1f
                lanterns.any { abs(x - it.x - 1) < LANTERN && abs(y - it.y - 1) < LANTERN } -> 1f
                else -> fade
            }
            if (lit > 0f) s.pixels[i] = ((0x20 * lit).toInt() shl 16) or ((0x30 * lit).toInt() shl 8) or (0x80 * lit).toInt()
        }
        if (now < markUntil && (now / 150) % 2 == 0L) s.fill(markX, markY, 2, 2, Colours.WHITE)
        for ((hx, hy) in holes) if (all || !guiding || lanterns.any { abs(hx - it.x) < LANTERN && abs(hy - it.y) < LANTERN }) s.fill(hx, hy, 2, 2, Colours.RED)
        s.fill((N - 1) * C + 2, (N - 1) * C + 2, C - 3, C - 3, Colours.GREEN)
        val solo = balls.size == 1
        for ((i, b) in balls.withIndex()) if (!b.fell && rolls(i)) s.fill(b.x.toInt(), b.y.toInt(), 2, 2, if (solo) Colours.YELLOW else Colours.PLAYER[i])
        if (done == 0L) return
        s.fill(4, 22, 56, 20, Colours.BLACK)
        when {
            winner >= 0 && !solo -> { s.frame(4, 22, 56, 20, Colours.PLAYER[winner]); s.centred("P${winner + 1} WINS", 28, Colours.PLAYER[winner]) }
            winner < 0 -> { s.frame(4, 22, 56, 20, Colours.RED); s.centred("OOPS!", 26, Colours.RED, 2) }
            else -> s.centred("%.1f".format((done - start) / 1000f).replace(',', '.'), 26, Colours.WHITE, 2)
        }
    }

    private fun bump(px: Float, py: Float) { if (hard) { bumpX = px; bumpY = py; bumpUntil = now + 500 } }

    companion object { const val N = 9; const val C = 7; const val HOLES = 7; private const val LANTERN = 6; private const val MARK_MS = 2000L }
}
