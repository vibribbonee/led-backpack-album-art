package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryTest {
    private val full = Battery(on = true, mah = 10_000).tell(1f) // 31.45 Wh

    @Test fun `knows nothing until told`() {
        assertNull(Battery(on = true).drained(5f, 3f).level)
        assertEquals(0f, Battery(on = true).drained(5f, 3f).tell(1f).used)
    }

    @Test fun `goes down with use and with the phone`() {
        assertEquals(1 - 10 / 31.45f, full.drained(5f, 2f).level!!, 0.001f)
        assertEquals(1 - 20 / 31.45f, full.drained(5f, 2f).chargedPhone(9f).level!!, 0.001f)
        assertEquals(0f, full.drained(100f, 2f).level!!)
        assertEquals(31.45f / 5, full.hoursLeft(5f)!!, 0.01f)
    }

    @Test fun `learns from running empty, without what the phone took`() {
        val b = full.drained(5f, 2f).chargedPhone(9f).tell(0f) // 10 by the formula, really 21.45
        assertEquals(2.145f, b.scale, 0.001f); assertEquals(1, b.learned)
        val again = b.tell(1f).drained(5f, 2f)
        assertEquals(1 - 21.45f / 31.45f, again.level!!, 0.001f)
        assertEquals("charging teaches nothing", b.scale, b.tell(1f).scale)
        assertEquals("a second time counts for half", (2.145f + 3.145f) / 2, again.tell(0f).scale, 0.001f)
    }

    @Test fun `does not learn from a small drop`() = assertEquals(1f, full.drained(5f, 2f).tell(0.95f).scale)

    @Test fun `does not learn from a correction right away`() = assertEquals(1f, full.drained(5f, 0.1f).tell(0.2f).scale)

    @Test fun `warns once per level`() {
        val low = full.drained(1f, 26f)
        assertNull(full.warning()); assertEquals(0.2f, low.warning())
        assertNull(low.copy(warned = 0.2f).warning())
        assertEquals(0.1f, low.drained(1f, 3f).copy(warned = 0.2f).warning())
        assertEquals("straight to the lowest", 0.1f, full.drained(1f, 30f).warning())
        assertNull(low.copy(warn = false).warning())
    }

    @Test fun `a brighter picture uses more`() {
        fun flat(c: Int) = PanelPicture(2, 2, listOf(GifEncoder.Frame(IntArray(4) { c }, 0)))
        assertEquals(1f, Battery.light(flat(0xFFFFFF)), 0.001f); assertEquals(0f, Battery.light(flat(0)))
        assertEquals("by time", 0.75f, Battery.light(PanelPicture(1, 1, listOf(GifEncoder.Frame(intArrayOf(0xFFFFFF), 300), GifEncoder.Frame(intArrayOf(0), 100)))), 0.001f)
        assertTrue(Battery.watts(15, 1f) > Battery.watts(5, 1f))
        assertEquals(Battery.watts(15, 0f), Battery.watts(1, 0f))
    }
}
