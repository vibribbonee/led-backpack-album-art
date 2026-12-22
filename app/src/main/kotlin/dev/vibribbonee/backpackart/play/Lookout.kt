package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/** Pixel creatures for the crowd, our own: a colour and a hat, ears or antenna each. Transparent is -1. */
object Creatures {
    private val BODIES = intArrayOf(0xE04040, 0x3070F0, 0x30C050, 0xF0C020, 0xA050E0, 0xF08020)
    private val HATS = intArrayOf(0x9A6030, 0xFFFFFF, 0xF06090)
    const val KINDS = 18

    fun small(kind: Int): IntArray {
        val s = Screen(Face.SMALL, Face.SMALL); s.clear(-1)
        val body = BODIES[kind % 6]
        s.disc(6, 7, 4, body)
        when (kind / 6) {
            0 -> { s.fill(2, 1, 9, 2, HATS[kind % 3]); s.fill(4, 0, 5, 1, HATS[kind % 3]) }   // hat
            1 -> { s.fill(2, 1, 2, 3, body); s.fill(9, 1, 2, 3, body) }                          // ears
            else -> { s.fill(6, 0, 1, 3, 0xC0C0C0); s.set(6, 0, 0xFFFF80) }                      // antenna
        }
        s.fill(4, 6, 2, 2, 0xFFFFFF); s.fill(7, 6, 2, 2, 0xFFFFFF)
        s.set(5, 7, 0); s.set(8, 7, 0)
        s.fill(5, 9, 3, 1, 0x401010)
        return s.pixels
    }

    /** [small] at twice the size, centred on the big square. */
    fun big(kind: Int): IntArray = grow(small(kind))

    fun grow(small: IntArray): IntArray {
        val out = IntArray(Face.BIG * Face.BIG) { -1 }
        val k = 2; val off = (Face.BIG - Face.SMALL * k) / 2
        for (y in 0 until Face.SMALL * k) for (x in 0 until Face.SMALL * k) out[(y + off) * Face.BIG + x + off] = small[(y / k) * Face.SMALL + x / k]
        return out
    }

    fun face(kind: Int) = Face(small(kind), big(kind))
}

/**
 * Find the one in the crowd: the backpack shows who, the phone shows the crowd, moving more each time. A find adds
 * time to the clock, a wrong tap takes some off. Solo, or taking turns for the best score.
 */
class Lookout(random: Random, faces: List<Face>, now: Long) : LiveGame(random) {
    private val cast: List<Face> = (faces + (0 until Creatures.KINDS).shuffled(random).map(Creatures::face)).take(maxOf(faces.size, 8).coerceAtMost(24))
    private class Body(val face: Int, var x: Float, var y: Float, var dx: Float, var dy: Float) { var gone = 0L }
    private var crowd = listOf<Body>()
    private var target = 0
    private var deadline = now + START_MS
    private var now = now
    private var last = now
    var found = 0; private set
    private var best = 0
    private var flashUntil = 0L; private var flashGood = true
    private val over get() = now >= deadline
    private val phoneScreen = Screen(W, H)
    /** 0 still, 1 and 2 sliding, 3 drifting, 4 swapping places, 5 blinking out. The last two come after a few finds. */
    var pattern = 0; private set
    private var nextChange = now

    init { level() }

    private fun level() {
        target = random.nextInt(cast.size)
        val others = cast.indices.filter { it != target }
        val n = (10 + found * 5).coerceAtMost(COLS * ROWS - 1)
        pattern = if (found < 2) 0 else if (found < 4) random.nextInt(1, 3) else if (found < 6) random.nextInt(0, 4) else random.nextInt(0, 6)
        nextChange = now + changeMs()
        val speed = (6f + found * 1.5f).coerceAtMost(26f)
        val cells = (0 until COLS * ROWS).shuffled(random).take(n + 1)
        crowd = cells.mapIndexed { i, c ->
            val x = (c % COLS) * Face.SMALL.toFloat(); val y = (c / COLS) * Face.SMALL.toFloat()
            val (dx, dy) = when (pattern) {
                0 -> 0f to 0f
                1 -> speed to 0f
                2 -> (if ((c / COLS) % 2 == 0) speed else -speed) to 0f
                else -> random.nextFloat() * 2 * speed - speed to random.nextFloat() * 2 * speed - speed
            }
            Body(if (i == 0) target else others.random(random), x, y, dx, dy)
        }
    }

    /** Where the one to find is now, for tests. */
    internal fun where() = crowd.first { it.face == target }.let { (it.x + Face.SMALL / 2).toInt() to (it.y + Face.SMALL / 2).toInt() }

