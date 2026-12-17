package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Test

class PlacementTest {
    private val wide = Placement.Sizes(200, 100, 64, 64)

    @Test fun `fills or shows all`() {
        assertEquals(0.64f, Placement.start(true, wide).scale(wide), 1e-4f)
        assertEquals(0.32f, Placement.start(false, wide).scale(wide), 1e-4f)
    }

    @Test fun `moves no further than its edge`() {
        val p = Placement().moved(1000f, 1000f, wide)
        assertEquals(0.25f, p.x, 1e-4f); assertEquals("nothing to see above or below", 0.5f, p.y, 1e-4f)
        assertEquals(0.5f - 6.4f / 0.64f / 200, Placement().moved(6.4f, 0f, wide).x, 1e-4f)
        assertEquals(0.5f, Placement.start(false, wide).moved(50f, 50f, wide).x, 1e-4f)
    }

    @Test fun `zooms between all of it and a lot`() {
        assertEquals(0.5f, Placement().zoomed(0.01f, wide).zoom, 1e-4f)
        assertEquals(Placement.MOST, Placement().zoomed(100f, wide).zoom, 1e-4f)
        val corner = Placement(zoom = 4f).moved(1000f, 1000f, wide)
        assertEquals("comes back over the panel", 0.25f, corner.zoomed(0.25f, wide).x, 1e-4f)
    }

    @Test fun `follows the finger when turned`() {
        var p = Placement(zoom = 4f)
        // Turned once, the left of the picture is at the top, so dragging down moves along its width.
        p = p.turned(wide); assertEquals(1, p.turns)
        val down = p.moved(0f, 10f, wide); assertEquals(true, down.x < 0.5f); assertEquals(0.5f, down.y, 1e-4f)
        val right = p.moved(10f, 0f, wide); assertEquals(true, right.y > 0.5f); assertEquals(0.5f, right.x, 1e-4f)
        repeat(3) { p = p.turned(wide) }; assertEquals(0, p.turns)
    }
}
