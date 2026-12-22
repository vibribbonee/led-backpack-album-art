package dev.vibribbonee.backpackart.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PartyLinkTest {
    @Test fun buildsAndReadsBackTheSameAddress() {
        val link = PartyLink.forHost("192.0.2.7", 54123)
        assertEquals("backpackart://join?h=192.0.2.7&p=54123", link)
        assertEquals("192.0.2.7" to 54123, PartyLink.parse("backpackart", "join", "192.0.2.7", "54123"))
    }

    @Test fun rejectsAnythingThatIsNotAJoinLink() {
        assertNull(PartyLink.parse("https", "join", "192.0.2.7", "54123")) // wrong scheme
        assertNull(PartyLink.parse("backpackart", "share", "192.0.2.7", "54123")) // wrong host
        assertNull(PartyLink.parse("backpackart", "join", "", "54123")) // no address
        assertNull(PartyLink.parse("backpackart", "join", "192.0.2.7", "nope")) // port not a number
        assertNull(PartyLink.parse("backpackart", "join", "192.0.2.7", "70000")) // port out of range
    }
}
