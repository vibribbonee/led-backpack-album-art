package dev.vibribbonee.backpackart.protocol

import java.io.ByteArrayOutputStream

/**
 * Builds the packets the backpack understands. See docs/PROTOCOL.md for the layout.
 * Everything here is plain Kotlin and is checked byte for byte in PacketsTest.
 */
object Packets {
    const val CHUNK = 960
    /** The most a 64x64 backpack took for a picture it does not store. One packet more was refused with code 10. */
    const val MAX_PREVIEW = 20 * CHUNK
    /** Program slot the firmware treats as a preview: shown at once, not kept in storage. */
    const val PREVIEW_ID = 128 - 1
    /** A second one. Sending starts by clearing its slot, so the next picture goes in the slot that is not on show. */
    const val OTHER_PREVIEW_ID = 128 - 2

    /** Programs the vendor app offers, numbered from 1. */
    const val PROGRAMS = 60
    /** Programs a car-signal input switches to: turn left, turn right, brake, hazard, reverse (read from LOY SPACE). */
    val SIGNALS = 67..71

    private const val TYPE_SET = 0x02
    private const val TYPE_GET = 0x03

    fun frame(sno: Int, type: Int, payload: ByteArray): ByteArray {
        val out = ByteArray(payload.size + 12)
        out[0] = 0xAA.toByte(); out[1] = 0x55
        out[2] = 0xFF.toByte(); out[3] = 0xFF.toByte()
        out.putLe16(4, payload.size + 6)
        out.putLe16(6, sno)
        out[8] = 0xC1.toByte(); out[9] = type.toByte()
        payload.copyInto(out, 10)
        var sum = 0
        for (i in 0 until out.size - 2) sum += out[i].toInt() and 0xFF
        out.putLe16(out.size - 2, sum)
        return out
    }

    /** A command before it gets its sequence number. */
    class Command(private val type: Int, internal val payload: ByteArray) {
        fun frame(sno: Int) = frame(sno, type, payload)
        /** Part of a picture: may arrive in any order, between the command that clears and the one that shows. */
        val isPicture get() = payload[0] == 0x09.toByte()
    }

    /** For experiments from the debug build only. */
    internal fun raw(type: Int, payload: ByteArray) = Command(type, payload)

    private fun set(vararg b: Int) = Command(TYPE_SET, bytes(*b))
    private fun get(vararg b: Int) = Command(TYPE_GET, bytes(*b))

    /** Device info, panel size, power and brightness. Also how a connection proves it knows the password. */
    fun hello(password: String): Command {
        val key = password.toByteArray(Charsets.US_ASCII)
        return Command(TYPE_GET, bytes(0x0A, key.size) + key + bytes(0x1B, 0, 0x04, 0, 0x06, 0))
    }

    fun getPlayback() = get(0x36, 0)
    /** Without the list of numbers the backpack only answers with a timestamp. */
    fun getStoredKeys(ids: List<Int>) = Command(TYPE_GET, bytes(0x35, ids.size) + ids.map { (it - 1).toByte() }.toByteArray())

    /** @param raw mode and index exactly as reported by [getPlayback]; [ids] are 1-based program numbers. */
    fun play(mode: Int, index: Int, ids: List<Int>) =
        Command(TYPE_SET, bytes(0x36) + length(ids.size + 2) + bytes(mode, index) + ids.map { (it - 1).toByte() }.toByteArray())

