package dev.vibribbonee.backpackart.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** packets.txt holds known-good packets for the same inputs; see docs/PROTOCOL.md. */
class PacketsTest {
    private val expected = javaClass.getResource("/packets.txt")!!.readText().lines().filter { it.isNotBlank() }
        .associate { l -> l.substringBefore(' ') to l.substringAfter(' ').split(',') }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun check(name: String, sno: Int, vararg c: Packets.Command) =
        assertEquals(name, expected.getValue(name), c.mapIndexed { i, p -> hex(p.frame(sno + i)) })

    private val picture = Ystp.still(64, 64, IntArray(4096) { val x = it % 64; val y = it / 64
        (x * 4 shl 16) or (y * 4 shl 8) or ((x * 7 + y * 13) and 255) })
    private val gif = ByteArray(2000) { if (it < 6) "GIF89a"[it].code.toByte() else (it * 31 + 7).toByte() }

    @Test fun commands() {
        check("info", 1, Packets.hello(""))
        check("info_key", 1, Packets.hello("123456"))
        check("get_play", 3, Packets.getPlayback())
        check("play", 5, Packets.play(1, 0, listOf(12)))
        check("loop", 5, Packets.play(0, 1, listOf(1, 2, 3)))
        check("light", 2, Packets.brightness(6))
        check("pwd_set", 9, Packets.setPassword("123456"))
        check("pwd_off", 9, Packets.removePassword())
        check("del", 6, Packets.deleteStored(12))
        check("power", 2, Packets.power(true))
        check("power_off", 2, Packets.power(false))
        check("get_rotate", 3, Packets.getRotation())
        check("rotate", 3, Packets.rotate(3))
        check("countdown", 4, Packets.countdown(3723))
        check("stopwatch", 4, Packets.stopwatch())
    }

    @Test fun programs() {
        check("preview_static", 7, *Packets.preview(64, 64, picture).toTypedArray())
        check("preview_gif", 7, *Packets.preview(64, 64, gif).toTypedArray())
        check("save_static", 7, *Packets.store(12, 64, 64, picture, null).toTypedArray())
        check("save_gif", 7, *Packets.store(12, 64, 64, gif, null).toTypedArray())
        val key = "0001020304050607080910111213141516171819".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        check("save_keyed", 7, *Packets.store(12, 64, 64, gif, key).toTypedArray())
    }

    private fun reply(type: Int, payload: ByteArray) = Packets.frame(42, type, payload)

    @Test fun repliesSurviveFragmentsAndNoise() {
        val info = "YS000,V1.0,A,64,0,c,pwd,HS:1".toByteArray()
        val packet = reply(0x83, bytes(0x0A, info.size) + info + bytes(0x1B, 5, 1, 64, 0, 64, 0, 0x06, 2, 0, 6))
        val reader = ReplyReader()
        val got = (bytes(1, 2, 0xAA) + packet + reply(0x82, bytes(0))).toList().chunked(20).flatMap { reader.feed(it.toByteArray()) }
        assertEquals(2, got.size)
        assertEquals(42, got[0].sno)
        assertEquals(64 to 64, got[0].size)
        assertEquals(6, got[0].brightness)
        assertTrue("HS:1" in got[0].info!!)
        assertNull(got[1].error)
    }

    @Test fun corruptReplyIsDroppedAndNextOneRead() {
        val bad = reply(0x82, bytes(0)).also { it[10] = 1 }
        val got = ReplyReader().feed(bad + reply(0x82, bytes(14)))
        assertEquals(listOf(Reply.PASSWORD_NEEDED), got.map { it.error })
    }

    @Test fun storedProgramsAndPlayback() {
        val key = ByteArray(20) { it.toByte() }
        val long = (0 until 10).fold(ByteArray(0)) { a, i -> a + bytes(i) + key }
        val r = ReplyReader().feed(reply(0x83, bytes(0x35, 129, long.size) + long)).single()
        assertEquals((1..10).toSet(), r.storedKeys!!.keys)
        assertArrayEquals(key, r.storedKeys!![10])
        val blank = bytes(0x35, 21, 7) + ByteArray(20)
        assertEquals(emptySet<Int>(), ReplyReader().feed(reply(0x83, blank)).single().storedKeys!!.keys)
        assertNull(ReplyReader().feed(reply(0x83, bytes(0x35, 4, 1, 2, 3, 4))).single().storedKeys)
        val p = ReplyReader().feed(reply(0x83, bytes(0x36, 4, 0, 1, 0, 4))).single().playback
        assertEquals(Playback(0, 1, listOf(1, 5)), p)
    }

    @Test fun `saved pictures play once or for so many seconds`() {
        fun has(c: List<Packets.Command>, b: ByteArray) = c.any { cmd -> cmd.payload.toList().windowed(b.size).any { it == b.toList() } }
        val f = Ystp.solid(64, 64, 0)
        assertTrue(has(Packets.store(3, 64, 64, f, null), bytes(0x1C, 6, 0, 0, 1, 0, 3, 0)))
        assertTrue(has(Packets.store(3, 64, 64, f, null, seconds = 10), bytes(0x1C, 6, 0, 1, 10, 0, 10, 0)))
    }

    @Test fun `hiding from scans as LOY PLAY sends it, and read back`() {
        assertEquals(bytes(0x34, 2, 0, 15).toList(), Packets.hide(15).payload.toList())
        assertEquals(bytes(0x34, 1, 0).toList(), Packets.getHide().payload.toList())
        assertEquals(30, ReplyReader().feed(reply(0x83, bytes(0x34, 2, 0, 30))).single().hideAfter)
    }

    @Test fun `screen times as LOY sends them, and read back`() {
        assertTrue(Packets.screenTimes(7 * 60 + 30, 23 * 60).payload.toList().windowed(8).any { it == bytes(0x04, 6, 1, 0x7F, 7, 30, 23, 0).toList() })
        val r = ReplyReader().feed(reply(0x83, bytes(0x04, 6, 1, 0x7F, 7, 30, 23, 0))).single()
        assertEquals((7 * 60 + 30) to (23 * 60), r.screenTimes)
        assertEquals(null, r.power)
        assertEquals(null, ReplyReader().feed(reply(0x83, bytes(0x04, 2, 0, 1))).single().screenTimes)
    }

    @Test fun `a solid picture fits in one packet`() {
        val f = Ystp.solid(64, 64, 0x112233)
        assertEquals(21 + 512, f.size)
        assertArrayEquals(bytes(1, 0x11, 0x22, 0x33, 0, 0, 0), f.copyOfRange(14, 21))
        assertEquals(4, Packets.preview(64, 64, f, Packets.OTHER_PREVIEW_ID).size)
    }

    /** Made by LOY PLAY's own encoder: Tetris, Snake, start and left. */
    @Test fun gamesMatchTheVendorApp() {
        assertEquals("aa55ffff09000100c1023001807b04", hex(Packets.game(0).frame(1)))
        assertEquals("aa55ffff09000100c1023001817c04", hex(Packets.game(1).frame(1)))
        assertEquals("aa55ffff09000100c1023001736e04", hex(Packets.gameKey(GameKey.START).frame(1)))
        assertEquals("aa55ffff09000100c1023001252004", hex(Packets.gameKey(GameKey.LEFT).frame(1)))
        assertEquals("aa55ffff09000100c1023001656004", hex(Packets.gameKey(GameKey.EXIT).frame(1)))
        assertEquals("aa55ffff09000100c1023001645f04", hex(Packets.gameKey(GameKey.TURN).frame(1)))
    }
}
