package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.ble.BackpackException
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.protocol.Packets
import dev.vibribbonee.backpackart.protocol.Playback
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PROGRAM = -1

/** Behaves like the real thing: clearing the slot on show lets the saved program through. */
private class FakeBackpack : Panel {
    val slots = HashMap<Int, Int>()
    var onShow = PROGRAM
    var playing = Playback(1, 42, (1..60).toList())
    var flashes = 0
    var asked = 0
    var sent = 0
    val keys = HashMap<Int, ByteArray>()
    var refuse = false
    /** As after a timer: a full picture only fits once the one on show is gone. */
    var tight = false
    var sendMs = 0L
    /** Seconds the last show command asked for, and how many show commands came on their own. */
    var held = -1
    var shows = 0

    override suspend fun playback() = playing.also { asked++ }
    override suspend fun play(p: Playback) { playing = p; onShow = PROGRAM }
    override suspend fun send(commands: List<Packets.Command>, progress: (Float) -> Unit) {
        sent++
        if (refuse) throw BackpackException("No", 10)
        val bytes = commands.sumOf { it.frame(1).size }
        if (tight && bytes > 2000) throw BackpackException("No room", 10)
        tight = false
        delay(sendMs)
        val packets = commands.map { it.frame(1) }
        packets.filter { it[10].toInt() == 0x35 }.forEach { keys[it[12] + 1] = it.copyOfRange(13, 33) }
        val stored = packets[0][16].toInt() == 1
        assertTrue("too large for a preview", stored || packets.size <= 20 + 3)
        commands.map { it.frame(1) }.forEachIndexed { i, f ->
            if (i == 0) {
                assertEquals(0x08, f[10].toInt())
                slots.remove(f[13].toInt())
                if (onShow == f[13].toInt()) { flashes++; onShow = PROGRAM }
            }
            if (f[10].toInt() == 0x18) { onShow = f[13].toInt(); if (f[11].toInt() == 6) held = (f[16].toInt() and 255) or ((f[17].toInt() and 255) shl 8) }
        }
    }
    override suspend fun request(command: Packets.Command) {
        val f = command.frame(1)
        if (f[10].toInt() == 0x18) { onShow = f[13].toInt(); shows++; if (f[11].toInt() == 6) held = (f[16].toInt() and 255) or ((f[17].toInt() and 255) shl 8) }
        if (f[10].toInt() == 0x08) { keys.remove(f[13] + 1); if (onShow == f[13].toInt()) { flashes++; onShow = PROGRAM } }
    }
    override suspend fun storedKeys() = keys.toMap()
}

private class FakeMemory(override var now: Settings = Settings()) : Memory {
    override fun update(change: (Settings) -> Settings) { now = change(now) }
}

private class FakeCovers(
    var own: PanelPicture? = null, var local: PanelPicture? = null, var animated: PanelPicture? = null, var missing: PanelPicture? = null,
) : Covers {
    override suspend fun own(w: Wanted) = own
    override suspend fun local(w: Wanted) = local
    override suspend fun animated(w: Wanted) = animated
    override suspend fun missing(w: Wanted) = missing
}

@OptIn(ExperimentalCoroutinesApi::class)
class DirectorTest {
    private val backpack = FakeBackpack()
    private val memory = FakeMemory()
    private val covers = FakeCovers()
    private val status = MutableStateFlow(Status())
    private var director = Director(backpack, covers, memory, status)

    private fun still(seed: Int) = PanelPicture(64, 64, listOf(GifEncoder.Frame(IntArray(4096) { it * seed and 0xFFFFFF }, 0)))
    private fun moving() = PanelPicture(64, 64, List(3) { f -> GifEncoder.Frame(IntArray(4096) { (it + f) and 0xFF }, 100) })
    private fun song(title: String) = Song(Track(title, "Example Artist", "Example Album", null, null, true))
    private fun playing(title: String, blank: Boolean = false) = Wanted(64 to 64, song(title), blankWhenIdle = blank)
    private fun idle(blank: Boolean) = Wanted(64 to 64, null, blankWhenIdle = blank)

    @Test fun `the saved program never shows between pictures`() = runTest {
        for (i in 1..5) { covers.local = still(i); director.update(playing("Song $i", true)); director.update(idle(true)) }
        assertEquals(10, backpack.sent)
        assertEquals(0, backpack.flashes)
    }

