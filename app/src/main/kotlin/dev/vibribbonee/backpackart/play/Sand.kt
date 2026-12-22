package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * What a grain of the sand box can be. [density] decides what sinks through what: gases 0, liquids 1–2, powders 3,
 * and anything that stays put [FIXED]. [pen] is whether the phone offers it; steam and stone only come from mixing.
 */
enum class Grain(val colour: Int, val density: Int, val pen: Boolean = true) {
    EMPTY(0x000000, 0, pen = false),
    SAND(0xD8B060, 3), WATER(0x1E5AFF, 2), WALL(0x808080, FIXED), PLANT(0x20B030, FIXED), FIRE(0xFF5010, 0),
    OIL(0x6A3A18, 1), SALT(0xF0F0F0, 3), LAVA(0xFF2000, 2), ICE(0x9AE8FF, FIXED), GUNPOWDER(0x505058, 3),
    SPOUT(0x0A2A90, FIXED), TORCH(0xB03000, FIXED),
    STEAM(0x6C7078, 0, pen = false), STONE(0x4A3E36, 3, pen = false),
    ;
    val burns get() = this == PLANT || this == OIL || this == GUNPOWDER
    val liquid get() = this == WATER || this == OIL || this == LAVA
    val powder get() = density == 3

    companion object {
        /** What the phone's buttons pick, in this order; the last button rubs out. */
        val pens = entries.filter { it.pen }
    }
}

private const val FIXED = 9

/**
 * A falling sand box: pour grains with a finger and watch them settle, flow, grow, burn and blow up.
 * [Input.Down] and [Input.Up] hold the pen, [Input.Touch] moves it (it keeps pouring while held still).
 * [Input.Button]: 0 until [Grain.pens] size picks a grain, [ERASER] rubs out, [SIZES] + n picks a pen size, [CLEAR].
 */