    fun brightness(level: Int) = set(0x06, 2, 0, level.coerceIn(1, 15))
    /** Screen on or off for good; this also ends any [screenTimes]. */
    fun power(on: Boolean) = set(0x04, 2, 0, if (on) 1 else 0)
    /** The screen on from [from] to [to] each day, in minutes after midnight, off the rest; read from LOY's encoder. */
    fun screenTimes(from: Int, to: Int) = set(0x04, 6, 1, 0x7F, from / 60 % 24, from % 60, to / 60 % 24, to % 60)
    fun getRotation() = get(0x2F, 0)
    /** What the screen does at power-on, and whether a remote works while it is off. Only when hello lists `power`. */
    fun getPowerOn() = get(0x04, 1, 0x80)
    /** @param state 0 off, 1 on, 2 as it was last time */
    fun setPowerOn(state: Int, remoteWhenOff: Boolean) = set(0x04, 3, 0x80, state.coerceIn(0, 2), if (remoteWhenOff) 1 else 0)
    /** Minutes after switching on before it stops showing up in Bluetooth scans; 0 never. Read from LOY PLAY. */
    fun getHide() = get(0x34, 1, 0)
    fun hide(minutes: Int) = set(0x34, 2, 0, minutes.coerceIn(0, 255))
    /** @param quarters quarter turns, 0 to 3 */
    fun rotate(quarters: Int) = set(0x2F, 1, quarters.mod(4))
    /** Runs on the backpack, at most 99:59:59. */
    fun countdown(seconds: Int) = seconds.coerceIn(0, 359_999).let { set(0x33, 5, 1, 0, it / 3600, it / 60 % 60, it % 60) }
    fun stopwatch() = set(0x33, 2, 2, 0)
    /** Switches to one of the games the backpack runs itself. Read from LOY PLAY: 0 is Tetris, 1 Snake. */
    fun game(id: Int) = set(0x30, 1, 0x80 or id)
    /** Live drawing, where the phone draws and the backpack only shows. Seen on hardware. */
    fun liveDrawing() = game(0x10)
    /** Paints one colour over a box, x1 and y1 included. */
    fun liveFill(rgb: Int, x0: Int, y0: Int, x1: Int, y1: Int) =
        Command(TYPE_SET, bytes(0x32, 13, 1) + colour(rgb) + bytes(0) + le16(x0) + le16(y0) + le16(x1) + le16(y1)) // 0: a solid box
    /**
     * Paints one colour where [mask] has a 1. The mask goes row by row, highest bit first, each row starting a new byte.
     */
    fun liveMask(rgb: Int, x0: Int, y0: Int, x1: Int, y1: Int, mask: ByteArray): Command {
        val body = bytes(0) + colour(rgb) + le16(x0) + le16(y0) + le16(x1) + le16(y1) + mask
        return Command(TYPE_SET, bytes(0x32) + length(body.size) + body)
    }
    private fun colour(rgb: Int) = bytes(rgb shr 16 and 0xFF, rgb shr 8 and 0xFF, rgb and 0xFF)
    /** A button of the game on show. */
    fun gameKey(key: GameKey) = set(0x30, 1, key.code)
    fun setPassword(password: String): Command {
        require(password.length == 6 && password.all { it in '0'..'9' }) { "The backpack takes a 6-digit password" }
        return Command(TYPE_SET, bytes(0x37, 1 + password.length, 1) + password.toByteArray(Charsets.US_ASCII))
    }
    fun removePassword() = set(0x37, 1, 2)
    fun deleteStored(id: Int) = set(0x08, 2, 0, id - 1)

    /** Shows [image] (a GIF file or [Ystp] picture) straight away without writing it to storage. */
    /** @param hold seconds it stays before the backpack goes back to its own; [LONGEST] is about 9 hours. */
    fun preview(width: Int, height: Int, image: ByteArray, id: Int = PREVIEW_ID, hold: Int = LONGEST) = program(
        id = id, stored = false, width = width, height = height, image = image, key = null, hold = hold,
    )

    /**
     * Saves [image] in the backpack as program [id] (1-based) and plays it. [key] lets us recognise it later.
     * @param stay show it for as long as possible, like a preview.
     */
    fun store(id: Int, width: Int, height: Int, image: ByteArray, key: ByteArray?, stay: Boolean = false, seconds: Int = 0, hold: Int = LONGEST) = program(
        id = id - 1, stored = true, width = width, height = height, image = image, key = key, stay = stay, seconds = seconds, hold = hold,
    )

    /** Plays stored program [id] (1-based) for [hold] seconds, or until something else is shown. */
    fun showStored(id: Int, hold: Int = LONGEST) = Command(TYPE_SET, showLong(id - 1, hold))

    /** Shows slot [rawId] (0-based, as [PREVIEW_ID]) for another [hold] seconds: what keeps a picture up while the phone is there. */
    fun keepShowing(rawId: Int, hold: Int) = Command(TYPE_SET, showLong(rawId, hold))

    const val MIN_PLAY_SECONDS = 3

    /** 32767 is the longest time there is. */
    const val LONGEST = 0x7FFF

    private fun showLong(id: Int, hold: Int = LONGEST) = bytes(0x18, 6, 2, id, 0, 1) + le16(hold.coerceIn(1, LONGEST))

