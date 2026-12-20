package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * Bike signs on the backpack: a soft rear light, turn arrows that sweep and blink (off by themselves after
 * [TURN_MS]), hazards, and a brake light while [Input.Down] is held. [Input.Button] picks: [NONE], [LEFT],
 * [RIGHT], [HAZARD], [REVERSE]. [feedback] tells the phone which is on.
 */
class Signs(random: Random, now: Long) : LiveGame(random) {
    private var sign = NONE
    private var since = now
    private var braking = false
    private var now = now
    /** The rider's speed, shown in place of the rear light; null for the rear light. */
    private var speed: Int? = null

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Button -> when {
                e.button == SPEED_OFF -> speed = null
                e.button >= SPEED -> speed = (e.button - SPEED).coerceAtMost(199)
                e.button in NONE..REVERSE -> { sign = if (sign == e.button) NONE else e.button; since = now }
            }
            is Input.Down -> braking = true
            is Input.Up -> braking = false
            else -> {}
        }
    }

    override fun tick(now: Long) {
        this.now = now
        if ((sign == LEFT || sign == RIGHT) && now - since > TURN_MS) sign = NONE
    }

    override fun feedback(player: Int) = if (player == 0) Feedback(sign, if (braking) News.HOLD else News.NONE) else null

    override fun draw(s: Screen) {
        val w = s.width; val h = s.height
        if (braking) { s.clear(BRAKE); s.frame(0, 0, w, h, Colours.WHITE); return }
        // The rear light underneath, always on; when riding with speed on, the speed in its place.
        val v = speed
        if (v != null && sign == NONE) {
            val t = "$v"; val scale = minOf(8, (w - 4) / s.textWidth(t), (h - 8) / 5).coerceAtLeast(1)
            s.text(t, (w - s.textWidth(t, scale)) / 2, (h - 5 * scale) / 2, SPEED_RED, scale)
            return
        }
        s.disc(w / 2, h / 2, minOf(w, h) / 6, REAR)
        // Reversing: two steady white lights either side.
        if (sign == REVERSE) { for (x in listOf(w / 6, w - w / 6 - w / 8)) s.fill(x, h / 2 - h / 8, w / 8, h / 4, Colours.WHITE); return }
        val on = ((now - since) / BLINK_MS) % 2 == 0L
        if (!on) return
        val step = (((now - since) % BLINK_MS) * 3 / BLINK_MS).toInt() // the arrows sweep outwards
        when (sign) {
            LEFT -> chevrons(s, -1, step)
            RIGHT -> chevrons(s, 1, step)
            HAZARD -> { chevrons(s, -1, 2); chevrons(s, 1, 2) }
        }
    }

    /** Up to three chevrons pointing [way] (-1 left, 1 right), the outermost last. */
    private fun chevrons(s: Screen, way: Int, step: Int) {
        // Each side keeps to its own half: three chevrons, the tips outwards.
        val h = s.height; val cy = h / 2; val arm = h * 3 / 16; val gap = arm / 2 + 1; val mid = s.width / 2
        for (k in 0..step) {
            val tip = if (way > 0) mid + 3 + arm + k * gap else mid - 4 - arm - k * gap
            for (t in 0..2) { // thick strokes
                val x = tip - way * t
                s.line(x, cy, x - way * arm, cy - arm, AMBER); s.line(x, cy, x - way * arm, cy + arm, AMBER)
            }
        }
    }

    companion object {
        /** [sign] as a loop the backpack can play by itself: two blinks, or a still for brake and reverse. */
        fun loop(sign: Int, brake: Boolean = false): List<dev.vibribbonee.backpackart.image.GifEncoder.Frame> {
            val g = Signs(Random(0), 0)
            if (brake) g.input(Input.Down(0), 0) else if (sign != NONE) g.input(Input.Button(0, sign), 0)
            val still = brake || sign == REVERSE || sign == NONE
            val step = 75L
            return (0 until if (still) 1 else (BLINK_MS * 2 / step).toInt()).map { k ->
                g.tick(k * step); val s = Screen(); g.draw(s)
                dev.vibribbonee.backpackart.image.GifEncoder.Frame(s.pixels.copyOf(), if (still) 1000 else step.toInt())
            }
        }

        /** Buttons from [SPEED] up carry the speed (SPEED + km/h or mph); [SPEED_OFF] goes back to the rear light. */
        const val SPEED = 1000; const val SPEED_OFF = 999
        private const val SPEED_RED = 0xC00000
        const val NONE = 0; const val LEFT = 1; const val RIGHT = 2; const val HAZARD = 3; const val REVERSE = 4
        const val TURN_MS = 20_000L
        const val BLINK_MS = 450L
        private const val AMBER = 0xFF9000
        private const val BRAKE = 0xFF0000
        private const val REAR = 0x500000
    }
}
