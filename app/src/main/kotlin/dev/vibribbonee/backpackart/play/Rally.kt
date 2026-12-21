package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.random.Random

/** How the two phones of a [Rally] reach each other; set by party mode. No Android here, so games stay testable. */
object CourtLink {
    /** From the host's game to the friend's phone. */
    @Volatile var toFriend: ((String) -> Unit)? = null
    /** From the friend's game to the host. */
    @Volatile var toHost: ((String) -> Unit)? = null
}

/**
 * Bat and ball. On one backpack: two on this phone, a friend's phone for the right bat, or the phone itself with
 * [vsPhone]. With a second backpack ([apart]) the field is both screens side by side, and the ball flies from one to
 * the other. First to [FIRST_TO] points. A bat goes where its player's finger is, no faster than [BAT_SPEED].
 *
 * Apart, each phone runs the ball while it is in its own court ([court] 0 is the host, on the left), with its own
 * bat, so hits never wait for Wi-Fi. Crossing the net, the ball is handed over: "Q x y dx dy". A miss on the right is
 * "M"; the host keeps the score and tells it: "Z left right".
 */
class Rally(random: Random, now: Long, private val vsPhone: Boolean = false, private val apart: Boolean = false, private val court: Int = 0) : LiveGame(random) {
    /** The field: one backpack wide, or two. */
    val width = if (apart) 128 else 64
    val score = IntArray(2)
    val bat = floatArrayOf(32f, 32f)
    private val push = FloatArray(2)
    /** Where each finger is; a stick (a friend with an older version) pushes instead. */
    private val finger = arrayOfNulls<Float>(2)
    var x = 0f; private set
    var y = 0f; private set
    private var dx = 0f; private var dy = 0f
    /** Whether this phone runs the ball now. */
    var here = court == 0; private set
    private var serveAt = now + 1200
    private var scorer = -1
    private var now = now

    init {
        if (court == 0) serve(if (random.nextBoolean()) 1 else -1)
        // On one backpack, the friend's phone runs no half of its own.
        if (court == 0) say(if (apart) "Z 0 0" else "Z -")
    }

    private fun serve(toward: Int) {
        x = width / 2f - 1; y = 31f; dx = SERVE_SPEED * toward; dy = (random.nextFloat() - 0.5f) * SERVE_SPEED
        here = true
    }

