package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import kotlin.random.Random

class StagedTest {
    @Test fun `intro, countdown, play, and a tap after the end starts over`() {
        val g = Staged(LiveGames.REACTION, Setup(tricky = false), Random(4), 0)
        assertEquals(Stage.Step.INTRO, g.stage.step)
        g.input(Input.Start, 100); g.tick(100)
        assertEquals(Stage.Step.COUNTDOWN, g.stage.step); assertEquals(3, g.stage.count)
        g.input(Input.Down(0), 200) // too soon to count
        assertNull(g.feedback(0)?.score?.takeIf { it > 0 })
        var t = 100 + Staged.COUNT_MS
        g.tick(t); assertEquals(Stage.Step.PLAYING, g.stage.step)
        // Blue keeps tapping; whether early or on time, someone gets to five.
        repeat(40) { if (g.result() == null) { t += 2000; g.tick(t); g.input(Input.Down(1), t); g.tick(t + 1) } }
        val won = g.result()!!; assertEquals(Stage.Step.OVER, g.stage.step)
        g.input(Input.Down(1), t + 100); assertEquals("not straight away", won, g.result())
        g.input(Input.Down(1), t + 2000); g.tick(t + 2001)
        assertEquals(Stage.Step.COUNTDOWN, g.stage.step); assertEquals(0, g.feedback(0)!!.score)
    }

    @Test fun `board games skip the countdown, and the intro can be left out`() {
        val g = Staged(LiveGames.REVERSI, Setup(intro = false), Random(4), 0)
        g.tick(10); assertEquals(Stage.Step.PLAYING, g.stage.step)
    }

    @Test fun `the intro starts the game by itself after a while`() {
        val g = Staged(LiveGames.GO, Setup(), Random(4), 0)
        g.tick(Staged.INTRO_MS + 1); assertEquals(Stage.Step.PLAYING, g.stage.step)
    }

    @Test fun `every game draws on stage`() {
        for (k in LiveGames.entries) {
            val g = Staged(k, Setup(vsPhone = k.canVsPhone), Random(2), 0)
            val s = Screen()
            for (t in longArrayOf(0, 3000, 7000, 9000, 12000)) { g.tick(t); s.clear(); g.draw(s) }
        }
    }

    /** With SHEET set to a file, draws moments of a match into it, to look at. */
    @Test fun sheet() {
        val out = System.getenv("SHEET") ?: return
        val g = Staged(LiveGames.REACTION, Setup(tricky = false), Random(4), 0)
        val frames = mutableListOf<IntArray>()
        fun snap(t: Long) { g.tick(t); val s = Screen(); g.draw(s); frames += s.pixels.copyOf() }
        snap(2000); g.input(Input.Start, 2100); snap(2200); snap(4900)
        var t = 2100 + Staged.COUNT_MS
        snap(t)
        t += 1000; g.input(Input.Down(1), t); snap(t + 70); snap(t + 300)
        repeat(4) { t += 2000; g.tick(t); g.input(Input.Down(1), t); g.tick(t + 1) }
        snap(t + 300); snap(t + 900); snap(t + 2000)
        // A plain PPM picture, as java.awt is not there in these tests.
        val w = frames.size * 66
        val bytes = java.io.ByteArrayOutputStream()
        bytes.write("P6 $w 64 255\n".toByteArray())
        for (y in 0 until 64) for (x in 0 until w) { val n = x / 66; val c = if (x % 66 < 64) frames[n][y * 64 + x % 66] else 0x333333; bytes.write(c shr 16 and 255); bytes.write(c shr 8 and 255); bytes.write(c and 255) }
        File(out).writeBytes(bytes.toByteArray())
    }

    @Test fun `simon's hard mode shows only the newest colour`() {
        val g = Simon(Random(5), tricky = false, now = 0, hard = true)
        var t = 0L
        fun showAll(): Int { var lit = 0; var was = false; repeat(200) { t += 50; g.tick(t); val s = Screen(); g.draw(s); val on = s.pixels.any { p -> SIMON_COLOURS.any { it and 0xFFFFFF == p } }; if (on && !was) lit++; was = on }; return lit }
        showAll()
        g.input(Input.Button(0, g.sequence[0]), t)
        assertEquals(2, g.sequence.size)
        assertEquals("only one colour lights up in round two", 1, showAll())
        val easy = Simon(Random(5), tricky = false, now = 0)
        t = 0; fun showEasy(): Int { var lit = 0; var was = false; repeat(200) { t += 50; easy.tick(t); val s = Screen(); easy.draw(s); val on = s.pixels.any { p -> SIMON_COLOURS.any { it and 0xFFFFFF == p } }; if (on && !was) lit++; was = on }; return lit }
        showEasy(); easy.input(Input.Button(0, easy.sequence[0]), t)
        assertEquals("both in the normal game", 2, showEasy())
    }

    @Test fun `the hard maze has holes that leave room to pass, and the walls fade`() {
        val m = Maze(Random(6), 0, hard = true)
        assertEquals(Maze.HOLES, m.holes.size)
        for ((hx, hy) in m.holes) { assertEquals("not in a wall", false, (0..1).any { j -> (0..1).any { i -> m.wall[(hy + j) * 64 + hx + i] } }); assertEquals(true, hx % Maze.C == 3 && hy % Maze.C == 3) }
        val s = Screen(); m.tick(1000); m.draw(s); val early = s.pixels.count { it == 0x203080 }
        m.tick(11_000); s.clear(); m.draw(s)
        assertEquals(true, early > 300); assertEquals("gone after ten seconds", 0, s.pixels.count { it != 0 && it != Colours.RED && it != Colours.GREEN && it != Colours.YELLOW })
    }
}