    private fun program(
        id: Int, stored: Boolean, width: Int, height: Int, image: ByteArray, key: ByteArray?, stay: Boolean = true, seconds: Int = 0, hold: Int = LONGEST,
    ): List<Command> {
        val save = if (stored) 1 else 0
        // 0x1C: background, then 0 = play so many times, 1 = play for so many seconds (LOY's least is 3), 2 = until told.
        val playMode = when {
            !stored -> bytes(0x1C, 4, 0, 2, 3, 0)
            seconds >= MIN_PLAY_SECONDS -> bytes(0x1C, 6, 0, 1) + le16(seconds) + le16(seconds)
            else -> bytes(0x1C, 6, 0, 0, 1, 0, 3, 0)
        }
        val header = bytes(0x08, 2, 0, id, 0x09, 1, save, 0x0C, 1, id) + playMode +
            bytes(0x0D, 1, 0, 0x1D, 9) + le16(0) + le16(0) + le16(width) + le16(height) + bytes(0)
        val target = bytes(0x09, 1, save, 0x0C, 1, id, 0x0D, 1, 0, 0x0E, 1, 0)
        val seconds = if (isGif(image)) 3 else 0
        val item = target + bytes(0x14, 3, 1, 13, seconds, 0x11, 4, 0, 1, 0, 0x0A)

        val parts = ArrayList<ByteArray>()
        parts += header
        parts += item
        val count = (image.size + CHUNK - 1) / CHUNK
        for (i in 0 until count) {
            val chunk = image.copyOfRange(i * CHUNK, minOf(image.size, (i + 1) * CHUNK))
            parts += target + bytes(0x12, 7) + le16(count) + le16(i) + le16(CHUNK) +
                bytes(0, 0x13) + length(chunk.size) + chunk
        }
        // Without a time the backpack may go back to its saved programs by itself.
        parts += if (stay) showLong(id, hold) else bytes(0x18, 4, 2, id, 0, 0xFF)
        if (key != null) {
            require(key.size == 20)
            parts += bytes(0x35, 25, id) + key + bytes(0, 0, 0, 0)
        }
        return parts.map { Command(TYPE_SET, it) }
    }

    fun isGif(b: ByteArray) =
        b.size > 3 && b[0] == 'G'.code.toByte() && b[1] == 'I'.code.toByte() && b[2] == 'F'.code.toByte()

    private fun length(n: Int) = when {
        n < 128 -> bytes(n)
        n < 256 -> bytes(129, n)
        else -> bytes(130) + le16(n)
    }
}

/** The vendor's uncompressed picture format, used for still covers because it keeps full colour. */
object Ystp {
    /** One colour, as a 1-bit picture with a palette: small enough for a single packet. */
    fun solid(width: Int, height: Int, rgb: Int): ByteArray =
        "YSTP01".toByteArray(Charsets.US_ASCII) + le16(width) + le16(height) + le16(1) + le16(width) +
            bytes(1, rgb shr 16, rgb shr 8, rgb, 0, 0, 0) + ByteArray((width + 7) / 8 * height)

    /** @param argb row by row from the top left. */
    fun still(width: Int, height: Int, argb: IntArray): ByteArray {
        val out = ByteArrayOutputStream(15 + width * height * 3)
        out.write("YSTP01".toByteArray(Charsets.US_ASCII))
        out.write(le16(width)); out.write(le16(height)); out.write(le16(1)); out.write(le16(width))
        out.write(24)
        for (p in argb) { out.write(p shr 16); out.write(p shr 8); out.write(p) }
        return out.toByteArray()
    }
}

internal fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
internal fun le16(v: Int) = bytes(v, v shr 8)
internal fun ByteArray.putLe16(at: Int, v: Int) { this[at] = v.toByte(); this[at + 1] = (v shr 8).toByte() }
internal fun ByteArray.u8(at: Int) = this[at].toInt() and 0xFF
internal fun ByteArray.le16At(at: Int) = u8(at) or (u8(at + 1) shl 8)

/** The game buttons, as LOY PLAY sends them: JavaScript key codes, and letters for the rest. [TURN] is its round button, "done". */
enum class GameKey(val code: Int) { START(0x73), PAUSE(0x70), UP(0x26), DOWN(0x28), LEFT(0x25), RIGHT(0x27), TURN(0x64), EXIT(0x65) }
