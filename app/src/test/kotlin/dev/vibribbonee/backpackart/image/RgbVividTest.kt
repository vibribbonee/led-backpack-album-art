package dev.vibribbonee.backpackart.image

import org.junit.Assert.assertEquals
import org.junit.Test

class RgbVividTest {
    @Test fun dullColoursGetLedBright() {
        assertEquals(0xFF7F00, Rgb.vivid(0x804000)) // same hue, top channel full
        assertEquals(0xFFFFFF, Rgb.vivid(0x606060)) // grey becomes white
        assertEquals(0, Rgb.vivid(0x030201)) // near black stays dark
        assertEquals(0x00FF00, Rgb.vivid(0x00FF00))
    }
}
