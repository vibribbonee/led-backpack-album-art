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

    @Test fun theGuideSeesTheMapAndTheBackpackOnlyTheLantern() {
        val m = Maze(Random(1), 0, players = 2, guide = true)
        val map = m.phone()!!; val pack = Screen(); m.draw(pack)
        val wall = { sc: Screen -> sc.pixels.count { it == 0x203080 } }
        assertEquals(true, wall(pack) in 1 until wall(map) / 3) // a few walls round the ball, not the maze
        assertEquals(0, pack.pixels.count { it == Colours.PLAYER[0] }) // the guide has no ball
        assertEquals(4, pack.pixels.count { it == Colours.PLAYER[1] })
    }

    @Test fun theGuidesTapFlashesOnTheBackpack() {
        val m = Maze(Random(1), 0, players = 2, guide = true)
        m.input(Input.Touch(30, 40, player = 0), 0); m.tick(0)
        val s = Screen(); m.draw(s)
        assertEquals(Colours.WHITE, s[30, 40])
        m.input(Input.Tilt(9.8f, 9.8f, player = 0), 0) // tilting the guide's phone moves nothing
        for (t in 0L..1500L step 50) m.tick(t)
        assertNull(m.result())
    }

    @Test fun withNobodyToGuideItIsTheUsualMaze() {
        val m = Maze(Random(1), 0, players = 1, guide = true)
        assertNull(m.phone())
        val s = Screen(); m.draw(s)
        assertEquals(4, s.pixels.count { it == Colours.YELLOW })
    }

    @Test fun hiddenWallsAreDarkFromTheStart() {
        val wall = { m: Maze -> Screen().also { m.tick(500); m.draw(it) }.pixels.count { it == 0x203080 } }
        assertEquals(true, wall(Maze(Random(1), 0, hard = true)) > 100) // fading: still there at first
        assertEquals(0, wall(Maze(Random(1), 0, hard = true, hidden = true)))
    }
}
