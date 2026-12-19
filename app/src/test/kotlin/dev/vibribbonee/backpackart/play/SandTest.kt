package dev.vibribbonee.backpackart.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SandTest {
    private fun FallingSand.at(x: Int, y: Int) = grid[y * 64 + x]
    private fun FallingSand.put(x: Int, y: Int, g: Grain) { grid[y * 64 + x] = g }
    private fun FallingSand.count(g: Grain) = grid.count { it == g }
    private fun FallingSand.run(steps: Int) = repeat(steps) { step() }

    @Test fun sandFallsAndPiles() {
        val s = FallingSand(Random(1))
        for (x in 30..33) s.put(x, 0, Grain.SAND)
        s.run(80)
        assertEquals(4, s.count(Grain.SAND))
        assertTrue((0..63).count { s.at(it, 63) == Grain.SAND } >= 2) // on the floor
    }

    @Test fun waterSpreadsFlatAndSandSinksThroughIt() {
        val s = FallingSand(Random(2))
        for (y in 0..9) for (x in 30..33) s.put(x, y, Grain.WATER)
        s.run(300)
        assertEquals(40, s.count(Grain.WATER))
        assertTrue((0..63).all { s.at(it, 62) == Grain.EMPTY }) // 40 drops make less than one row: all on the floor
        s.put(10, 0, Grain.SAND)
        s.run(80)
        assertEquals(Grain.SAND, s.at(10, 63).takeIf { it == Grain.SAND } ?: (0..63).map { s.at(it, 63) }.first { it == Grain.SAND })
    }

    @Test fun oilFloatsOnWater() {
        val s = FallingSand(Random(3))
        for (x in 0..63) { s.put(x, 10, Grain.WATER); s.put(x, 9, Grain.WATER); s.put(x, 20, Grain.OIL) }
        s.run(200)
        assertTrue((0..63).all { s.at(it, 63) == Grain.WATER && s.at(it, 62) == Grain.WATER && s.at(it, 61) == Grain.OIL })
    }

    @Test fun fireBurnsPlantsAndWaterPutsItOut() {
        val s = FallingSand(Random(4))
        for (x in 10..20) s.put(x, 40, Grain.PLANT)
        s.put(10, 39, Grain.FIRE)
        s.run(150)
        assertEquals(0, s.count(Grain.PLANT))
        val t = FallingSand(Random(5))
        t.put(5, 63, Grain.FIRE); t.put(6, 63, Grain.WATER)
        t.step()
        assertEquals(0, t.count(Grain.FIRE))
    }

    @Test fun lavaAndWaterMakeStone() {
        val s = FallingSand(Random(6))
        s.put(20, 63, Grain.LAVA); s.put(21, 63, Grain.WATER)
        s.step()
        assertEquals(1, s.count(Grain.STONE))
    }

    @Test fun gunpowderGoesOff() {
        val s = FallingSand(Random(7))
        for (x in 20..40) s.put(x, 63, Grain.GUNPOWDER)
        s.put(20, 62, Grain.FIRE)
        s.run(60)
        assertEquals(0, s.count(Grain.GUNPOWDER))
    }

    @Test fun thePenPoursWhileHeld() {
        val s = FallingSand(Random(8))
        s.input(Input.Button(0, Grain.pens.indexOf(Grain.WATER)), 0)
        s.input(Input.Touch(32, 5), 0)
        repeat(20) { s.tick(it * 70L) }
        val held = s.count(Grain.WATER)
        assertTrue(held > 5)
        s.input(Input.Up(0), 0)
        repeat(20) { s.tick(it * 70L) }
        assertEquals(held, s.count(Grain.WATER))
        s.input(Input.Button(0, FallingSand.CLEAR), 0)
        assertEquals(64 * 64, s.count(Grain.EMPTY))
    }

    @Test fun wallsStayPut() {
        val s = FallingSand(Random(9))
        s.input(Input.Button(0, Grain.pens.indexOf(Grain.WALL)), 0)
        s.input(Input.Touch(32, 10), 0); s.input(Input.Up(0), 0)
        val walls = s.count(Grain.WALL)
        s.run(50)
        assertEquals(walls, s.count(Grain.WALL))
        assertEquals(Grain.WALL, s.at(32, 10))
    }
}
