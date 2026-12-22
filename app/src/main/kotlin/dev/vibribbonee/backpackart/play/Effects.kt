package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.image.Rgb
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Light effects the phone works out live, so they never repeat. Each keeps to a handful of colours: every colour that
 * changes costs a packet per strip of the panel, and fewer packets is more frames a second.
 */
enum class Effect(val takesColour: Boolean, val tilts: Boolean = false, val make: (Random, Int, Long) -> LiveGame) {
    FIRE(false, make = { r, _, t -> Fire(r, t) }),
    PLASMA(false, make = { r, _, t -> Plasma(r, t) }),
    RAIN(true, make = { r, c, t -> Rain(r, c, t) }),
    STARFIELD(false, make = { r, _, t -> Starfield(r, t) }),
    RIPPLES(true, make = { r, c, t -> Ripples(r, c, t) }),
    SAND(false, make = { r, _, t -> Sand(r, t) }),
    LAVA_LAMP(true, make = { r, c, t -> LavaLamp(r, c, t) }),
    LIQUID(true, tilts = true, make = { r, c, t -> Liquid(r, c, t) }),
    BEAT(true, make = { r, c, t -> BeatPulse(r, c, t) }),
    HEART(true, make = { r, c, t -> HeartBeat(r, c, t) }),
}

/**
 * Pulses to the song's tempo ([Tempo]): a ring of colour grows out from the middle on each beat and fades, so the
 * backpack throbs in time with the music. With no tempo known it keeps a steady 120. A tap drops a beat of its own.
 */
internal class BeatPulse(random: Random, private val colour: Int, now: Long) : LiveGame(random) {
    private var now = now
    private var tapAt = -10_000L
    private var lastBeat = -1L
    private var flash = 0f // 0..1, 1 right on a beat

    override fun input(e: Input, now: Long) { if (e is Input.Touch || e is Input.Down) tapAt = now }
    override fun tick(now: Long) {
        this.now = now
        // A new beat whenever the phase wraps; a tap counts as one too.
        val period = Tempo.periodMs()
        val beat = (now - Tempo.anchorMs).floorDiv(period)
        if (beat != lastBeat) { lastBeat = beat; flash = 1f }
        if (now - tapAt in 0..60) flash = 1f
        flash = (flash - (now - this.pLast).coerceIn(0, 200) / period.toFloat()).coerceAtLeast(0f)
        pLast = now
    }
    private var pLast = now

    // A few brightness steps, dark to full, so the pulse keeps to a handful of colours like the other effects.
    private val ramp = shades(colour, STEPS)

    override fun draw(s: Screen) {
        // A disc the size of the beat, brightest in the middle, over the darkest step so it is never fully dark.
        val r = (4 + (1f - flash) * 40).let { it * it }
        for (y in 0 until 64) for (x in 0 until 64) {
            val dx = x - 31.5f; val dy = y - 31.5f; val d = dx * dx + dy * dy
            val lit = (1f - d / r).coerceIn(0f, 1f) * flash
            s.pixels[y * 64 + x] = ramp[(lit * (STEPS - 1)).toInt().coerceIn(0, STEPS - 1)]
        }
    }

    private companion object { const val STEPS = 7 }
}

/** Shades of [c] from dark to full and on towards white, [n] of them. */
internal fun shades(c: Int, n: Int): IntArray = IntArray(n) { i ->
    val t = (i + 1f) / n
    fun ch(v: Int) = if (t <= 0.75f) (v * t / 0.75f).toInt() else (v + (255 - v) * (t - 0.75f) / 0.25f * 0.6f).toInt()
    ch(c shr 16 and 255).coerceIn(0, 255) shl 16 or (ch(c shr 8 and 255).coerceIn(0, 255) shl 8) or ch(c and 255).coerceIn(0, 255)
}

/** A step every [ms], however often it is ticked. */
internal abstract class Stepped(random: Random, now: Long, private val ms: Long) : LiveGame(random) {
    private var next = now
    protected var now = now
    override fun tick(now: Long) {
        this.now = now
        var n = 0
        while (now >= next && n < 3) { step(); next += ms; n++ }
        if (now > next + 1000) next = now
    }
    abstract fun step()
    override fun input(e: Input, now: Long) {}
}

/** Fire: heat rises from the bottom, spreads and cools. A tap is a gust of flame. */
internal class Fire(random: Random, now: Long) : Stepped(random, now, 60) {
    private val heat = IntArray(64 * 66)
    private val colours = intArrayOf(0, 0x300000, 0x801000, 0xD02800, 0xFF6000, 0xFFA020, 0xFFE070)
    private var gustX = -1; private var gustUntil = 0L

