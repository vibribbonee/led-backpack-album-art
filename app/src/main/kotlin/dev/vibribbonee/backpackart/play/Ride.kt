package dev.vibribbonee.backpackart.play

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A ride from the phone's location fixes: distance, time moving and speed now. Fixes less sure than [MAX_ERROR_M] are left out. */
class Ride(private val started: Long) {
    var metres = 0.0; private set
    /** Metres a second, or 0 when standing still or unsure. */
    var speed = 0.0; private set
    private var last: Fix? = null

    data class Fix(val lat: Double, val lon: Double, val at: Long, val errorM: Float, val speed: Float? = null)

    fun add(f: Fix) {
        if (f.errorM > MAX_ERROR_M) return
        val before = last
        last = f
        if (before == null) { speed = (f.speed ?: 0f).toDouble(); return }
        val d = between(before.lat, before.lon, f.lat, f.lon)
        val s = (f.at - before.at) / 1000.0
        // A step shorter than the fixes' own error is noise, not riding.
        val moved = d > maxOf(before.errorM, f.errorM) / 2
        if (moved) metres += d
        speed = f.speed?.toDouble() ?: if (moved && s > 0) d / s else 0.0
        if (speed < STILL) speed = 0.0
    }

    fun seconds(now: Long) = ((now - started) / 1000).coerceAtLeast(0)

    companion object {
        const val MAX_ERROR_M = 30f
        private const val STILL = 0.5

        /** Great-circle metres between two points. */
        fun between(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val a = Math.toRadians(lat1); val b = Math.toRadians(lat2)
            val dl = Math.toRadians(lon2 - lon1)
            val h = sin((b - a) / 2).pow(2) + cos(a) * cos(b) * sin(dl / 2).pow(2)
            return 2 * r * asin(sqrt(h))
        }

        /** Countries that sign roads in miles. */
        fun miles(country: String) = country.uppercase() in setOf("US", "GB", "LR", "MM")

        /** Speed as shown: whole km/h or mph. */
        fun shown(metresASecond: Double, miles: Boolean) = Math.round(metresASecond * if (miles) 2.2369 else 3.6).toInt()
    }
}
