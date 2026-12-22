package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class MazeRaceTest {
    @Test fun eachPhoneTiltsItsOwnBall() {
        val m = Maze(Random(1), 0, players = 2)
        val s = Screen(); m.draw(s)
        val red = s.pixels.indexOfFirst { it == Colours.PLAYER[0] }; val blue = s.pixels.indexOfFirst { it == Colours.PLAYER[1] }
        m.input(Input.Tilt(0f, 9.8f, player = 1), 0) // only player 1 tilts down
        for (t in 0L..1500L step 50) m.tick(t)
        s.clear(); m.draw(s)
        assertEquals(red, s.pixels.indexOfFirst { it == Colours.PLAYER[0] })
        assertEquals(true, s.pixels.indexOfFirst { it == Colours.PLAYER[1] } != blue)
    }

    @Test fun onYourOwnItStaysYellow() {
        val m = Maze(Random(1), 0)
        val s = Screen(); m.draw(s)
        assertEquals(4, s.pixels.count { it == Colours.YELLOW })
        assertNull(m.result())
    }

    @Test fun mazeTakesFriends() {
        assertEquals(true, LiveGames.MAZE.friends)
        assertEquals(true, LiveGames.SAND.friends)
    }
}