    override fun step() {
        for (x in 0 until 64) {
            val hot = random.nextInt(100) < 55 || (gustX >= 0 && abs(x - gustX) < 8 && now < gustUntil)
            heat[65 * 64 + x] = if (hot) 230 + random.nextInt(26) else random.nextInt(60)
            heat[64 * 64 + x] = heat[65 * 64 + x]
        }
        for (y in 0 until 64) for (x in 0 until 64) {
            val below = (y + 1) * 64
            val sum = heat[below + (x + 63) % 64] + heat[below + x] + heat[below + (x + 1) % 64] + heat[(y + 2) * 64 + x]
            heat[y * 64 + x] = (sum / 4 - random.nextInt(1, 4)).coerceAtLeast(0)
        }
    }

    override fun input(e: Input, now: Long) { if (e is Input.Touch) { gustX = e.x; gustUntil = now + 800 } }
    override fun draw(s: Screen) { for (i in 0 until 4096) s.pixels[i] = colours[(heat[i] * colours.size / 256).coerceIn(0, colours.size - 1)] }
}

/** Plasma: waves running through each other at speeds that never line up again, in a slowly turning rainbow. */
internal class Plasma(random: Random, now: Long) : Stepped(random, now, 70) {
    private var t = random.nextFloat() * 100
    private val bands = 8
    override fun step() { t += 0.045f }
    override fun draw(s: Screen) {
        val cx = 32 + 20 * sin(t * 0.37f); val cy = 32 + 20 * cos(t * 0.29f)
        val turn = t * 0.05f
        for (y in 0 until 64) for (x in 0 until 64) {
            val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
            val v = sin(x * 0.11f + t) + sin(y * 0.09f - t * 1.31f) + sin((x + y) * 0.06f + t * 0.71f) + sin(d * 0.15f - t * 1.7f)
            val band = (((v + 4) / 8 + turn) * bands).toInt().mod(bands)
            s.pixels[y * 64 + x] = hue(band / bands.toFloat())
        }
    }
    private fun hue(h: Float) = dev.vibribbonee.backpackart.image.Rgb.hue(h)
}

/** Rain: drops fall with a short trail and splash on the ground. A tap is a cloudburst there. */
internal class Rain(random: Random, colour: Int, now: Long) : Stepped(random, now, 50) {
    private class Drop(var x: Float, var y: Float, val speed: Float)
    private class Bit(var x: Float, var y: Float, var dx: Float, var dy: Float, var life: Int)
    private val drops = mutableListOf<Drop>()
    private val bits = mutableListOf<Bit>()
    private val c = shades(colour, 4)
    private var burstX = -1; private var burstUntil = 0L

    override fun step() {
        repeat(2) { drops += Drop(random.nextInt(64).toFloat(), -3f, random.nextDouble(1.6, 3.2).toFloat()) }
        if (now < burstUntil) repeat(4) { drops += Drop((burstX + random.nextInt(-6, 7)).toFloat(), -3f, 3f) }
        for (d in drops) d.y += d.speed
        for (d in drops.filter { it.y >= 61 }) repeat(3) { bits += Bit(d.x, 61f, random.nextDouble(-1.0, 1.0).toFloat(), random.nextDouble(-1.6, -0.6).toFloat(), 6) }
        drops.removeAll { it.y >= 61 }
        for (b in bits) { b.x += b.dx; b.y += b.dy; b.dy += 0.35f; b.life-- }
        bits.removeAll { it.life <= 0 || it.y > 62 }
    }

    override fun input(e: Input, now: Long) { if (e is Input.Touch) { burstX = e.x; burstUntil = now + 1200 } }

    override fun draw(s: Screen) {
        s.fill(0, 62, 64, 2, c[0])
        for (d in drops) { val x = d.x.toInt(); val y = d.y.toInt(); s.set(x, y - 2, c[1]); s.set(x, y - 1, c[2]); s.set(x, y, c[3]) }
        for (b in bits) s.set(b.x.toInt(), b.y.toInt(), c[2])
    }
}

/** Flying through stars: they come from the middle and stream past. A tap is a jump to light speed. */
internal class Starfield(random: Random, now: Long) : Stepped(random, now, 60) {
    private class Star(var x: Float, var y: Float, var z: Float)
    private val stars = List(170) { Star(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat()) }
    private var speed = 0.018f; private var boostUntil = 0L
    private val c = intArrayOf(0x303040, 0x707090, 0xC0C0E0, 0xFFFFFF)

    override fun step() {
        val v = if (now < boostUntil) 0.06f else speed
        for (st in stars) { st.z -= v; if (st.z <= 0.02f) { st.x = random.nextFloat() * 2 - 1; st.y = random.nextFloat() * 2 - 1; st.z = 1f } }
    }

    override fun input(e: Input, now: Long) { if (e is Input.Touch) boostUntil = now + 1500 }

