package dev.vibribbonee.backpackart.image

import dev.vibribbonee.backpackart.play.Colours
import dev.vibribbonee.backpackart.play.Screen
import kotlin.random.Random

/** A fortune ball, a coin, a die and a slot machine: a short animation that ends on the answer, which then stays. */
enum class Chance { BALL, COIN, DIE, SLOTS, WHEEL }

/** One go of [Chance]: the answer, and the picture that leads up to it. */
class Outcome(val answer: String, val picture: PanelPicture)

object ChancePicture {
    /** Our own wording, short enough for one line of the backpack. */
    val ANSWERS = listOf(
        "YES", "NO", "MAYBE", "FOR SURE", "NO WAY", "ASK AGAIN", "DEFINITELY", "DOUBTFUL", "LOOKS GOOD", "NOT NOW",
        "OF COURSE", "TRY LATER", "SURE THING", "VERY LIKELY", "DREAM ON", "ABSOLUTELY",
    )
    /** The last frame stays this long, the most a GIF allows; then the animation plays once more. */
    private const val HOLD_MS = 655_000

    /** [choices] are for the wheel: up to [MAX_CHOICES], 1 to 6 when none. */
    fun roll(kind: Chance, random: Random, w: Int = 64, h: Int = 64, choices: List<String> = emptyList()): Outcome = when (kind) {
        Chance.BALL -> ball(random, w, h)
        Chance.COIN -> coin(random, w, h)
        Chance.DIE -> die(random, w, h)
        Chance.SLOTS -> slots(random, w, h)
        Chance.WHEEL -> wheel(random, w, h, choices)
    }

    const val MAX_CHOICES = 8
    private val WEDGES = intArrayOf(0xE03030, 0x3070F0, 0x30C050, 0xF0C020, 0xA050E0, 0xF08020, 0x20C0C0, 0xF060A0)

    /** A wheel of coloured wedges that spins, slows down and stops with one under the pointer on top. */
    private fun wheel(random: Random, w: Int, h: Int, given: List<String>): Outcome {
        val choices = given.map { it.trim().uppercase().take(15) }.filter { it.isNotEmpty() }.take(MAX_CHOICES).ifEmpty { (1..6).map { "$it" } }
        val n = choices.size.coerceAtLeast(2)
        val pick = random.nextInt(choices.size)
        val cx = w / 2; val cy = h / 2 - 5; val r = minOf(w, h) / 2 - 9
        val wedge = 2 * Math.PI / n
        // Where it stops: the picked wedge's middle under the pointer, after a few turns.
        val end = 3 * 2 * Math.PI + (pick + 0.5) * wedge + random.nextDouble(-0.35, 0.35) * wedge
        fun draw(s: Screen, turn: Double, label: String?) {
            for (y in cy - r..cy + r) for (x in cx - r..cx + r) {
                val dx = x - cx; val dy = y - cy
                if (dx * dx + dy * dy > r * r) continue
                // The angle from the top, clockwise, turned back by how far the wheel went.
                val a = (Math.atan2(dx.toDouble(), -dy.toDouble()) + turn).mod(2 * Math.PI)
                s.set(x, y, WEDGES[(a / wedge).toInt().coerceIn(0, n - 1) % WEDGES.size])
            }
            s.disc(cx, cy, 2, Colours.WHITE)
            for (k in 0..3) s.fill(cx - 3 + k, cy - r - 4 + k, 7 - 2 * k, 1, Colours.WHITE) // the pointer
            if (label != null) s.centred(label, h - 8, Colours.WHITE)
        }
        val steps = 26
        val list = (0..steps).map { i ->
            val t = i.toDouble() / steps
            val turn = end * (1 - (1 - t) * (1 - t) * (1 - t)) // fast first, easing out
            (40 + i * i / 3) to { s: Screen -> draw(s, turn, null) }
        } + listOf(HOLD_MS to { s: Screen -> draw(s, end, choices[pick]) })
        return Outcome(choices[pick], frames(w, h, list))
    }

    private fun frames(w: Int, h: Int, list: List<Pair<Int, (Screen) -> Unit>>) =
        PanelPicture(w, h, list.map { (ms, draw) -> val s = Screen(w, h); draw(s); GifEncoder.Frame(s.pixels.copyOf(), ms) })