class FallingSand(random: Random) : LiveGame(random) {
    val grid = Array(64 * 64) { Grain.EMPTY }
    private val life = IntArray(64 * 64)
    private val moved = BooleanArray(64 * 64)
    /** Each player's pen, so friends with phones of their own pour side by side. */
    private val pens = arrayOfNulls<Grain>(Staged.MAX_PLAYERS).also { it.fill(Grain.SAND) }
    private val sizes = IntArray(Staged.MAX_PLAYERS) { 1 }
    private val down = BooleanArray(Staged.MAX_PLAYERS)
    private val xs = IntArray(Staged.MAX_PLAYERS) { -1 }
    private val ys = IntArray(Staged.MAX_PLAYERS) { -1 }
    private var frame = 0
    val pen: Grain? get() = pens[0]
    val size: Int get() = sizes[0]

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Button -> { val p = e.player.coerceIn(0, Staged.MAX_PLAYERS - 1); when (e.button) {
                in Grain.pens.indices -> pens[p] = Grain.pens[e.button]
                ERASER -> pens[p] = null
                CLEAR -> { grid.fill(Grain.EMPTY); life.fill(0) }
                in SIZES until SIZES + 3 -> sizes[p] = e.button - SIZES
            } }
            is Input.Down -> down[e.player.coerceIn(0, Staged.MAX_PLAYERS - 1)] = true
            // A new touch starts where it lands, not with a line from the last one.
            is Input.Up -> { val p = e.player.coerceIn(0, Staged.MAX_PLAYERS - 1); down[p] = false; xs[p] = -1; ys[p] = -1 }
            is Input.Touch -> {
                val p = e.player.coerceIn(0, Staged.MAX_PLAYERS - 1)
                // Pour along the way from the last point, so a quick stroke leaves no gaps.
                val sx = xs[p]; val sy = ys[p]
                val x = e.x.coerceIn(0, 63); val y = e.y.coerceIn(0, 63)
                xs[p] = x; ys[p] = y; down[p] = true
                if (sx < 0) { pour(x, y, p); return }
                val n = maxOf(kotlin.math.abs(x - sx), kotlin.math.abs(y - sy)).coerceAtLeast(1)
                for (k in 1..n) pour(sx + (x - sx) * k / n, sy + (y - sy) * k / n, p)
            }
            else -> {}
        }
    }

    private var last = -1L

    /** The world moves by the clock, not by frames: sending a busy picture takes longer, so it takes more steps then. */
    override fun tick(now: Long) {
        val steps = if (last < 0) 1 else ((now - last) / STEP_MS).toInt().coerceIn(1, 4)
        last = now
        repeat(steps) {
            for (p in down.indices) if (down[p] && xs[p] >= 0) pour(xs[p], ys[p], p)
            step()
        }
    }

    /** One pour of [player]'s pen at ([cx], [cy]). Things that flow come out sprinkled; walls and the eraser draw solid. */
    fun pour(cx: Int, cy: Int, player: Int = 0) {
        val r = intArrayOf(0, 1, 3)[sizes[player]]
        val g = pens[player]
        for (dy in -r..r) for (dx in -r..r) {
            if (dx * dx + dy * dy > r * r + r) continue
            val px = cx + dx; val py = cy + dy
            if (px !in 0..63 || py !in 0..63) continue
            val i = py * 64 + px
            when {
                g == null -> grid[i] = Grain.EMPTY
                g.density == FIXED -> grid[i] = g
                grid[i] == Grain.EMPTY && (r == 0 || random.nextInt(3) == 0) -> { grid[i] = g; life[i] = if (g == Grain.FIRE) 12 + random.nextInt(12) else 0 }
            }
        }
    }

    /** One step of the world, from the bottom up so falling grains move once; rows alternate direction so piles stay even. */
    fun step() {
        frame++
        moved.fill(false)
        for (y in 63 downTo 0) {
            val leftFirst = (y + frame) % 2 == 0
            for (k in 0 until 64) {
                val x = if (leftFirst) k else 63 - k
                val i = y * 64 + x
                if (moved[i]) continue
                when (grid[i]) {
                    Grain.EMPTY, Grain.WALL -> {}
                    Grain.SAND, Grain.STONE -> fall(i, x, y)
                    Grain.SALT -> { if (touching(x, y, Grain.WATER, 0.04f) >= 0) grid[i] = Grain.EMPTY else { melt(x, y, 0.05f); fall(i, x, y) } }
                    Grain.GUNPOWDER -> fall(i, x, y)
                    Grain.WATER -> flow(i, x, y, 3)
                    Grain.OIL -> flow(i, x, y, 2)
                    Grain.LAVA -> lava(i, x, y)
                    Grain.PLANT -> touching(x, y, Grain.WATER, 0.03f).let { if (it >= 0) grid[it] = Grain.PLANT }
                    Grain.ICE -> touching(x, y, Grain.WATER, 0.01f).let { if (it >= 0) grid[it] = Grain.ICE }
                    Grain.FIRE -> fire(i, x, y)
                    Grain.STEAM -> steam(i, x, y)
                    Grain.SPOUT -> spill(x, y, Grain.WATER, 0.3f)
                    Grain.TORCH -> if (y > 0 && grid[i - 64] == Grain.EMPTY && random.nextFloat() < 0.6f) { grid[i - 64] = Grain.FIRE; life[i - 64] = 6 + random.nextInt(8); moved[i - 64] = true }
                }
            }
        }
    }

    /** Whether a grain of [g] can move into [to]: into what is lighter and does not stay put. */
    private fun sinks(g: Grain, to: Int) = grid[to].density < g.density && grid[to].density != FIXED

    private fun swap(a: Int, b: Int) {
        val g = grid[a]; grid[a] = grid[b]; grid[b] = g
        val l = life[a]; life[a] = life[b]; life[b] = l
        moved[b] = true; moved[a] = true
    }

    private fun fall(i: Int, x: Int, y: Int): Boolean {
        if (y == 63) return false
        val g = grid[i]
        if (sinks(g, i + 64)) { swap(i, i + 64); return true }
        val first = if (random.nextBoolean()) -1 else 1
        for (d in intArrayOf(first, -first)) {
            val nx = x + d
            if (nx in 0..63 && sinks(g, i + 64 + d) && grid[i + d].density < 3) { swap(i, i + 64 + d); return true }
        }
        return false
    }

    /** Down, else sideways up to [spread] cells. */
    private fun flow(i: Int, x: Int, y: Int, spread: Int) {
        if (fall(i, x, y)) return
        val g = grid[i]
        val d = if (random.nextBoolean()) -1 else 1
        for (dir in intArrayOf(d, -d)) {
            var to = -1
            for (k in 1..spread) {
                val nx = x + dir * k
                if (nx !in 0..63 || !sinks(g, y * 64 + nx)) break
                to = y * 64 + nx
            }
            if (to >= 0) { swap(i, to); return }
        }
    }

    private fun lava(i: Int, x: Int, y: Int) {
        // Water turns it to stone in a puff of steam; what burns catches; ice melts.
        val w = touching(x, y, Grain.WATER, 1f)
        if (w >= 0) { grid[i] = Grain.STONE; grid[w] = Grain.STEAM; life[w] = steamLife(); return }
        burn(x, y, 0.1f); melt(x, y, 0.1f)
        if (random.nextInt(3) == 0) flow(i, x, y, 1)
    }

    private fun fire(i: Int, x: Int, y: Int) {
        val w = touching(x, y, Grain.WATER, 1f)
        if (w >= 0) { grid[i] = Grain.STEAM; life[i] = steamLife(); return }
        burn(x, y, 0.25f); melt(x, y, 0.05f)
        // Something burning stays where it is and sends flames up; a flame flickers upwards and dies out.
        if (life[i] >= BURNING) {
            if (--life[i] == BURNING) grid[i] = Grain.EMPTY
            else if (y > 0 && grid[i - 64] == Grain.EMPTY && random.nextInt(3) == 0) { grid[i - 64] = Grain.FIRE; life[i - 64] = 4 + random.nextInt(6); moved[i - 64] = true }
            return
        }
        if (--life[i] <= 0) { grid[i] = Grain.EMPTY; return }
        if (y > 0) {
            val nx = (x + random.nextInt(-1, 2)).coerceIn(0, 63)
            val to = (y - 1) * 64 + nx
            if (grid[to] == Grain.EMPTY && random.nextInt(3) > 0) swap(i, to)
        }
    }

    private fun steam(i: Int, x: Int, y: Int) {
        if (--life[i] <= 0) { grid[i] = if (random.nextInt(3) == 0) Grain.WATER else Grain.EMPTY; return }
        val nx = (x + random.nextInt(-1, 2)).coerceIn(0, 63)
        val to = if (y > 0) (y - 1) * 64 + nx else -1
        if (to >= 0 && (grid[to] == Grain.EMPTY || grid[to].liquid)) swap(i, to)
        else { val side = y * 64 + nx; if (grid[side] == Grain.EMPTY) swap(i, side) }
    }

    /** Sets fire to what burns next to ([x], [y]); gunpowder goes off. */
    private fun burn(x: Int, y: Int, chance: Float) {
        for (n in around(x, y)) if (grid[n].burns && random.nextFloat() < chance) {
            if (grid[n] == Grain.GUNPOWDER) blast(n % 64, n / 64)
            else { val oil = grid[n] == Grain.OIL; grid[n] = Grain.FIRE; life[n] = BURNING + if (oil) 25 + random.nextInt(15) else 10 + random.nextInt(10); moved[n] = true }
        }
    }

    private fun melt(x: Int, y: Int, chance: Float) { for (n in around(x, y)) if (grid[n] == Grain.ICE && random.nextFloat() < chance) grid[n] = Grain.WATER }

    /** Everything but walls within a few cells turns to flame; gunpowder in it goes off in the next steps. */
    private fun blast(cx: Int, cy: Int) {
        val r = 4
        for (dy in -r..r) for (dx in -r..r) {
            val px = cx + dx; val py = cy + dy
            if (px !in 0..63 || py !in 0..63 || dx * dx + dy * dy > r * r) continue
            val i = py * 64 + px
            if (grid[i] == Grain.WALL || grid[i] == Grain.GUNPOWDER && (dx != 0 || dy != 0)) continue
            grid[i] = Grain.FIRE; life[i] = 4 + random.nextInt(8); moved[i] = true
        }
    }

    /** Puts [g] in an empty cell next to ([x], [y]), below first. */
    private fun spill(x: Int, y: Int, g: Grain, chance: Float) {
        if (random.nextFloat() >= chance) return
        val spots = around(x, y).filter { grid[it] == Grain.EMPTY }
        val to = spots.firstOrNull { it / 64 > y } ?: spots.randomOrNull(random) ?: return
        grid[to] = g; moved[to] = true
    }

    /** A neighbour of ([x], [y]) holding [g], picked with [chance]; -1 when there is none or the chance missed. */
    private fun touching(x: Int, y: Int, g: Grain, chance: Float): Int {
        if (random.nextFloat() >= chance) return -1
        return around(x, y).filter { grid[it] == g }.randomOrNull(random) ?: -1
    }

    private fun around(x: Int, y: Int) = buildList(4) {
        if (y > 0) add((y - 1) * 64 + x); if (y < 63) add((y + 1) * 64 + x)
        if (x > 0) add(y * 64 + x - 1); if (x < 63) add(y * 64 + x + 1)
    }

    private fun steamLife() = 30 + random.nextInt(50)

    override fun draw(s: Screen) {
        for (i in grid.indices) s.pixels[i] = when (val g = grid[i]) {
            Grain.FIRE -> if (life[i] % BURNING > 8) 0xFFB020 else g.colour
            else -> g.colour
        }
        // With friends pouring too, each finger shows in its player's colour, blinking.
        if (down.count { it } > 1 || down.indices.any { it > 0 && down[it] }) for (p in down.indices)
            if (down[p] && xs[p] >= 0 && frame / 4 % 2 == 0) s.pixels[ys[p] * 64 + xs[p]] = Colours.PLAYER[p]
    }

    companion object {
        val ERASER = Grain.pens.size
        const val SIZES = 20
        const val CLEAR = 30
        /** About 30 steps a second, whatever the frame rate. */
        private const val STEP_MS = 33L
        /** Fire's life from here up is something burning in place, with [life] - [BURNING] steps to go. */
        private const val BURNING = 1000
    }
}