    override fun result() = if (over) -1 else null
    override fun feedback(player: Int) = if (player == 0) Feedback(found, if (now < flashUntil) (if (flashGood) News.POINT else News.EARLY) else if (over) News.LOST else News.NONE) else null

    override fun tick(now: Long) {
        val dt = (now - last).coerceIn(0, 200) / 1000f
        last = now; this.now = now
        if (over) { best = maxOf(best, found); return }
        if ((pattern == SWAP || pattern == BLINK) && now >= nextChange) {
            nextChange = now + changeMs()
            if (pattern == SWAP) {
                // Two trade places at once; the one you look for often among them.
                val a = if (random.nextInt(3) == 0) crowd.indexOfFirst { it.face == target } else random.nextInt(crowd.size)
                val b = (a + 1 + random.nextInt(crowd.size - 1)) % crowd.size
                val (ax, ay) = crowd[a].x to crowd[a].y
                crowd[a].x = crowd[b].x; crowd[a].y = crowd[b].y; crowd[b].x = ax; crowd[b].y = ay
            } else crowd.shuffled(random).take(maxOf(1, crowd.size / 4)).forEach { it.gone = now + GONE_MS }
        }
        for (b in crowd) {
            b.x += b.dx * dt; b.y += b.dy * dt
            if (b.dy != 0f) { if (b.x < 0 || b.x > W - Face.SMALL) b.dx = -b.dx; if (b.y < 0 || b.y > H - Face.SMALL) b.dy = -b.dy }
            else { if (b.x < -Face.SMALL) b.x += W + Face.SMALL; if (b.x > W) b.x -= W + Face.SMALL }
        }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || e.player != 0 || over) return
        // The one you look for wins the tap, even under another; and taps count where it was a moment ago too,
        // as the phone's picture is a frame or two behind the game.
        fun under(b: Body, back: Float) = (b.x - b.dx * back).let { x -> e.x >= x - 2 && e.x < x + Face.SMALL + 2 } && (b.y - b.dy * back).let { y -> e.y >= y - 2 && e.y < y + Face.SMALL + 2 }
        val hit = crowd.any { it.face == target && (under(it, 0f) || under(it, LAG_S)) }
        if (hit) {
            found++; deadline = (deadline + BONUS_MS).coerceAtMost(now + MAX_MS); flashGood = true; flashUntil = now + 400; level()
        } else { deadline -= PENALTY_MS; flashGood = false; flashUntil = now + 400 }
    }

    override fun phone(): Screen {
        val s = phoneScreen; s.clear(0x101018)
        for (b in crowd) if (now >= b.gone) paint(s, cast[b.face].small, Face.SMALL, b.x.toInt(), b.y.toInt())
        if (over) { s.fill(0, H / 2 - 10, W, 20, 0); s.centred("TIME UP", H / 2 - 5, Colours.WHITE, 2) }
        return s
    }

    override fun draw(s: Screen) {
        val left = ((deadline - now).coerceAtLeast(0) + 999) / 1000
        val frame = if (now < flashUntil) (if (flashGood) Colours.GREEN else Colours.RED) else Colours.YELLOW
        s.frame(15, 0, 34, 34, frame); s.frame(16, 1, 32, 32, frame)
        if (!over) paint(s, cast[target].big, Face.BIG, 17, 2)
        else s.centred("$found", 10, Colours.WHITE, 3)
        val urgent = left <= 5 && !over
        s.centred("$left", 38, if (urgent && (now / 250) % 2 == 0L) Colours.RED else Colours.WHITE, 3)
        s.centred(if (over) "BEST $best" else "FOUND $found", 57, Colours.GREY)
    }

    /** Quicker as you find more. */
    private fun changeMs() = (1100L - found * 40L).coerceAtLeast(450L)

    /** For tests: as if [n] were found already. */
    internal fun skipTo(n: Int) { found = n; level() }

    private fun paint(s: Screen, px: IntArray, side: Int, x0: Int, y0: Int) {
        for (y in 0 until side) for (x in 0 until side) { val c = px[y * side + x]; if (c >= 0) s.set(x0 + x, y0 + y, c) }
    }

    companion object {
        const val COLS = 6; const val ROWS = 10
        const val W = COLS * Face.SMALL; const val H = ROWS * Face.SMALL
        /** How far behind the phone's picture can be, in seconds. */
        private const val LAG_S = 0.18f
        const val SWAP = 4; const val BLINK = 5
        private const val GONE_MS = 600L
        const val START_MS = 20_000L; const val BONUS_MS = 5_000L; const val PENALTY_MS = 3_000L; const val MAX_MS = 60_000L
    }
}