    override fun result() = score.indexOfFirst { it >= FIRST_TO }.takeIf { it >= 0 }
    override fun feedback(player: Int) = if (player > 1) null else Feedback(score[player], when {
        result() == player -> News.WON
        result() != null -> News.LOST
        scorer == player && now < serveAt -> News.POINT
        else -> News.NONE
    })

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Touch -> mine(e.player)?.let { finger[it] = e.y.toFloat() }
            // The stick leans up to about 10, as the phone's gravity would.
            is Input.Tilt -> mine(e.player)?.let { finger[it] = null; push[it] = e.y.coerceIn(-10f, 10f) / 10f }
            is Input.Court -> heard(e.line)
            else -> {}
        }
    }

    /** The bat [player] moves here, if any. */
    private fun mine(player: Int) = when { player > 1 -> null; court == 1 -> 1; vsPhone && player == 1 -> null; else -> player }

    /** A line from the other phone. */
    fun heard(line: String) {
        val w = line.trim().split(' ')
        fun f(i: Int) = w.getOrNull(i)?.toFloatOrNull()?.takeIf { it.isFinite() }
        when (w[0]) {
            "Q" -> { x = f(1) ?: return; y = (f(2) ?: return).coerceIn(0f, 62f); dx = (f(3) ?: return).coerceIn(-MOST_SPEED, MOST_SPEED); dy = (f(4) ?: return).coerceIn(-MOST_SPEED, MOST_SPEED); here = true }
            "M" -> if (court == 0 && apart) point(0)
            // A point, or a new match: the host serves next, so any ball here is gone.
            "Z" -> if (court == 1) { score[0] = f(1)?.toInt() ?: return; score[1] = f(2)?.toInt() ?: return; scorer = -1; here = false }
        }
    }

    private fun say(line: String) { (if (court == 0) CourtLink.toFriend else CourtLink.toHost)?.invoke(line) }

    override fun tick(now: Long) {
        val dt = (now - this.now).coerceIn(0, 100) / 1000f
        this.now = now
        if (result() != null) return
        for (p in 0..1) finger[p]?.let { push[p] = if (dt > 0) ((it - bat[p]) / (BAT_SPEED * dt)).coerceIn(-1f, 1f) else 0f }
        if (vsPhone) {
            // The phone follows the ball, a little slower than it could, and only when the ball comes its way.
            val aim = if (dx > 0) y + 1 else 32f
            push[1] = ((aim - bat[1]) / 6f).coerceIn(-BOT_SPEED / BAT_SPEED, BOT_SPEED / BAT_SPEED)
        }
        for (p in 0..1) bat[p] = (bat[p] + push[p] * BAT_SPEED * dt).coerceIn(BAT / 2f, 64 - BAT / 2f)
        if (!here || now < serveAt) return
        x += dx * dt; y += dy * dt
        if (y < 0) { y = -y; dy = abs(dy) }
        if (y > 62) { y = 124 - y; dy = -abs(dy) }
        if (court == 0) hit(0, 2f)
        if (court == 1 || !apart) hit(1, width - 4f)
        // Over the net: the other phone takes it from here.
        if (apart && court == 0 && dx > 0 && x >= 64) { here = false; say(state()) }
        if (apart && court == 1 && dx < 0 && x < 63) { here = false; say(state()) }
        when {
            x < -2 && court == 0 -> point(1)
            x > width && !apart -> point(0)
            x > width && court == 1 -> { here = false; x = -10f; say("M") }
        }
    }

    private fun state() = "Q ${f(x)} ${f(y)} ${f(dx)} ${f(dy)}"
    private fun f(v: Float) = String.format(java.util.Locale.ROOT, "%.2f", v)

    /** Bats are two LEDs wide at [face]: the ball bounces off, faster, and steeper the further from the middle. */
    private fun hit(p: Int, face: Float) {
        val coming = if (p == 0) dx < 0 && x <= face + 1 && x > face - 2 else dx > 0 && x + 1 >= face && x < face + 2
        if (!coming || abs(y + 1 - bat[p]) > BAT / 2f + 1) return
        val speed = minOf(MOST_SPEED, abs(dx) * 1.08f)
        dx = if (p == 0) speed else -speed
        dy = (y + 1 - bat[p]) / (BAT / 2f) * speed * 0.8f
        x = if (p == 0) face + 2 else face - 2
    }

    /** Only the host scores; the friend hears it. */
    private fun point(p: Int) {
        score[p]++; scorer = p; serveAt = now + 1200
        if (apart) say("Z ${score[0]} ${score[1]}")
        serve(if (p == 0) 1 else -1)
    }

    private fun field(): Screen {
        val s = Screen(width, 64); s.clear()
        if (result() != null) return s
        // The net: where the two backpacks meet, or the middle of one.
        for (yy in 0 until 64 step 4) { s.fill(width / 2 - 1, yy, 1, 2, Colours.DIM); s.fill(width / 2, yy, 1, 2, Colours.DIM) }
        // Each score on its own side.
        s.text("${score[0]}", width / 4 - 2, 2, Colours.PLAYER[0], 2)
        s.text("${score[1]}", width * 3 / 4 - 2, 2, Colours.PLAYER[1], 2)
        for (p in 0..1) s.fill(if (p == 0) 1 else width - 3, (bat[p] - BAT / 2f).toInt(), 2, BAT, Colours.PLAYER[p])
        if (here && (now >= serveAt || (now / 200) % 2 == 0L)) s.fill(x.toInt(), y.toInt(), 2, 2, Colours.WHITE)
        return s
    }

    private fun part(from: Int): Screen {
        val all = field(); val s = Screen()
        for (yy in 0 until 64) for (xx in 0 until 64) s.set(xx, yy, all.pixels[yy * width + from + xx])
        return s
    }

    override fun draw(s: Screen) {
        result()?.let { return s.wins(it) }
        part(if (court == 1) 64 else 0).pixels.copyInto(s.pixels)
    }

    /** The friend's backpack, until their phone runs its own half: the right half, as the host sees it. */
    override fun backpack(player: Int): Screen? = if (!apart || player != 1 || court != 0) null else result()?.let { Screen().also { s -> s.wins(it) } } ?: part(64)

    companion object {
        const val FIRST_TO = 5
        const val BAT = 12
        const val BAT_SPEED = 110f
        const val BOT_SPEED = 38f
        const val SERVE_SPEED = 30f
        const val MOST_SPEED = 70f
    }
}
