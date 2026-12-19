package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ClassicsTest {
    private fun tap(g: LiveGame, grid: TapGrid, col: Int, row: Int, now: Long = 0) = g.input(grid.centre(col, row), now)

    @Test fun `reversi flips and refuses moves that flip nothing`() {
        val g = Reversi(Random(1), vsPhone = false)
        assertFalse(g.place(0, 0))
        assertEquals(1, g.flips(2, 3, 0).size)
        tap(g, LiveGames.REVERSI.grid!!, 3, 2) // red at row 2, column 3
        assertEquals(0, g.board[2][3]); assertEquals("flipped", 0, g.board[3][3]); assertEquals(1, g.turn)
    }

    @Test fun `reversi against the phone answers by itself`() {
        val g = Reversi(Random(1), vsPhone = true)
        tap(g, LiveGames.REVERSI.grid!!, 3, 2, now = 0)
        g.tick(100); assertEquals("waits a moment", 1, g.turn)
        g.tick(1000); assertEquals(0, g.turn)
    }

    @Test fun `checkers must jump, and crowns on the far side`() {
        val g = Checkers(Random(1), vsPhone = false)
        g.board.forEach { it.fill(-1) }
        g.board[4][3] = 0; g.board[3][4] = 1; g.board[6][1] = 0
        assertTrue(g.legal().all { it.jump })
        g.move(g.legal().single())
        assertEquals(-1, g.board[3][4]); assertEquals(0, g.board[2][5]); assertEquals(1, g.turn)

        val k = Checkers(Random(1), vsPhone = false)
        k.board.forEach { it.fill(-1) }
        k.board[1][2] = 0; k.board[7][0] = 1
        k.move(Checkers.Move(1, 2, 0, 1, false))
        assertEquals("king", 2, k.board[0][1])
    }

    @Test fun `checkers by tapping a piece and then a square`() {
        val g = Checkers(Random(1), vsPhone = false)
        val grid = LiveGames.CHECKERS.grid!!
        tap(g, grid, 0, 5); tap(g, grid, 1, 4)
        assertEquals(0, g.board[4][1]); assertEquals(-1, g.board[5][0]); assertEquals(1, g.turn)
    }

    @Test fun `go captures, forbids suicide and ko, and counts the area`() {
        val g = Go(Random(1), vsPhone = false)
        val n = Go.N
        fun at(x: Int, y: Int) = y * n + x
        // Blue surrounds a white stone at (1,1); white answers far away.
        for ((b, w) in listOf(at(1, 0) to at(1, 1), at(0, 1) to at(8, 8), at(2, 1) to at(8, 7))) { assertTrue(g.play(b)); assertTrue(g.play(w)) }
        assertTrue(g.play(at(1, 2)))
        assertEquals("taken", -1, g.board[at(1, 1)])
        assertNull("no stone may fill its own last liberty", g.tryPlay(at(1, 1), 1))
        g.pass(); g.pass()
        assertTrue(g.over)
        val (blue, white) = g.score()
        assertTrue(blue > 4); assertEquals(2 + Go.KOMI, white, 0.01)
    }

    @Test fun `every game draws without failing`() {
        for (game in LiveGames.entries) {
            val g = game.make(Random(2), Setup(vsPhone = game.canVsPhone), 0)
            val s = Screen()
            g.draw(s); g.tick(5000); g.draw(s)
        }
    }

    @Test fun `each half hears what happened to its player`() {
        val g = ReactionDuel(Random(3), tricky = false, now = 0)
        g.input(Input.Down(1), 10) // before the signal
        assertEquals(News.EARLY, g.feedback(1)!!.news)
        assertEquals(News.POINT, g.feedback(0)!!.news); assertEquals(1, g.feedback(0)!!.score)
        val q = QuickDraw(Random(3), tricky = false, now = 0)
        assertEquals(News.HOLD, q.feedback(0)!!.news)
    }
}
