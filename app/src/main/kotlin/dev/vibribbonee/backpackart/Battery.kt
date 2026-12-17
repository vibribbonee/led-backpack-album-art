package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.image.PanelPicture

/**
 * An estimate of what is left in the power bank, as the backpack cannot tell. No Android in here.
 *
 * It starts from a level the user gave and takes off what the panel should have used since. Each time the user gives a
 * level again, or says it ran empty, [scale] moves towards what was really used.
 */
data class Battery(
    val on: Boolean = false,
    /** Printed on the power bank, in mAh at 3.7 V. */
    val mah: Int = 10_000,
    /** The level the user last gave, 0 to 1. Null until they do. */
    val told: Float? = null,
    /** What the panel used since then by the rough formula, in Wh. */
    val used: Float = 0f,
    /** For how long it was used since then. */
    val hours: Float = 0f,
    /** What the phone took from the same power bank since then, in Wh. This is measured, so never scaled. */
    val phone: Float = 0f,
    /** How much more this panel uses than the formula says. */
    val scale: Float = 1f,
    /** How often [scale] was corrected. */
    val learned: Int = 0,
    /** Whether the phone charges from the same power bank. Null asks each time. */
    val phoneToo: Boolean? = null,
    val warn: Boolean = true,
    /** The lowest level the user was warned about, so it happens once. */
    val warned: Float = 1f,
) {
    /** Some is lost in going from the cells to 5 V. */
    val capacity get() = mah * 3.7f / 1000 * USABLE
    val level: Float? get() = told?.let { (it - (used * scale + phone) / capacity).coerceIn(0f, 1f) }

    fun drained(watts: Float, hours: Float) = if (told == null) this else copy(used = used + watts * hours, hours = this.hours + hours)
    /** @param wh as it arrived in the phone's battery */
    fun chargedPhone(wh: Float) = if (told == null) this else copy(phone = phone + wh / PHONE_EFFICIENCY)

    /** The user says how full it is. 1 after charging, 0 when it ran empty. */
    fun tell(now: Float): Battery {
        val fresh = copy(told = now, used = 0f, hours = 0f, phone = 0f, warned = 1f)
        val before = told ?: return fresh
        val fell = before - now
        // Fuller than expected may mean it was charged a bit, and after a small drop the user's guess is too rough.
        // A new level soon after the last one is a correction.
        if (fell < ENOUGH || hours < 1f) return fresh
        val real = ((fell * capacity - phone) / used)
        if (real <= 0f) return fresh
        val next = if (learned == 0) real else scale + (real - scale) * 0.5f
        return fresh.copy(scale = next.coerceIn(0.2f, 5f), learned = learned + 1)
    }

    /** How long it lasts at this rate, or null when that is unknown. */
    fun hoursLeft(watts: Float): Float? = level?.let { it * capacity / (watts * scale).coerceAtLeast(0.1f) }

    /** The warning level that was just passed, if any. */
    fun warning(): Float? = if (!on || !warn) null else level?.let { l -> WARNINGS.lastOrNull { l <= it && it < warned } }

    companion object {
        private const val USABLE = 0.85f
        private const val PHONE_EFFICIENCY = 0.9f
        private const val ENOUGH = 0.15f
        val WARNINGS = listOf(0.2f, 0.1f)
        /** The electronics alone, and a 64x64 panel that is fully white at full brightness. Guesses, which [scale] corrects. */
        private const val IDLE_WATTS = 1f
        private const val FULL_WATTS = 14f
        /** For a picture the app does not know. */
        const val USUAL_LIGHT = 0.2f

        /** @param brightness 1 to 15 @param light how much of the panel's light is on, 0 to 1 */
        fun watts(brightness: Int, light: Float) = IDLE_WATTS + FULL_WATTS * (brightness / 15f) * light.coerceIn(0f, 1f)

        /** The average over all LEDs and frames. LEDs dim by switching, so half the value is half the power. */
        fun light(p: PanelPicture): Float {
            var sum = 0L; var time = 0L
            for (f in p.frames) {
                val t = f.delayMs.coerceAtLeast(1).toLong(); time += t
                var s = 0L
                for (c in f.rgb) s += (c shr 16 and 255) + (c shr 8 and 255) + (c and 255)
                sum += s * t
            }
            return if (time == 0L) 0f else (sum.toDouble() / time / (p.width * p.height * 765.0)).toFloat()
        }
    }
}