    @Test fun `the slot on show survives a restart of the app`() = runTest {
        covers.local = still(1); director.update(playing("One"))
        director = Director(backpack, covers, memory, status)
        covers.local = still(2); director.update(playing("Two"))
        assertEquals(0, backpack.flashes)
    }

    @Test fun `a short pause keeps the cover`() = runTest {
        covers.local = still(1); director.update(playing("One", true))
        val pause = launch { director.update(idle(true)) }
        advanceTimeBy(Director.PAUSE_GRACE_MS - 1); pause.cancel()
        director.update(playing("One", true))
        assertEquals("the same cover is not sent again", 1, backpack.sent)
    }

    @Test fun `without the safety net a picture stays for hours and nothing is kept up`() = runTest {
        covers.local = still(1); director.update(playing("One"))
        assertEquals(Packets.LONGEST, backpack.held)
        director.keepUp()
        assertEquals(0, backpack.shows)
    }

    @Test fun `with the safety net a picture holds a minute and is kept up while the phone is there`() = runTest {
        var net = true
        director = Director(backpack, covers, memory, status, hold = { if (net) Director.SAFETY_HOLD_S else Packets.LONGEST })
        covers.local = still(1); director.update(playing("One"))
        assertEquals(Director.SAFETY_HOLD_S, backpack.held)
        val slot = backpack.onShow
        director.keepUp()
        assertEquals(1, backpack.shows); assertEquals(slot, backpack.onShow); assertEquals(Director.SAFETY_HOLD_S, backpack.held)
        // Switched off: the picture gets the long time once, then nothing more.
        net = false
        director.keepUp(); director.keepUp()
        assertEquals(2, backpack.shows); assertEquals(Packets.LONGEST, backpack.held)
        assertEquals(0, backpack.flashes)
    }

    @Test fun `the safety net leaves the backpack's own picture alone`() = runTest {
        director = Director(backpack, covers, memory, status, hold = { Director.SAFETY_HOLD_S })
        director.update(idle(false))
        director.keepUp()
        assertEquals(0, backpack.shows)
    }

    @Test fun `goes dark soon after a reconnect`() = runTest {
        director.update(idle(true))
        assertEquals(Director.SKIP_GRACE_MS, currentTime)
        assertEquals(Showing.BLANK, status.value.showing)
    }

    @Test fun `the backpack gets its own playlist back`() = runTest {
        val before = backpack.playing
        covers.local = still(1); director.update(playing("One"))
        backpack.playing = Playback(1, 0, listOf(3)) // whatever it says during a cover is not its normal picture
        covers.local = still(2); director.update(playing("Two"))
        director.update(idle(false))
        assertEquals(before, backpack.playing)
        assertEquals(PROGRAM, backpack.onShow)
        assertEquals("asked only while its own picture was showing", 1, backpack.asked)
    }

    @Test fun `the user's default picture comes before the playlist`() = runTest {
        memory.update { it.copy(defaultSlot = 60) }
        director.update(idle(false))
        assertEquals(Playback(1, 0, listOf(60)), backpack.playing)
        director.update(idle(false))
        assertEquals("the default is not mistaken for the playlist", (1..60).toList(), Playback.parse(memory.now.normalPlayback)!!.ids)
    }

    @Test fun `a song without a cover respects the dark screen`() = runTest {
        director.update(playing("No cover", true))
        assertEquals(Showing.BLANK, status.value.showing)
        director.update(playing("No cover"))
        assertEquals(Showing.NORMAL, status.value.showing)
    }

    @Test fun `a late cover wins over going dark`() = runTest {
        val first = launch { director.update(playing("One", true)) }
        advanceTimeBy(Director.SKIP_GRACE_MS + Director.ART_GRACE_MS - 1); runCurrent(); first.cancel()
        assertEquals(0, backpack.sent)
    }

    @Test fun `your own cover comes first, with the still one while it loads`() = runTest {
        covers.local = still(1); covers.animated = moving(); covers.own = still(9)
        director.update(playing("One"))
        assertEquals(1, backpack.sent)
        covers.own = moving()
        director.update(playing("Two"))
        assertEquals(3, backpack.sent)
        assertTrue(status.value.picture!!.animated)
        assertEquals(0, backpack.flashes)
    }

    @Test fun `nothing is sent without a connection`() = runTest {
        covers.local = still(1)
        director.update(Wanted(null, song("One")))
        assertEquals(0, backpack.sent)
        assertEquals(Showing.NOTHING, status.value.showing)
    }

