package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.ble.Reconnect
import org.junit.Assert.assertEquals
import org.junit.Test

class ReconnectTest {
    private fun plan(r: Reconnect, attempts: Int) = List(attempts) { (if (r.background) "bg" else "direct").also { r.failed() } }

    @Test fun quickDirectTriesThenAlternate() {
        assertEquals(listOf("direct", "direct", "direct", "bg", "direct", "bg", "direct"), plan(Reconnect(), 7))
    }

    @Test fun shortPausesOnlyForTheQuickTries() {
        val r = Reconnect()
        assertEquals(3000L, r.pauseMs) // after a lost connection, before the first try
        r.failed(); assertEquals(1500L, r.pauseMs)
        r.failed(); assertEquals(1500L, r.pauseMs)
        r.failed(); assertEquals(3000L, r.pauseMs)
    }

    @Test fun aConnectionStartsOver() {
        val r = Reconnect()
        repeat(5) { r.failed() }
        r.connected()
        assertEquals(listOf("direct", "direct", "direct", "bg"), plan(r, 4))
    }
}
