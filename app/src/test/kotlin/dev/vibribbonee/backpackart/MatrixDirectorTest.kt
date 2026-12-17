package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.ble.BackpackException
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Like a real one: dark, it loses live pictures, and without drawing its stored picture paints over them. */
private class FakeMatrix(var on: Boolean = true) : Matrix {
    var shows = "stored"
    var stored = "stored"
    val seen = ArrayList<String>()
    var sent = 0
    var refuse = false
    private var draws = false
    private fun look() { (if (on) shows else "dark").let { if (seen.lastOrNull() != it) seen += it } }
    override suspend fun live(rgb: IntArray) { sent++; if (on) { shows = if (draws) "%06x".format(rgb[0]) else "flicker"; look() } }
    override suspend fun store(gif: ByteArray, progress: (Float) -> Unit) {
        if (refuse) throw BackpackException("No space", 2)
        sent++; stored = "gif"; shows = if (draws) shows else stored; look()
    }
    override suspend fun drawing(on: Boolean) { draws = on }
    override suspend fun power(on: Boolean) { if (on && !this.on) { draws = false; shows = "start" }; this.on = on; if (!on || shows != "start") look() }
    override suspend fun ownProgram() { draws = false; shows = stored; look() }
}

private class Found(var own: PanelPicture? = null, var local: PanelPicture? = null, var animated: PanelPicture? = null, var missing: PanelPicture? = null) : Covers {
    override suspend fun own(w: Wanted) = own
    override suspend fun local(w: Wanted) = local
    override suspend fun animated(w: Wanted) = animated
    override suspend fun missing(w: Wanted) = missing
}

@OptIn(ExperimentalCoroutinesApi::class)
class MatrixDirectorTest {
    private val matrix = FakeMatrix()
    private val covers = Found()
    private val status = MutableStateFlow(Status())
    private val director = MatrixDirector(matrix, covers, status)
    private fun still(rgb: Int, size: Int = 32) = PanelPicture(size, size, listOf(GifEncoder.Frame(IntArray(size * size) { rgb }, 0)))
    private fun moving() = PanelPicture(32, 32, List(3) { f -> GifEncoder.Frame(IntArray(1024) { (it + f) and 0xFF }, 100) })
    private fun wanted(title: String?) = Wanted(32 to 32, title?.let { Song(Track(it, "Example Artist", "Example Album", null, null, true)) }, gamma = 1f, blankWhenIdle = true)

    @Test fun `lights up with the cover and goes dark after the music`() = runTest {
        matrix.on = false
        covers.local = still(0xFF0000)
        director.update(wanted("One"))
        assertEquals("ff0000", matrix.shows); assertTrue(matrix.on)
        val before = currentTime
        director.update(wanted(null))
        assertEquals(Director.PAUSE_GRACE_MS, currentTime - before)
        assertEquals(false, matrix.on)
        covers.local = still(0x00FF00)
        director.update(wanted("Two"))
        assertEquals(listOf("ff0000", "dark", "00ff00"), matrix.seen)
    }

    @Test fun `the same cover is not sent twice`() = runTest {
        covers.local = still(0xFF0000)
        director.update(wanted("One")); val sent = matrix.sent
        director.update(wanted("Two"))
        assertEquals(sent, matrix.sent)
    }

    @Test fun `an animation replaces the still, and the next still is not painted over`() = runTest {
        covers.local = still(0xFF0000); covers.animated = moving()
        director.update(wanted("One"))
        assertEquals("gif", matrix.shows); assertTrue(status.value.picture!!.animated)
        covers.animated = null
        director.update(wanted("Two"))
        assertEquals(listOf("ff0000", "gif", "ff0000"), matrix.seen)
    }

    @Test fun `a refused animation shows its first frame`() = runTest {
        matrix.refuse = true
        covers.animated = moving()
        director.update(wanted("One"))
        assertEquals("000000", matrix.shows)
    }

    @Test fun `what the user shows is made to fit`() = runTest {
        director.update(wanted(null).copy(pinned = Pin.Picture(still(0x0000FF, 64))))
        assertEquals("0000ff", matrix.shows)
        assertEquals(Showing.PICTURE, status.value.showing)
    }

    @Test fun `a countdown on the backpack leaves the covers here`() = runTest {
        covers.local = still(0xFF0000)
        director.update(wanted("One").copy(pinned = Pin.Countdown(1)))
        assertEquals("ff0000", matrix.shows)
    }

    @Test fun `goes back to its own picture if that is what the user wants`() = runTest {
        covers.local = still(0xFF0000)
        director.update(wanted("One"))
        director.update(wanted(null).copy(blankWhenIdle = false))
        assertEquals("stored", matrix.shows)
        assertEquals(Showing.NORMAL, status.value.showing)
    }

    @Test fun `sends everything again after a lost connection`() = runTest {
        covers.local = still(0xFF0000)
        director.update(wanted("One"))
        director.update(wanted("One").copy(size = null))
        assertEquals(Showing.NOTHING, status.value.showing)
        matrix.shows = "start"
        director.update(wanted("One"))
        assertEquals("ff0000", matrix.shows)
    }

    @Test fun `skipping through songs sends only the last`() = runTest {
        covers.local = still(0xFF0000)
        val skipped = launch { director.update(wanted("One")) }
        testScheduler.advanceTimeBy(300); skipped.cancel()
        assertEquals(0, matrix.sent)
    }

    @Test fun `resizing and turning`() {
        val p = PanelPicture(4, 4, listOf(GifEncoder.Frame(IntArray(16) { if (it % 4 < 2 && it / 4 < 2) 0xFFFFFF else 0 }, 0)))
        assertEquals(listOf(0xFFFFFF, 0, 0, 0), p.resized(2, 2).frames[0].rgb.toList())
        assertEquals(listOf(0, 0xFFFFFF, 0, 0), p.resized(2, 2).turned(1).frames[0].rgb.toList())
        assertEquals(listOf(0, 0, 0, 0xFFFFFF), p.resized(2, 2).turned(2).frames[0].rgb.toList())
        assertEquals(listOf(0, 0, 0xFFFFFF, 0), p.resized(2, 2).turned(3).frames[0].rgb.toList())
        // Wide panel: the picture in the middle, black beside it.
        assertEquals(listOf(0, 0xFFFFFF, 0, 0, 0, 0, 0, 0), p.resized(4, 2).frames[0].rgb.toList())
    }
}
