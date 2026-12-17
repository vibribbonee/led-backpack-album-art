package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChoosePlayerTest {
    private val video = Player("com.example.video", true)
    private val music = Player("com.example.music", true)

    @Test fun `the first app that is playing is followed`() {
        assertEquals(1, choosePlayer(listOf(video.copy(playing = false), music), emptySet()))
        assertEquals(0, choosePlayer(listOf(video, music), emptySet()))
    }

    @Test fun `an excluded app gives way, even to paused music`() {
        assertEquals(1, choosePlayer(listOf(video, music), setOf(video.app)))
        assertEquals(1, choosePlayer(listOf(video, music.copy(playing = false)), setOf(video.app)))
    }

    @Test fun `nothing is followed when every app is excluded`() {
        assertNull(choosePlayer(listOf(video), setOf(video.app)))
        assertNull(choosePlayer(emptyList(), emptySet()))
    }
}
