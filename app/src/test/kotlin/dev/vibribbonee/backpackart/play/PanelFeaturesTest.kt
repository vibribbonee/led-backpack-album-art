package dev.vibribbonee.backpackart.play

import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Zones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelFeaturesTest {
    @Test fun featuresComeFromWhatThePanelSays() {
        val bag = LinkState.Ready(64, 64, 8, true, about = listOf("V2.9.1#V20", "server", "pwd", "remote", "car_linkage", "HS:2", "MTU:512", "power"))
        assertTrue(bag.carSignals); assertTrue(bag.remote); assertFalse(bag.clock); assertFalse(bag.voice)
        val other = LinkState.Ready(32, 16, 8, false, about = listOf("V1.0VOICE2", "CLOCK:1", "non_remote", "non_car_linkage"))
        assertFalse(other.carSignals); assertFalse(other.remote); assertTrue(other.clock); assertTrue(other.voice)
        assertFalse(LinkState.Ready(64, 64, 8, false).carSignals)
    }

    @Test fun signLoopsForTheWires() {
        val left = Signs.loop(Signs.LEFT)
        assertTrue(left.size > 1)
        assertTrue(left.any { f -> (0 until 64 * 32).any { f.rgb[it % 32 + it / 32 * 64] != 0 } }) // left half lights
        val brake = Signs.loop(Signs.NONE, brake = true)
        assertEquals(1, brake.size)
        assertTrue(brake[0].rgb.any { it and 0xFF0000 == 0xFF0000 && it and 0xFF00 < 0x4000 })
    }

    @Test fun lettersOverAMovingBackground() {
        val letters = PanelPicture(2, 1, listOf(GifEncoder.Frame(intArrayOf(0xFFFFFF, 0), 1000)))
        val back = PanelPicture(2, 1, listOf(GifEncoder.Frame(intArrayOf(0x0000FF, 0xC86400), 100), GifEncoder.Frame(intArrayOf(0, 0x640000), 100)))
        val out = Zones.over(letters, back, 0.5f)
        assertEquals(2, out.frames.size)
        assertEquals(0xFFFFFF, out.frames[0].rgb[0])
        assertEquals(0x643200, out.frames[0].rgb[1])
        assertEquals(0x320000, out.frames[1].rgb[1])
    }

    @Test fun sidewaysTurnsAQuarter() {
        // 3 wide, 2 high: top row 1 2 3, bottom row 4 5 6
        val p = PanelPicture(3, 2, listOf(GifEncoder.Frame(intArrayOf(1, 2, 3, 4, 5, 6), 100)))
        val t = dev.vibribbonee.backpackart.image.TextPicture.turn(p)
        assertEquals(2, t.width); assertEquals(3, t.height)
        // turned clockwise: 4 1 / 5 2 / 6 3
        assertEquals(listOf(4, 1, 5, 2, 6, 3), t.frames[0].rgb.toList())
    }

    @Test fun powerOnState() {
        val frame = dev.vibribbonee.backpackart.protocol.Packets.setPowerOn(2, false).frame(5)
        assertEquals(listOf(0x04, 3, 0x80, 2, 0), frame.drop(10).take(5).map { it.toInt() and 0xFF })
        val reply = dev.vibribbonee.backpackart.protocol.Reply(5, null, mapOf(0x04 to byteArrayOf(0x80.toByte(), 1, 1)), false)
        assertEquals(1 to true, reply.powerOn)
        assertEquals(null, dev.vibribbonee.backpackart.protocol.Reply(5, null, mapOf(0x04 to byteArrayOf(0, 1)), false).powerOn)
    }
}