    /** Noise does not compress, so this is far over the preview limit. */
    private fun large(seed: Int) = java.util.Random(seed.toLong()).let { r ->
        PanelPicture(64, 64, List(12) { GifEncoder.Frame(IntArray(4096) { r.nextInt(0x1000000) }, 100) })
    }
    private fun withOwn(title: String) = playing(title).let { it.copy(own = OwnCover(OwnCover.songKey(it.song!!.track)!!, title)) }

    @Test fun `a long animation is saved once and then only played`() = runTest {
        for (i in 1..43) backpack.keys[i] = ByteArray(20) { 7 }
        covers.own = large(1); director.update(withOwn("One"))
        assertEquals(59, backpack.onShow)
        director.update(idle(true))
        val before = backpack.sent
        director.update(withOwn("One"))
        assertEquals(before, backpack.sent)
        assertEquals(59, backpack.onShow)
        assertEquals(0, backpack.flashes)
    }

    @Test fun `sparing the storage cuts a long animation short instead of saving it`() = runTest {
        memory.now = memory.now.copy(spareStorage = true)
        covers.animated = large(1)
        director.update(playing("One"))
        assertEquals("nothing saved", 0, backpack.keys.size)
        assertEquals(0, memory.now.storageWrites)
        memory.now = memory.now.copy(spareStorage = false)
        covers.animated = large(2)
        director.update(playing("Two"))
        assertEquals(1, backpack.keys.size)
        assertEquals("counted", 1, memory.now.storageWrites)
    }

    @Test fun `songs of one album share their saved moving cover`() = runTest {
        covers.animated = large(1)
        director.update(playing("One"))
        val stored = backpack.keys.size
        val sent = backpack.sent
        director.update(playing("Two"))
        assertEquals("saved once", stored, backpack.keys.size)
        assertEquals("only played", sent, backpack.sent)
        assertEquals(stored, backpack.keys.size)
        covers.animated = large(2)
        director.update(playing("Three"))
        assertEquals("another animation is saved", stored + 1, backpack.keys.size)
    }

    @Test fun `a game stays on over the music and starts once`() = runTest {
        covers.local = still(1)
        director.update(playing("One").copy(pinned = Pin.Game(Games.TETRIS, 1)))
        val sent = backpack.sent
        director.update(playing("Two").copy(pinned = Pin.Game(Games.TETRIS, 1)))
        assertEquals("no cover over the game", sent, backpack.sent)
        assertEquals(null, status.value.picture)
    }

    @Test fun `saved covers stay out of the user's programs`() = runTest {
        for (i in 1..57) backpack.keys[i] = ByteArray(20) { 7 }
        for (i in 1..5) { covers.own = large(i); director.update(withOwn("Song $i")) }
        assertTrue((1..57).all { backpack.keys[it]!!.contentEquals(ByteArray(20) { 7 }) })
        assertEquals(60, backpack.keys.size)
        for (i in 58..60) backpack.keys[i] = ByteArray(20) { 7 }
        director = Director(backpack, covers, memory, status)
        covers.local = still(1); covers.own = large(9); director.update(withOwn("Full"))
        assertEquals("falls back to the still cover", 1, status.value.picture!!.frames.size)
    }

    @Test fun `a new version replaces the old one and removing frees the space`() = runTest {
        covers.own = large(1); director.update(withOwn("One"))
        director.update(idle(true))
        covers.own = large(2); director.update(withOwn("One"))
        assertEquals(1, backpack.keys.size)
        director.dropSaved(withOwn("One").own!!.key)
        director.update(withOwn("One"))
        assertEquals("not while it is on show", 1, backpack.keys.size)
        director.update(idle(true))
        assertEquals(0, backpack.keys.size)
        assertEquals(0, backpack.flashes)
    }

    @Test fun `a refused animation is not tried again`() = runTest {
        covers.own = large(1); backpack.refuse = true
        runCatching { director.update(withOwn("One")) }
        backpack.refuse = false
        val tries = backpack.sent
        director.update(withOwn("One"))
        assertEquals("only the still frame", tries + 1, backpack.sent)
    }

    @Test fun `empty programs count as free for the default picture`() = runTest {
        memory.update { it.copy(normalPlayback = backpack.playing.text()) } // names all 60, used or not
        for (i in 1..43) backpack.keys[i] = ByteArray(20) { 7 }
        director.saveDefault(large(1), 1.6f)
        assertEquals(60, memory.now.defaultSlot)
        director.removeDefault()
        assertEquals(43, backpack.keys.size)
    }

