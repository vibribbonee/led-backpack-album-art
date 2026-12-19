package dev.vibribbonee.backpackart.image

import dev.vibribbonee.backpackart.play.Colours
import dev.vibribbonee.backpackart.play.Screen
import kotlin.random.Random

/** A fortune ball, a coin and a die: a short animation that ends on the answer, which then stays. */
enum class Chance { BALL, COIN, DIE }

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

    fun roll(kind: Chance, random: Random, w: Int = 64, h: Int = 64): Outcome = when (kind) {
        Chance.BALL -> ball(random, w, h)
        Chance.COIN -> coin(random, w, h)
        Chance.DIE -> die(random, w, h)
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
}