    override fun draw(s: Screen) {
        val streak = now < boostUntil
        for (st in stars) {
            val px = (32 + st.x / st.z * 24).toInt(); val py = (32 + st.y / st.z * 24).toInt()
            val b = c[((1 - st.z) * 4).toInt().coerceIn(0, 3)]
            if (streak) { val qx = (32 + st.x / (st.z + 0.08f) * 24).toInt(); val qy = (32 + st.y / (st.z + 0.08f) * 24).toInt(); s.line(qx, qy, px, py, b) }
            else if (st.z < 0.3f) s.fill(px, py, 2, 2, b) else s.set(px, py, b)
        }
    }
}

/** Water ripples: drops fall now and then, and where you tap. */
internal class Ripples(random: Random, colour: Int, now: Long) : Stepped(random, now, 50) {
    private var a = FloatArray(4096); private var b = FloatArray(4096)
    private val c = shades(colour, 5)
    private var nextDrop = now

    override fun step() {
        if (now >= nextDrop) { drop(random.nextInt(4, 60), random.nextInt(4, 60), 220f); nextDrop = now + random.nextLong(300, 1200) }
        for (y in 1 until 63) for (x in 1 until 63) {
            val i = y * 64 + x
            b[i] = ((a[i - 1] + a[i + 1] + a[i - 64] + a[i + 64]) / 2 - b[i]) * 0.96f
        }
        val t = a; a = b; b = t
    }

    private fun drop(x: Int, y: Int, v: Float) { for (dy in -2..2) for (dx in -2..2) if (dx * dx + dy * dy <= 4) a[((y + dy).coerceIn(1, 62)) * 64 + (x + dx).coerceIn(1, 62)] += v * (1 - (dx * dx + dy * dy) / 6f) }
    override fun input(e: Input, now: Long) { if (e is Input.Touch) drop(e.x, e.y, 300f) }
    override fun draw(s: Screen) {
        for (i in 0 until 4096) s.pixels[i] = c[(2 + a[i] / 18).toInt().coerceIn(0, c.size - 1)]
    }
}

/** Falling sand in changing colours, poured from above; when it fills up, the floor opens. A tap pours there. */
internal class Sand(random: Random, now: Long) : Stepped(random, now, 40) {
    private val grid = IntArray(4096)
    private val colours = intArrayOf(0xE0B060, 0xD07040, 0xC04060, 0x8060C0, 0x4090D0, 0x50B070)
    private var colour = 0; private var changeAt = 0
    private var pourX = 20f; private var pourV = 0.7f
    private var tapX = -1; private var tapUntil = 0L
    private var draining = 0

    override fun step() {
        if (++changeAt % 120 == 0) colour = (colour + 1) % colours.size
        pourX += pourV; if (pourX < 4 || pourX > 59) pourV = -pourV
        if (draining == 0) {
            pour(pourX.toInt())
            if (now < tapUntil) pour(tapX)
        }
        if (draining > 0) { draining--; for (x in 0 until 64) grid[63 * 64 + x] = 0 }
        // Bottom up, so each grain moves once; sideways in a random order so heaps stay even.
        for (y in 62 downTo 0) {
            val left = random.nextBoolean()
            for (k in 0 until 64) {
                val x = if (left) k else 63 - k
                val i = y * 64 + x; val g = grid[i]; if (g == 0) continue
                val below = i + 64
                when {
                    grid[below] == 0 -> { grid[below] = g; grid[i] = 0 }
                    x > 0 && grid[below - 1] == 0 && (x == 63 || grid[below + 1] != 0 || left) -> { grid[below - 1] = g; grid[i] = 0 }
                    x < 63 && grid[below + 1] == 0 -> { grid[below + 1] = g; grid[i] = 0 }
                }
            }
        }
        if (draining == 0 && (0 until 64).count { grid[8 * 64 + it] != 0 } > 20) draining = 90
    }

    private fun pour(x: Int) { for (dx in -1..1) if (random.nextBoolean()) grid[(x + dx).coerceIn(0, 63)] = colours[colour] }
    override fun input(e: Input, now: Long) { if (e is Input.Touch) { tapX = e.x; tapUntil = now + 600 } }
    override fun draw(s: Screen) { grid.copyInto(s.pixels) }
}

/** A lava lamp: soft blobs rise, sink and melt into each other. */
internal class LavaLamp(random: Random, colour: Int, now: Long) : Stepped(random, now, 70) {
    private val blobs = List(6) { floatArrayOf(random.nextFloat() * 64, random.nextFloat() * 64, random.nextDouble(5.0, 9.0).toFloat(), random.nextFloat() * 10) }
    private val c = shades(colour, 4).let { intArrayOf(dim(it[0]), it[1], it[2], it[3]) }
    private var t = 0f

    private fun dim(v: Int) = dev.vibribbonee.backpackart.image.Rgb.dim(v, 1f / 3)

