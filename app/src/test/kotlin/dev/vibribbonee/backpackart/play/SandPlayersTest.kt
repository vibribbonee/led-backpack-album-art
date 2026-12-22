package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class SandPlayersTest {
    @Test fun eachPlayerPoursWithTheirOwnPen() {
        val s = FallingSand(Random(1))
        s.input(Input.Button(1, Grain.pens.indexOf(Grain.WALL)), 0)
        s.input(Input.Touch(10, 10, 0), 0); s.input(Input.Up(0), 0)
        s.input(Input.Touch(50, 10, 1), 0); s.input(Input.Up(1), 0)
        assertEquals(Grain.WALL, s.grid[10 * 64 + 50]) // player 1 picked walls
        assertEquals(Grain.SAND, s.pen) // player 0 still pours sand
    }

    @Test fun twoFingersPourAtOnce() {
        val s = FallingSand(Random(2))
        s.input(Input.Button(0, FallingSand.SIZES + 0), 0); s.input(Input.Button(1, FallingSand.SIZES + 0), 0)
        s.input(Input.Button(1, Grain.pens.indexOf(Grain.WATER)), 0)
        s.input(Input.Touch(5, 0, 0), 0); s.input(Input.Touch(60, 0, 1), 0)
        repeat(100) { s.tick(it * 40L) }
        assertTrue((0 until 64 * 64).any { s.grid[it] == Grain.SAND && it % 64 < 32 })
        assertTrue((0 until 64 * 64).any { s.grid[it] == Grain.WATER && it % 64 > 32 })
    }

    @Test fun buttonsFitTheWireToFriends() {
        // A friend's buttons travel as numbers up to 31.
        assertTrue(FallingSand.ERASER <= 31 && FallingSand.SIZES + 2 <= 31 && FallingSand.CLEAR <= 31)
        assertTrue(FallingSand.SIZES > FallingSand.ERASER)
    }

    @Test fun theBrowserPageHasTheSamePens() {
        val page = File("src/main/assets/party.html").readText()
        val list = Regex("""const SAND_PENS = \[(.*?)\];""").find(page)!!.groupValues[1]
        val colours = Regex(""""#([0-9a-f]{6})"""").findAll(list).map { it.groupValues[1].toInt(16) }.toList()
        assertEquals(Grain.pens.map { it.colour }, colours)
        assertTrue("const SAND_SIZES = ${FallingSand.SIZES}, SAND_CLEAR = ${FallingSand.CLEAR};" in page)
    }
}
