package dev.vibribbonee.backpackart.ble

import org.junit.Assert.assertEquals
import org.junit.Test

class InFlightTest {
    @Test fun followsWhatTheBackpackSays() {
        assertEquals(2, inFlight(listOf("V2.9.1#V20", "pwd", "HS:2", "MTU:512")))
        assertEquals(1, inFlight(listOf("V2.9.1#V20", "pwd")))
        assertEquals(5, inFlight(listOf("HS:9")))
        assertEquals(1, inFlight(listOf("HS:0")))
        assertEquals(2, inFlight(listOf("HS")))
        assertEquals(1, inFlight(listOf("HS:x")))
    }
}
