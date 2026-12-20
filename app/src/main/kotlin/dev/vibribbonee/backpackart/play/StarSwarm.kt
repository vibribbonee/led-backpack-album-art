package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * A space shooter of our own: a ship at the bottom fires by itself and moves with the thumb stick. Rows of
 * aliens sway above; now and then one leaves its row and swoops down, dropping a shot, then comes back round.
 * Three lives; each cleared wave dives faster.
 */
class StarSwarm(random: Random, now: Long) : LiveGame(random) {
    var score = 0; private set
    var lives = 3; private set
    var wave = 1; private set
    var shipX = 31f; private set
    private var push = 0f
    private var now = now
    private var nextShot = now
    private var nextDive = now + 2500
    private var safeUntil = now + 1500
    private var waveAt = now

    /** An alien's place in the rows, and where it is while it dives. */
    class Alien(val row: Int, val col: Int) {
        var alive = true; var diving = false
        var x = 0f; var y = 0f; var t = 0f; var side = 1f; var shot = false
    }
    val aliens = mutableListOf<Alien>()
    private class Shot(var x: Float, var y: Float, val up: Boolean)
    private val shots = mutableListOf<Shot>()
    private val stars = List(12) { floatArrayOf(random.nextInt(64).toFloat(), random.nextInt(64).toFloat()) }

    init { fill() }

    private fun fill() {
        aliens.clear()
        for (r in 0 until ROWS) for (c in 0 until COLS) aliens += Alien(r, c)
        waveAt = now
    }

    /** The rows sway a whole LED at a time, so few LEDs change between frames. */
    private fun sway() = ((now - waveAt) / SWAY_MS % 8).toInt().let { if (it < 4) it else 8 - it } - 2
    private fun homeX(a: Alien) = 6f + a.col * 9 + sway()
    private fun homeY(a: Alien) = 6f + a.row * 7

    override fun result() = if (lives <= 0) -1 else null
    override fun feedback(player: Int) = if (player == 0) Feedback(score, if (lives <= 0) News.LOST else News.NONE) else null

    override fun input(e: Input, now: Long) {
        if (e is Input.Tilt && e.player == 0) push = (-e.x).coerceIn(-10f, 10f) / 10f
        if (e is Input.Button && e.player == 0 && e.button in 0..1) shipX = (shipX + if (e.button == 0) -4 else 4).coerceIn(2f, 61f)
    }

    override fun tick(now: Long) {
        val dt = (now - this.now).coerceIn(0, 100) / 1000f
        this.now = now
        if (lives <= 0) return
        shipX = (shipX + push * SHIP_SPEED * dt).coerceIn(2f, 61f)
        for (s in stars) { s[1] += 6 * dt; if (s[1] >= 64) { s[1] = 0f; s[0] = random.nextInt(64).toFloat() } }
        if (now >= nextShot) { shots += Shot(shipX, 54f, true); nextShot = now + SHOT_MS }
        for (s in shots) s.y += (if (s.up) -SHOT_SPEED else ALIEN_SHOT_SPEED + wave * 4) * dt
        shots.removeAll { it.y < -2 || it.y > 66 }

        // One dives at a time, more often each wave.
        val alive = aliens.filter { it.alive }
        if (now >= nextDive && alive.none { it.diving }) alive.filter { !it.diving }.randomOrNull(random)?.let {
            it.diving = true; it.t = 0f; it.x = homeX(it); it.y = homeY(it); it.side = if (it.x < 32) 1f else -1f; it.shot = false
        }
        for (a in alive.filter { it.diving }) {
            a.t += dt * (0.45f + wave * 0.08f)
            // A loop out to the side, then down past the ship, aiming a little at it.
            a.y = homeY(a) + a.t * 70
            a.x = homeX(a) + a.side * sin(a.t * 5f) * 14 + (shipX - homeX(a)) * minOf(1f, a.t * 0.9f)
            if (!a.shot && a.y > 26) { a.shot = true; shots += Shot(a.x, a.y + 3, false) }
            if (a.y > 68) { a.diving = false; nextDive = now + maxOf(700L, DIVE_MS - wave * 250L) }
        }

        // Our shots against the aliens.
        for (s in shots.filter { it.up }) aliens.firstOrNull { a -> a.alive && abs(s.x - x(a) - 2) <= 2.5f && s.y in y(a) - 1..y(a) + 4 }?.let { a ->
            a.alive = false; s.y = -10f; score += if (a.diving) 30 else 10
            if (a.diving) nextDive = now + DIVE_MS
        }
        // Theirs, and divers, against the ship.
        if (now >= safeUntil) {
            val hitShot = shots.firstOrNull { !it.up && abs(it.x - shipX) <= 2.5f && it.y in 55f..61f }
            val rammed = alive.firstOrNull { it.diving && abs(x(it) + 2 - shipX) <= 4 && y(it) + 4 in 55f..62f }
            if (hitShot != null || rammed != null) {
                hitShot?.let { it.y = 100f }; rammed?.let { it.alive = false }
                lives--; safeUntil = now + SAFE_MS
            }
        }
        if (aliens.none { it.alive }) { wave++; shots.clear(); fill(); nextDive = now + 2000; safeUntil = now + 1000 }
    }

    private fun x(a: Alien) = if (a.diving) a.x else homeX(a)
    private fun y(a: Alien) = if (a.diving) a.y else homeY(a)

    override fun draw(s: Screen) {
        if (lives <= 0) return s.over("POINTS", score)
        s.clear()
        for (st in stars) s.set(st[0].toInt(), st[1].toInt(), 0x202838)
        val flap = (now / 300 % 2).toInt()
        for (a in aliens) if (a.alive) {
            val x = x(a).toInt(); val y = y(a).toInt(); val c = ROW_COLOURS[a.row]
            // A small bug: body, eyes, and legs that flap.
            s.fill(x + 1, y, 3, 1, c); s.fill(x, y + 1, 5, 2, c)
            s.set(x + 1, y + 1, Colours.BLACK); s.set(x + 3, y + 1, Colours.BLACK)
            s.set(x + flap, y + 3, c); s.set(x + 4 - flap, y + 3, c)
        }
        for (sh in shots) s.fill(sh.x.toInt(), sh.y.toInt(), 1, 2, if (sh.up) Colours.YELLOW else Colours.RED)
        // The ship, blinking while it is safe after a hit.
        if (now >= safeUntil || (now / 120) % 2 == 0L) {
            val x = shipX.toInt()
            s.set(x, 56, Colours.WHITE); s.fill(x - 1, 57, 3, 2, Colours.WHITE); s.fill(x - 2, 59, 5, 2, 0x40A0FF)
        }
        for (l in 0 until lives - 1) s.fill(1 + l * 4, 63, 3, 1, 0x40A0FF)
        s.text("$score", 64 - s.textWidth("$score") - 1, 58, Colours.GREY)
    }

    companion object {
        const val ROWS = 3; const val COLS = 6
        val ROW_COLOURS = intArrayOf(0xF04060, 0xF0A020, 0x40D060)
        const val SHIP_SPEED = 55f
        const val SHOT_MS = 350L; const val SHOT_SPEED = 80f; const val ALIEN_SHOT_SPEED = 32f
        const val DIVE_MS = 2600L; const val SWAY_MS = 450L; const val SAFE_MS = 1500L
    }
}
