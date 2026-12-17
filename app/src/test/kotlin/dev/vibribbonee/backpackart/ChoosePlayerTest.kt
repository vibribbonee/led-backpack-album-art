package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChoosePlayerTest {
    private val video = Player("com.example.video", true)
    private val music = Player("com.example.music", true)
    private val everything = Settings(newAppsOn = true)

    @Test fun `an app is off until it is chosen`() {
        assertNull(choosePlayer(listOf(video, music), Settings()))
        assertEquals(1, choosePlayer(listOf(video, music), Settings().answer(music.app, true)))
    }

    @Test fun `the first app that is playing is followed`() {
        assertEquals(1, choosePlayer(listOf(video.copy(playing = false), music), everything))
        assertEquals(0, choosePlayer(listOf(video, music), everything))
        assertNull(choosePlayer(emptyList(), everything))
    }

    @Test fun `an app that is off gives way, even to paused music`() {
        val s = everything.answer(video.app, false)
        assertEquals(1, choosePlayer(listOf(video, music), s))
        assertEquals(1, choosePlayer(listOf(video, music.copy(playing = false)), s))
    }

    @Test fun `answers stay when the mode changes, and each app is asked about once`() {
        val s = Settings().answer(music.app, true).answer(video.app, false)
        for (mode in listOf(s, s.copy(newAppsOn = true))) {
            assertTrue(mode.follows(music.app)); assertFalse(mode.follows(video.app))
            assertFalse(mode.asksAbout(music.app)); assertFalse(mode.asksAbout(video.app))
        }
        assertTrue(s.asksAbout("com.example.new"))
        assertFalse(everything.asksAbout("com.example.new"))
        assertTrue(s.answer(video.app, true).follows(video.app))
    }
}