    override fun step() {
        t += 0.05f
        for ((k, bl) in blobs.withIndex()) {
            bl[0] = 32 + 22 * sin(t * (0.21f + k * 0.03f) + bl[3])
            bl[1] = 32 + 26 * sin(t * (0.13f + k * 0.02f) + bl[3] * 2)
        }
    }

    override fun draw(s: Screen) {
        for (y in 0 until 64) for (x in 0 until 64) {
            var f = 0f
            for (bl in blobs) { val dx = x - bl[0]; val dy = y - bl[1]; f += bl[2] * bl[2] / (dx * dx + dy * dy + 1f) }
            s.pixels[y * 64 + x] = when { f > 2.2f -> c[3]; f > 1.4f -> c[2]; f > 1f -> c[1]; else -> c[0] }
        }
    }
}

/** Liquid that sloshes to whichever way the phone points down; a shake throws it about. */
internal class Liquid(random: Random, colour: Int, now: Long) : Stepped(random, now, 40) {
    val water = BooleanArray(4096)
    private var gx = 0f; private var gy = 1f
    private val c = shades(colour, 4)
    private var splash = 0
    private val orders = HashMap<Int, IntArray>()

    init { for (i in 64 * 34 until 4096) water[i] = true }

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Tilt -> { val len = sqrt(e.x * e.x + e.y * e.y); if (len > 2f) { gx = -e.x / len; gy = e.y / len } }
            is Input.Shake -> splash = 6
            is Input.Touch -> splash = 3
            else -> {}
        }
    }

    override fun step() {
        val dirs = arrayOf(intArrayOf(0, 1), intArrayOf(1, 1), intArrayOf(1, 0), intArrayOf(1, -1), intArrayOf(0, -1), intArrayOf(-1, -1), intArrayOf(-1, 0), intArrayOf(-1, 1))
        // The way down, to the nearest of eight.
        val a = Math.atan2(gx.toDouble(), gy.toDouble())
        val d = ((Math.round(a / (Math.PI / 4)).toInt()) % 8 + 8) % 8
        fun dir(k: Int) = dirs[((d + k) % 8 + 8) % 8]
        if (splash > 0) {
            splash--
            repeat(40) {
                val i = random.nextInt(4096); if (!water[i]) return@repeat
                val up = dir(4); val x = i % 64 - up[0] * random.nextInt(4, 14); val y = i / 64 - up[1] * random.nextInt(4, 14)
                if (x in 0..63 && y in 0..63 && !water[y * 64 + x]) { water[i] = false; water[y * 64 + x] = true }
            }
        }
        val down = dir(0)
        // Cells nearest the floor move first.
        for (i in orders.getOrPut(d) { (0 until 4096).sortedByDescending { (it % 64) * down[0] + (it / 64) * down[1] }.toIntArray() }) {
            if (!water[i]) continue
            val x = i % 64; val y = i / 64
            val side = if (random.nextBoolean()) 1 else -1
            for (k in intArrayOf(0, side, -side, 2 * side, -2 * side)) {
                val m = dir(k); val nx = x + m[0]; val ny = y + m[1]
                if (nx !in 0..63 || ny !in 0..63) continue
                val j = ny * 64 + nx
                if (!water[j]) { water[j] = true; water[i] = false; break }
            }
        }
    }

    override fun draw(s: Screen) {
        val up = intArrayOf(-Math.round(gx * 1.4f), -Math.round(gy * 1.4f))
        for (i in 0 until 4096) {
            if (!water[i]) { s.pixels[i] = 0; continue }
            val x = i % 64 + up[0]; val y = i / 64 + up[1]
            val surface = x !in 0..63 || y !in 0..63 || !water[y * 64 + x]
            s.pixels[i] = if (surface) c[3] else c[1 + (i * 7 + i / 64) % 2]
        }
    }
}

/**
 * A stretch of a live effect as a loop the backpack can play by itself: run it off-screen for a while, then keep the
 * part that loops most smoothly. Taps and tilting cannot reach it there, so it is the effect left to itself.
 */
object EffectLoop {
    const val FRAME_MS = 80
    private const val RUN = 140
    private const val MIN = 40
    private const val MAX = 90

    fun record(make: (Random, Long) -> LiveGame, random: Random = Random.Default): List<dev.vibribbonee.backpackart.image.GifEncoder.Frame> {
        val g = make(random, 0)
        val s = Screen()
        var t = 0L
        repeat(20) { t += FRAME_MS; g.tick(t) } // past the start, when most effects are still empty
        val frames = List(RUN) { t += FRAME_MS; g.tick(t); s.clear(); g.draw(s); dev.vibribbonee.backpackart.image.GifEncoder.Frame(s.pixels.copyOf(), FRAME_MS) }
        return dev.vibribbonee.backpackart.image.LoopFinder.shorten(frames, MIN, MAX)
    }
}