    @Test fun `saving a default picture while a long animation is saved uses two programs`() = runTest {
        backpack.sendMs = 3000
        covers.own = large(1)
        val song = launch { director.update(withOwn("One")) }
        advanceTimeBy(Director.SKIP_GRACE_MS + 1000) // half way through the animation
        val save = launch { director.saveDefault(large(2), 1.6f) }
        song.join(); save.join()
        assertEquals(setOf(59, 60), backpack.keys.keys)
        assertEquals(59, memory.now.defaultSlot)
    }

    @Test fun `what the user shows stays over the music and leaves nothing behind`() = runTest {
        covers.local = still(1); director.update(playing("One"))
        val mine = large(5)
        director.update(playing("Two").copy(pinned = Pin.Picture(mine)))
        assertEquals(Showing.PICTURE, status.value.showing)
        assertEquals(1, backpack.keys.size)
        director.update(playing("Three").copy(pinned = Pin.Picture(large(6))))
        assertEquals("the next one takes the same program", 1, backpack.keys.size)
        director.dropSaved(Director.PINNED)
        director.update(playing("Three"))
        assertEquals(Showing.COVER, status.value.showing)
        assertEquals(0, backpack.keys.size)
        assertEquals(0, backpack.flashes)
    }

    @Test fun `the same picture pinned again plays again`() = runTest {
        director.update(idle(true).copy(pinned = Pin.Picture(still(3))))
        val before = backpack.sent
        director.update(idle(true).copy(pinned = Pin.Picture(still(3)))) // a coin that lands on heads twice
        assertTrue(backpack.sent > before)
        val again = backpack.sent
        val same = Pin.Picture(still(4))
        director.update(idle(true).copy(pinned = same)); director.update(idle(true).copy(pinned = same))
        assertEquals("but not when nothing changed", again + 1, backpack.sent)
    }

    @Test fun `a dark hour hides music but not what the user shows`() = runTest {
        covers.local = still(1)
        director.update(playing("One").copy(dark = true))
        assertEquals(Showing.BLANK, status.value.showing)
        director.update(playing("One").copy(dark = true, pinned = Pin.Picture(still(2))))
        assertEquals(Showing.PICTURE, status.value.showing)
        director.update(playing("One"))
        assertEquals(Showing.COVER, status.value.showing)
    }

    @Test fun `the clock takes the place of the normal picture and moves on without a wait`() = runTest {
        director.update(idle(true).copy(clock = still(1)))
        assertEquals(Showing.CLOCK, status.value.showing)
        val before = currentTime
        director.update(idle(true).copy(clock = still(2)))
        assertTrue(currentTime - before < 1000)
        assertEquals(0, backpack.flashes)
    }

    @Test fun `saves, lists, shows and deletes programs`() = runTest {
        backpack.keys[3] = ByteArray(20) { 7 }
        director.update(playing("One"))
        val n = director.saveProgram(still(5), 1f)
        assertEquals(listOf(3 to Program.Kind.OTHER_APP, n to Program.Kind.SAVED), director.programs().map { it.number to it.kind })
        director.update(playing("One").copy(pinned = Pin.Program(3)))
        assertEquals(2, backpack.onShow)
        director.useProgram(n)
        assertEquals(Program.Kind.NORMAL, director.programs().last().kind)
        director.deleteProgram(n)
        assertEquals(setOf(3), backpack.keys.keys)
        assertEquals(null, memory.now.defaultSlot)
    }

    @Test fun `a chosen loop becomes the normal picture`() = runTest {
        backpack.keys[3] = ByteArray(20) { 7 }; backpack.keys[9] = ByteArray(20) { 8 }
        covers.local = still(1); director.update(playing("One"))
        director.loop(listOf(9, 3, 40))
        assertEquals(Playback(0, 0, listOf(9, 3)), backpack.playing)
        director.update(playing("Two")); director.update(idle(false))
        assertEquals("a song in between does not change it", "0,0,9,3", memory.now.normalPlayback)
        assertEquals(Playback(0, 0, listOf(9, 3)), backpack.playing)
    }

    @Test fun `makes room when the backpack has none, without showing the saved program`() = runTest {
        covers.local = still(1); director.update(playing("One"))
        director.update(playing("One").copy(pinned = Pin.Countdown(5000)))
        backpack.tight = true
        covers.local = PanelPicture(64, 64, listOf(GifEncoder.Frame(IntArray(4096) { it }, 0)))
        director.update(playing("Two"))
        assertEquals(Showing.COVER, status.value.showing)
        assertEquals(0, backpack.flashes)
    }
}