    private fun ball(random: Random, w: Int, h: Int): Outcome {
        val answer = ANSWERS.random(random)
        val cx = w / 2; val cy = h / 2; val r = minOf(w, h) / 2 - 3
        fun shell(s: Screen, dx: Int) { s.disc(cx + dx, cy, r, 0x202020); s.disc(cx + dx - r / 3, cy - r / 3, r / 6, 0x505050) }
        val shake = listOf(-3, 3, -2, 2, -1, 1, 0).map { dx -> 80 to { s: Screen -> shell(s, dx); s.disc(cx + dx, cy, r / 3, Colours.WHITE); s.centred("8", cy - 4, Colours.BLACK, 2) } }
        val window = { s: Screen, k: Int ->
            shell(s, 0)
            // The answer rising out of the dark: a blue triangle that grows brighter.
            val blue = (0x10 + 0x18 * k).coerceAtMost(0x70) or ((0x08 * k).coerceAtMost(0x30) shl 8)
            for (j in 0..r) { val half = (r - j) * 2 / 3 + 2; s.fill(cx - half, cy - r / 2 + j * 3 / 4, half * 2, 1, blue) }
            if (k >= 3) words(s, answer, cy - 5)
        }
        val reveal = (0..3).map { k -> (if (k < 3) 120 else HOLD_MS) to { s: Screen -> window(s, k) } }
        return Outcome(answer, frames(w, h, shake + reveal))
    }

    /** One or two lines, so that long answers fit. */
    private fun words(s: Screen, answer: String, y: Int) {
        val parts = answer.split(' ')
        if (parts.size == 1 || s.textWidth(answer) <= s.width - 4) s.centred(answer, y + 3, Colours.WHITE)
        else { s.centred(parts[0], y, Colours.WHITE); s.centred(parts.drop(1).joinToString(" "), y + 7, Colours.WHITE) }
    }

    private fun coin(random: Random, w: Int, h: Int): Outcome {
        val heads = random.nextBoolean()
        val cx = w / 2; val cy = h / 2 - 4; val r = minOf(w, h) / 2 - 10
        fun face(s: Screen, width: Int, gold: Boolean, letter: String?) {
            val c = if (gold) 0xE0A800 else 0x8A6A00
            for (j in -r..r) { val half = ((r * r - j * j).coerceAtLeast(0).toDouble().let(Math::sqrt) * width / r).toInt(); s.fill(cx - half, cy + j, half * 2 + 1, 1, c) }
            if (letter != null) s.centred(letter, cy - 7, 0x5A3A00, 3)
        }
        // It spins faster at first, then slows down: the width goes round like a turning disc.
        val spin = listOf(r, r / 2, 1, r / 2, r, r / 2, 1, r / 2, r, r * 2 / 3, r / 3, 1, r / 3, r * 2 / 3)
        val list = spin.mapIndexed { i, width -> (50 + i * 8) to { s: Screen -> face(s, width, i % 8 < 4, null) } } +
            listOf(HOLD_MS to { s: Screen -> face(s, r, true, if (heads) "H" else "T"); s.centred(if (heads) "HEADS" else "TAILS", h - 9, Colours.WHITE) })
        return Outcome(if (heads) "HEADS" else "TAILS", frames(w, h, list))
    }

    private fun die(random: Random, w: Int, h: Int): Outcome {
        val face = random.nextInt(1, 7)
        val size = minOf(w, h) - 22; val x0 = (w - size) / 2; val y0 = (h - size) / 2
        fun draw(s: Screen, n: Int, dx: Int, dy: Int) {
            s.fill(x0 + dx, y0 + dy, size, size, Colours.WHITE)
            val q = size / 4; val p = maxOf(2, size / 9)
            val spots = when (n) {
                1 -> listOf(2 to 2); 2 -> listOf(1 to 1, 3 to 3); 3 -> listOf(1 to 1, 2 to 2, 3 to 3)
                4 -> listOf(1 to 1, 3 to 1, 1 to 3, 3 to 3); 5 -> listOf(1 to 1, 3 to 1, 2 to 2, 1 to 3, 3 to 3)
                else -> listOf(1 to 1, 3 to 1, 1 to 2, 3 to 2, 1 to 3, 3 to 3)
            }
            for ((i, j) in spots) s.disc(x0 + dx + i * q, y0 + dy + j * q, p, Colours.BLACK)
        }
        val tumble = (0 until 9).map { i -> (60 + i * 15) to { s: Screen -> draw(s, random.nextInt(1, 7), random.nextInt(-4, 5), random.nextInt(-4, 5)) } }
        return Outcome("$face", frames(w, h, tumble + listOf(HOLD_MS to { s: Screen -> draw(s, face, 0, 0) })))
    }

