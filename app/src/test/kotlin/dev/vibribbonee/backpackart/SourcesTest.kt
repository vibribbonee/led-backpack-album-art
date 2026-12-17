package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourcesTest {
    private fun t(title: String, playing: Boolean, s: Source) = Track(title, "Example Artist", "", null, null, playing, s)
    private val phone = t("Phone", true, Source.PHONE); private val cast = t("Cast", true, Source.CAST); private val near = t("Near", true, Source.NEARBY)

    @Test fun `your own music goes first`() {
        assertEquals(phone, pickSong(phone, cast, near))
        assertEquals(cast, pickSong(phone.copy(playing = false), cast, near))
        assertEquals(near, pickSong(null, cast.copy(playing = false), near))
        assertEquals(phone.copy(playing = false), pickSong(phone.copy(playing = false), null, null))
    }

    @Test fun `reads the song from the notification in any wording`() {
        fun parse(text: String, format: String? = null) = Nearby.parse(text, format)?.let { it.title to it.artist }
        assertEquals("Example Song" to "Example Artist", parse("Example Song by Example Artist", "%1${'$'}s by %2${'$'}s"))
        assertEquals("Example Song" to "Example Artist", parse("Example Song van Example Artist", "%1${'$'}s van %2${'$'}s"))
        assertEquals("Stand by Me" to "Example Artist", parse("Stand by Me by Example Artist"))
        assertNull(parse("Example Song"))
        assertNull(parse(" by "))
    }

    @Test fun `only looks at the notification that names songs`() {
        assertTrue(Nearby.isSong("com.google.android.as", "com.google.intelligence.sense.ambientmusic.MusicNotificationChannel"))
        assertFalse(Nearby.isSong("com.google.android.as", "Captions"))
        assertFalse(Nearby.isSong("com.example.chat", "MusicNotificationChannel"))
        assertFalse(Nearby.isSong("com.google.android.as", null))
    }
}
