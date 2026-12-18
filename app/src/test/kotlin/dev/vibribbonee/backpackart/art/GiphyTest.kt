package dev.vibribbonee.backpackart.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GiphyTest {
    /** Shaped like GIPHY's answer, with made-up ids. */
    private val answer = """
        {"data":[
          {"id":"abc123","title":"Dancing cat","images":{
             "fixed_width_small":{"url":"https://media1.giphy.com/media/abc123/100w.gif","width":"100"},
             "fixed_width_small_still":{"url":"https://media1.giphy.com/media/abc123/100w_s.gif"},
             "original":{"url":"https://media1.giphy.com/media/abc123/giphy.gif"}}},
          {"id":"def456","title":"Only the big one","images":{
             "fixed_width":{"url":"https://media2.giphy.com/media/def456/200w.gif"}}},
          {"id":"ghi789","title":"Not over https","images":{
             "fixed_width_small":{"url":"http://media3.giphy.com/media/ghi789/100w.gif"}}},
          {"id":"jkl000","title":"No pictures"}
        ],"pagination":{"total_count":4,"count":4,"offset":0},"meta":{"status":200}}
    """.trimIndent()

    @Test fun takesTheSmallGifAndItsStill() {
        val found = Giphy.parse(answer)
        assertEquals(listOf("abc123", "def456"), found.map { it.id })
        assertEquals("https://media1.giphy.com/media/abc123/100w.gif", found[0].gif)
        assertEquals("https://media1.giphy.com/media/abc123/100w_s.gif", found[0].still)
        assertEquals("the moving one stands in for a missing still", found[1].gif, found[1].still)
    }

    @Test fun nothingFound() = assertEquals(emptyList<GiphyGif>(), Giphy.parse("""{"data":[],"meta":{"status":200}}"""))

    @Test fun onlyGiphyHosts() {
        assertTrue(Giphy.allowed("api.giphy.com"))
        assertTrue(Giphy.allowed("media4.giphy.com"))
        assertFalse(Giphy.allowed("giphy.com.example.org"))
        assertFalse(Giphy.allowed("evilgiphy.com"))
    }
}