    /** Our own six symbols, 12×12 around a centre. */
    private fun symbol(s: Screen, n: Int, cx: Int, cy: Int) {
        when (n) {
            0 -> { s.line(cx, cy - 5, cx - 3, cy + 1, 0x30C030); s.line(cx, cy - 5, cx + 3, cy + 1, 0x30C030); s.disc(cx - 3, cy + 3, 3, 0xE02020); s.disc(cx + 3, cy + 3, 3, 0xE02020) } // cherries
            1 -> { s.fill(cx - 4, cy - 3, 9, 7, 0xF0E020); s.fill(cx - 5, cy - 1, 11, 3, 0xF0E020); s.set(cx + 5, cy, 0x30C030) } // lemon
            2 -> { s.disc(cx, cy - 2, 3, 0xF0B020); s.fill(cx - 4, cy - 1, 9, 5, 0xF0B020); s.fill(cx - 5, cy + 4, 11, 1, 0xF0B020); s.disc(cx, cy + 5, 1, 0xA06010) } // bell
            3 -> s.text("7", cx - 3, cy - 5, 0xFF2020, 2) // seven
            4 -> { s.fill(cx - 5, cy - 1, 11, 3, 0xFFE040); s.fill(cx - 1, cy - 5, 3, 11, 0xFFE040); s.fill(cx - 3, cy - 3, 7, 7, 0xFFE040) } // star
            else -> for ((dx, dy) in listOf(-3 to -3, 0 to -3, 3 to -3, -2 to 0, 1 to 0, 4 to 0, -1 to 3, 2 to 3)) s.disc(cx + dx - 1, cy + dy, 1, 0xA040E0) // grapes
        }
    }

    private fun slots(random: Random, w: Int, h: Int): Outcome {
        // A jackpot now and then keeps it fun: one go in six lands three of a kind.
        val first = random.nextInt(SYMBOLS)
        val reels = if (random.nextInt(6) == 0) IntArray(3) { first } else IntArray(3) { random.nextInt(SYMBOLS) }
        val same = reels.groupBy { it }.maxOf { it.value.size }
        val answer = when (same) { 3 -> "JACKPOT"; 2 -> "TWO OF A KIND"; else -> "NO LUCK" }
        val cell = (w - 10) / 3; val top = h / 2 - 12; val height = 22
        fun machine(s: Screen, lights: Int) {
            s.clear(); s.fill(0, top - 9, w, height + 18, 0x701010)
            for (k in 0 until 8) s.disc(4 + k * (w - 8) / 7, top - 5, 1, if ((k + lights) % 2 == 0) Colours.YELLOW else 0x604000)
        }
        fun reel(s: Screen, i: Int, n: Int, shift: Int) {
            val x = 3 + i * (cell + 2)
            // Drawn apart and copied in, so a symbol scrolling past stays inside its window.
            val r = Screen(w, h); r.fill(x, top, cell, height, Colours.WHITE)
            symbol(r, n, x + cell / 2, top + height / 2 + shift)
            if (shift != 0) symbol(r, (n + 1) % SYMBOLS, x + cell / 2, top + height / 2 + shift - 14)
            for (y in top until top + height) for (xx in x until x + cell) s.set(xx, y, r[xx, y])
        }
        val list = mutableListOf<Pair<Int, (Screen) -> Unit>>()
        val stops = intArrayOf(10, 15, 20)
        for (f in 0 until stops.last()) {
            val spinning = IntArray(3) { i -> if (f < stops[i]) (f * 2 + i * 3) % SYMBOLS else reels[i] }
            list += (55 + f * 4) to { s: Screen -> machine(s, f); for (i in 0..2) reel(s, i, spinning[i], if (f < stops[i]) (f % 2) * 7 else 0) }
        }
        val end = { s: Screen, on: Boolean ->
            machine(s, if (on) 1 else 0); for (i in 0..2) reel(s, i, reels[i], 0)
            val colour = when (same) { 3 -> if (on) Colours.YELLOW else Colours.WHITE; 2 -> Colours.WHITE; else -> 0x909090 }
            wordsIn(s, answer, top + height + 8, colour)
        }
        if (same == 3) repeat(6) { k -> list += 160 to { s: Screen -> end(s, k % 2 == 0) } }
        list += HOLD_MS to { s: Screen -> end(s, true) }
        return Outcome(answer, frames(w, h, list))
    }

    private fun wordsIn(s: Screen, answer: String, y: Int, colour: Int) {
        val parts = answer.split(' ')
        if (s.textWidth(answer) <= s.width - 4) s.centred(answer, y, colour)
        else { s.centred(parts.take(2).joinToString(" "), y - 3, colour); s.centred(parts.drop(2).joinToString(" "), y + 4, colour) }
    }

    private const val SYMBOLS = 6
}
