package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.protocol.Packets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class LiveGamesTest {
    private fun hex(c: Packets.Command) = c.frame(1).joinToString("") { "%02x".format(it) }

    @Test fun fillMatchesWhatTheBackpackTook() =
        assertEquals("aa55ffff15000100c102320d01ff000000000000003f003f00", hex(Packets.liveFill(0xFF0000, 0, 0, 63, 63)).dropLast(4))

    @Test fun firstFrameIsBackgroundThenTheRest() {
        val s = Screen(); s.fill(10, 10, 3, 2, Colours.RED)
        val c = LiveDiff.commands(null, s.pixels)
        assertEquals(2, c.size)
        // red: a box from x 8 to 15 (whole bytes), rows 10 and 11, one mask byte each: 0b00111000
        assertTrue(hex(c[1]), hex(c[1]).contains("320f00" + "ff202000" + "08000a000f000b00" + "3838"))
    }

    @Test fun onlyChangesAreSent() {
        val a = Screen(); val b = Screen(); b.set(40, 5, Colours.BLUE)
        val c = LiveDiff.commands(a.pixels, b.pixels)
        assertEquals(1, c.size)
        assertEquals(0, LiveDiff.commands(b.pixels, b.pixels.copyOf()).size)
    }

    @Test fun reactionEarlyTapGivesThePointAway() {
        val g = ReactionDuel(Random(1), tricky = false, now = 0)
        g.input(Input.Down(0), 100)
        assertEquals(listOf(0, 1), g.score.toList())
    }

    @Test fun quickDrawLiftingBeforeDrawLoses() {
        val g = QuickDraw(Random(1), tricky = false, now = 0)
        g.input(Input.Down(0), 0); g.input(Input.Down(1), 0); g.tick(10)
        g.input(Input.Up(1), 500)
        assertEquals(listOf(1, 0), g.score.toList())
    }

    @Test fun tugOfWarWaitsForTheCountdown() {
        val g = TugOfWar(Random(1), 0)
        g.input(Input.Down(0), 1000); assertEquals(0, g.rope)
        g.input(Input.Down(0), 3500); assertEquals(-1, g.rope)
    }

    @Test fun ticTacToePhoneNeverLoses() {
        repeat(40) { round ->
            val r = Random(round)
            val g = TicTacToe(r, vsPhone = true)
            var t = 0L
            while (g.board.any { it < 0 }) {
                val free = g.board.indices.filter { g.board[it] < 0 }
                val c = free.random(r)
                g.input(Input.Touch(c % 3 * 21 + 5, c / 3 * 21 + 5), t); t += 1000; g.tick(t)
                if (WON.any { l -> l.all { g.board[it] == 0 } }) error("X won in round $round")
                if (WON.any { l -> l.all { g.board[it] == 1 } }) break
            }
        }
    }

    @Test fun fourInARowBlocks() {
        val g = FourInARow(Random(1), vsPhone = true)
        var t = 0L
        for (col in 0..2) { g.input(Input.Touch(col * 9 + 2, 30), t); t += 1000; g.tick(t) }
        // red has three along the bottom (unless the phone already blocked); the phone must have a disc at column 3
        assertTrue((0 until FourInARow.ROWS).any { g.grid[it][3] == 1 })
    }

    @Test fun mazeReachesTheGoal() {
        val m = Maze(Random(7), 0)
        val seen = BooleanArray(64 * 64); val queue = ArrayDeque(listOf(2 * 64 + 2)); seen[2 * 64 + 2] = true
        while (queue.isNotEmpty()) { val p = queue.removeFirst(); for (d in intArrayOf(1, -1, 64, -64)) { val q = p + d; if (q in seen.indices && !seen[q] && !m.wall[q]) { seen[q] = true; queue += q } } }
        assertTrue(seen[60 * 64 + 60])
    }

    @Test fun everyGameDraws() {
        for (g in LiveGames.entries) {
            val game = g.make(Random(3), Setup(), 0)
            val s = Screen()
            for (t in 0L..5000L step 70) { game.tick(t); s.clear(); game.draw(s) }
        }
    }

    companion object {
        private val WON = listOf(listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8), listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8), listOf(0, 4, 8), listOf(2, 4, 6))
    }
}
