package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun `compares versions as numbers`() {
        assertTrue(Updater.isNewer("v0.10.0", "0.9.1"))
        assertTrue(Updater.isNewer("1.0", "0.9.9"))
        assertTrue(Updater.isNewer("0.7.1", "0.7"))
        assertFalse(Updater.isNewer("0.7.0", "0.7"))
        assertFalse(Updater.isNewer("0.6.0", "0.7.0"))
        assertFalse(Updater.isNewer("", "0.7.0"))
    }

    @Test fun `shows notes without Markdown`() =
        assertEquals("New\n• Loops: choose them\n• Fixed", Updater.plain("## New\r\n- **Loops**: choose them\r\n- Fixed\r\n"))
}
