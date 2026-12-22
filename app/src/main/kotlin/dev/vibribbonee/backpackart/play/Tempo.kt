package dev.vibribbonee.backpackart.play

/**
 * The beat the live effects can follow: the current song's tempo, looked up online. [bpm] is 0 when it is not known,
 * and the effects fall back to a steady default then. [anchorMs] is a moment a beat landed, in elapsedRealtime, so a
 * flash can keep the phase across songs; it is not phase-locked to the real audio, only matched in tempo.
 */
object Tempo {
    @Volatile var bpm: Int = 0; private set
    @Volatile var anchorMs: Long = 0L; private set

    fun set(bpm: Int, nowMs: Long) { this.bpm = if (bpm in 40..300) bpm else 0; anchorMs = nowMs }
    fun clear() { bpm = 0 }

    /** Milliseconds between beats, using [fallback] when no tempo is known. */
    fun periodMs(fallback: Int = 120) = 60_000L / (if (bpm in 40..300) bpm else fallback)

    /** How far through the current beat [nowMs] is, 0 at the beat and rising to 1. */
    fun phase(nowMs: Long): Float { val p = periodMs(); return (((nowMs - anchorMs) % p + p) % p) / p.toFloat() }
}
