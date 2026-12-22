package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextPagesTest {
    @Test fun shortTextIsOnePage() {
        assertEquals(1, TextPicture.pixelPages("HI", 0xFFFFFF, 64, 64, 3, TextAlign.CENTRE, 2).size)
    }

    @Test fun longTextTurnsPagesAtTheSameSize() {
        // Scale 6 (size 32): 2 letters a line, one line a screen.
        val pages = TextPicture.pixelPages("GOOD MORNING EVERYONE", 0xFFFFFF, 64, 64, 6, TextAlign.CENTRE, 99)
        assertTrue(pages.size > 2)
        assertTrue(pages.all { p -> p.any { it != 0 } }) // no empty pages
    }

    @Test fun aWordLongerThanALineIsCut() {
        val pages = TextPicture.pixelPages("ABCDEFGHIJKLMNOP", 0xFFFFFF, 64, 64, 3, TextAlign.LEFT, 99)
        assertEquals(2, pages.size) // 5 letters a line, 3 lines a screen: 16 letters need 4 lines
    }
}
