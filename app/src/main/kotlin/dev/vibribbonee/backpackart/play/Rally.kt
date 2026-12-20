package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.random.Random

/**
 * Bat and ball over two backpacks side by side: the field is both screens, so the ball flies from one backpack to
 * the other. Each moves their bat with the stick on their own phone. Alone, the phone plays the far bat on one
 * backpack. First to [FIRST_TO] points.
 */
class Rally(random: Random, players: Int, now: Long) : LiveGame(random) {
    private val apart = players >= 2
    /** The field: one backpack wide alone, two together. */
    val width = if (apart) 128 else 64
    val score = IntArray(2)
    val bat = floatArrayOf(32f, 32f)
    private val push = FloatArray(2)
    var x = 0f; private set
    var y = 0f; private set
    private var dx = 0f; private var dy = 0f
    private var serveAt = now + 1200
    private var scorer = -1
    private var now = now

    init { serve(if (random.nextBoolean()) 1 else -1) }

    private fun serve(toward: Int) {
        x = width / 2f - 1; y = 31f; dx = SERVE_SPEED * toward; dy = (random.nextFloat() - 0.5f) * SERVE_SPEED
    }

    override fun result() = score.indexOfFirst { it >= FIRST_TO }.takeIf { it >= 0 }
    override fun feedback(player: Int) = if (player > 1) null else Feedback(score[player], when {
        result() == player -> News.WON
        result() != null -> News.LOST
        scorer == player && now < serveAt -> News.POINT
        else -> News.NONE
    })

    override fun input(e: Input, now: Long) {
        // The stick sends how far it leans, as the phone's gravity would: up to about 10.
        if (e is Input.Tilt && e.player <= 1 && (apart || e.player == 0)) push[e.player] = e.y.coerceIn(-10f, 10f) / 10f
    }

    override fun tick(now: Long) {
        val dt = (now - this.now).coerceIn(0, 100) / 1000f
        this.now = now
        if (result() != null) return
        if (!apart) {
            // The phone follows the ball, a little slower than it could, and only when the ball comes its way.
            val aim = if (dx > 0) y + 1 else 32f
            push[1] = ((aim - bat[1]) / 6f).coerceIn(-BOT_SPEED / BAT_SPEED, BOT_SPEED / BAT_SPEED)
        }
        for (p in 0..1) bat[p] = (bat[p] + push[p] * BAT_SPEED * dt).coerceIn(BAT / 2f, 64 - BAT / 2f)
        if (now < serveAt) return
        x += dx * dt; y += dy * dt
        if (y < 0) { y = -y; dy = abs(dy) }
        if (y > 62) { y = 124 - y; dy = -abs(dy) }
        hit(0, 2f); hit(1, width - 4f)
        if (x < -2) point(1) else if (x > width) point(0)
    }

    /** Bats are two LEDs wide at [face]: the ball bounces off, faster, and steeper the further from the middle. */
    private fun hit(p: Int, face: Float) {
        val coming = if (p == 0) dx < 0 && x <= face + 1 && x > face - 2 else dx > 0 && x + 1 >= face && x < face + 2
        if (!coming || abs(y + 1 - bat[p]) > BAT / 2f + 1) return
        val speed = minOf(MOST_SPEED, abs(dx) * 1.08f)
        dx = if (p == 0) speed else -speed
        dy = (y + 1 - bat[p]) / (BAT / 2f) * speed * 0.8f
        x = if (p == 0) face + 2 else face - 2
    }

    private fun point(p: Int) {
        score[p]++; scorer = p; serveAt = now + 1200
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
        if (now >= serveAt || (now / 200) % 2 == 0L) s.fill(x.toInt(), y.toInt(), 2, 2, Colours.WHITE)
        return s
    }

    private fun part(from: Int): Screen {
        val all = field(); val s = Screen()
        for (yy in 0 until 64) for (xx in 0 until 64) s.set(xx, yy, all.pixels[yy * width + from + xx])
        return s
    }

    override fun draw(s: Screen) {
        result()?.let { return s.wins(it) }
        val p = part(0)
        System.arraycopy(p.pixels, 0, s.pixels, 0, s.pixels.size)
    }

    /** The second backpack shows the right half of the field. */
    override fun backpack(player: Int): Screen? = if (!apart || player != 1) null else result()?.let { Screen().also { s -> s.wins(it) } } ?: part(64)

    companion object {
        const val FIRST_TO = 5
        const val BAT = 12
        const val BAT_SPEED = 70f
        const val BOT_SPEED = 38f
        const val SERVE_SPEED = 30f
        const val MOST_SPEED = 70f
    }
}
