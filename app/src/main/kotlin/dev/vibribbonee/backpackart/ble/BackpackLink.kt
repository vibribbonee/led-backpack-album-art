package dev.vibribbonee.backpackart.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.util.Log
import dev.vibribbonee.backpackart.protocol.Packets
import dev.vibribbonee.backpackart.protocol.Playback
import dev.vibribbonee.backpackart.protocol.Reply
import dev.vibribbonee.backpackart.protocol.ReplyReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID

sealed interface LinkState {
    data object Off : LinkState
    data object BluetoothOff : LinkState
    data object Searching : LinkState
    data object PasswordNeeded : LinkState
    data object PasswordWrong : LinkState
    /** An LED panel of a [type] nobody has described yet. */
    data class Unknown(val type: Int) : LinkState
    data class Ready(val width: Int, val height: Int, val brightness: Int, val canHavePassword: Boolean, val on: Boolean = true, /** Quarter turns, or null when it cannot. */ val rotation: Int? = null, /** What it says about itself after hello: version and options, without its id. */ val about: List<String> = emptyList(), /** At power-on: 0 off, 1 on, 2 as last time, with remote-when-off; null when it cannot. */ val powerOn: Pair<Int, Boolean>? = null, /** On by itself between these, in minutes after midnight; null when not set. */ val screenTimes: Pair<Int, Int>? = null, /** Minutes after switching on before it hides from scans, 0 never; null when it cannot. */ val hideAfter: Int? = null) : LinkState {
        /** Has an input for a vehicle's turn and brake signals, which plays programs [Packets.SIGNALS]. */
        val carSignals get() = "car_linkage" in about
        /** Pairs with a remote whose keys play programs. */
        val remote get() = "remote" in about
        /** Has a clock of its own. */
        val clock get() = about.any { it.startsWith("CLOCK:") }
        /** Has voice programs. */
        val voice get() = about.firstOrNull()?.contains("VOICE") == true
    }
}

class BackpackException(message: String, val code: Int? = null) : IOException(message)

/** Keeps one backpack connected and sends it commands. [run] owns the connection; cancel it to hang up. */
@SuppressLint("MissingPermission") // the service only starts this once Nearby devices is granted
class BackpackLink(private val context: Context) {
    private val _state = MutableStateFlow<LinkState>(LinkState.Off)
    val state: StateFlow<LinkState> = _state

    private val lock = Mutex()
    private var session: Session? = null
    private var sno = 1

    /** Connects, and reconnects whenever the backpack comes back into range. Returns only on a password problem. */
    suspend fun run(address: String, password: String) {
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val device = adapter.getRemoteDevice(address)
        val retry = Reconnect()
        try {
            while (true) {
                if (!adapter.isEnabled) { _state.value = LinkState.BluetoothOff; retry.reset(); delay(2000); continue }
                _state.value = LinkState.Searching
                val s = Session(context, device)
                try {
                    // A direct attempt is quick when the backpack is on. After a few, Android waits for it in the
                    // background, which costs next to no battery. See Reconnect.
                    s.open(background = retry.background)
                    session = s
                    _state.value = greet(password)
                    retry.connected()
                    s.closed.receive()
                    Log.i(TAG, "Connection lost")
                } catch (e: BackpackException) {
                    Log.i(TAG, "Connect failed: ${e.message}")
                    if (e.code == Reply.PASSWORD_NEEDED || e.code == Reply.WRONG_PASSWORD) {
                        _state.value = if (e.code == Reply.PASSWORD_NEEDED) LinkState.PasswordNeeded else LinkState.PasswordWrong
                        return
                    }
                    retry.failed()
                } finally {
                    session = null
                    s.close()
                }
                _state.value = LinkState.Searching
                delay(retry.pauseMs)
            }
        } catch (e: CancellationException) {
            _state.value = LinkState.Off
            throw e
        }
    }

    private suspend fun greet(password: String): LinkState.Ready {
        val r = request(Packets.hello(password))
        val info = r.info ?: throw BackpackException("No device info")
        session?.fast = info.any { it.startsWith("HS") }
        session?.window = inFlight(info)
        val (w, h) = r.size ?: throw BackpackException("No panel size")
        return LinkState.Ready(w, h, r.brightness ?: 8, "pwd" in info, r.power ?: true, try { request(Packets.getRotation()).rotation } catch (e: BackpackException) { if (e.code == null) throw e; null }, info.drop(1).filter { it.isNotBlank() },
            if ("power" !in info) null else try { request(Packets.getPowerOn()).powerOn } catch (e: BackpackException) { if (e.code == null) throw e; null },
            r.screenTimes,
            try { request(Packets.getHide()).hideAfter } catch (e: BackpackException) { if (e.code == null) throw e; null })
    }

    suspend fun setBrightness(level: Int) {
        request(Packets.brightness(level))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(brightness = level) }
    }

    suspend fun setPower(on: Boolean) {
        request(Packets.power(on))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(on = on, screenTimes = null) }
    }

    /** On by itself between two times each day, or, with null, simply on. */
    suspend fun setScreenTimes(between: Pair<Int, Int>?) {
        request(if (between == null) Packets.power(true) else Packets.screenTimes(between.first, between.second))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(on = true, screenTimes = between) }
    }

    suspend fun setPowerOn(state: Int) {
        val remote = (_state.value as? LinkState.Ready)?.powerOn?.second ?: false
        request(Packets.setPowerOn(state, remote))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(powerOn = state to remote) }
    }

    suspend fun hideAfter(minutes: Int) {
        request(Packets.hide(minutes))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(hideAfter = minutes) }
    }

    suspend fun rotate(quarters: Int) {
        request(Packets.rotate(quarters))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(rotation = quarters) }
    }

    suspend fun playback(): Playback? = request(Packets.getPlayback()).playback

    suspend fun rssi(): Int? = session?.rssi()
    suspend fun storedKeys(): Map<Int, ByteArray> = (1..Packets.PROGRAMS).chunked(10).flatMap { ids ->
        // In small groups: asked for all 60 at once, a backpack dropped the connection.
        request(Packets.getStoredKeys(ids)).storedKeys?.toList()
            ?: throw BackpackException("The backpack did not say which programs are used")
    }.toMap()

    suspend fun request(command: Packets.Command): Reply = lock.withLock { exchange(command) }

    /**
     * Sends a whole picture. Cancelling is safe at any point: the next upload starts by clearing the same slot.
     */
    suspend fun send(commands: List<Packets.Command>, onProgress: (Float) -> Unit = {}) = lock.withLock {
        val s = session ?: throw BackpackException("Not connected")
        s.highSpeed(true)
        try {
            if (s.fast && commands.size > 4) sendWindowed(s, commands, onProgress)
            else commands.forEachIndexed { i, c -> exchange(c); onProgress((i + 1f) / commands.size) }
        } finally {
            s.highSpeed(false)
        }
    }

    private suspend fun exchange(command: Packets.Command): Reply {
        val s = session ?: throw BackpackException("Not connected")
        val n = nextSno()
        val packet = command.frame(n)
        repeat(3) {
            s.write(packet)
            val reply = withTimeoutOrNull(4000) {
                var r: Reply
                do r = s.receive() while (r.sno != n || r.unsolicited)
                r
            }
            if (reply != null) return reply.also(::check)
        }
        throw BackpackException("The backpack did not answer")
    }

    /**
     * Several packets in flight at once. The first goes alone, as it clears the slot the others fill, and so do
     * those after the picture: resent data may still be on its way, and "show it" must not overtake that.
     */
    private suspend fun sendWindowed(s: Session, commands: List<Packets.Command>, onProgress: (Float) -> Unit) {
        exchange(commands.first())
        val rest = commands.drop(1).takeWhile { it.isPicture }
        val first = sno
        repeat(rest.size) { nextSno() }
        val done = BooleanArray(rest.size)
        val sentAt = LongArray(rest.size)
        var left = rest.size
        var lastReply = now()
        fun take(r: Reply) {
            val i = (r.sno - first) and 0xFFFF
            if (r.unsolicited || i >= rest.size) return
            check(r)
            lastReply = now()
            if (!done[i]) { done[i] = true; left--; onProgress(1f - left.toFloat() / rest.size) }
        }
        while (left > 0) {
            while (true) take(s.poll() ?: break)
            val t = now()
            if (t - lastReply > 10_000) throw BackpackException("The backpack stopped answering")
            val flying = rest.indices.count { !done[it] && sentAt[it] != 0L && t - sentAt[it] < RESEND_MS }
            val next = if (flying >= s.window) -1 else rest.indices.firstOrNull { !done[it] && (sentAt[it] == 0L || t - sentAt[it] >= RESEND_MS) } ?: -1
            if (next >= 0) {
                s.write(rest[next].frame((first + next) and 0xFFFF))
                sentAt[next] = now()
            } else if (left > 0) {
                delay(8) // not receive() with a timeout: that can swallow a reply arriving just as it expires
            }
        }
        commands.drop(1 + rest.size).forEach { exchange(it) }
    }

    /**
     * Live drawing: the packets go out back to back and the answers are counted after, as waiting for each would
     * halve the frame rate. False when an answer is missing, so the caller can draw everything again.
     */
    suspend fun burst(commands: List<Packets.Command>): Boolean = lock.withLock {
        if (commands.isEmpty()) return@withLock true
        val s = session ?: throw BackpackException("Not connected")
        s.highSpeed(true)
        try {
            val first = sno
            repeat(commands.size) { nextSno() }
            // No more in flight than the backpack says it can hold: a flood of packets is what made it drop
            // the link under heavy sending (live games with many colours).
            var sent = 0
            var answered = 0
            withTimeoutOrNull(BURST_MS + PER_PACKET_MS * commands.size) {
                while (answered < commands.size) {
                    while (sent < commands.size && sent - answered < s.window) { s.write(commands[sent].frame((first + sent) and 0xFFFF)); sent++ }
                    val r = s.receive()
                    if (!r.unsolicited && ((r.sno - first) and 0xFFFF) < sent) answered++
                }
            }
            answered == commands.size
        } finally {
            s.highSpeed(false)
        }
    }

    private fun check(r: Reply) {
        if (r.error != null && r.error != Reply.HARMLESS) throw BackpackException("The backpack refused a command (${r.error})", r.error)
    }

    private fun nextSno(): Int { val n = sno; sno = (sno + 1) and 0xFFFF; return n }
    private fun now() = android.os.SystemClock.elapsedRealtime()

    private class Session(context: Context, device: BluetoothDevice) : GattSession(context, device, WRITE, NOTIFY, TAG) {
        var fast = false
        /** Packets it can take before answering: its `HS:n`, else one at a time. */
        var window = 1
        private val replies = Channel<Reply>(Channel.UNLIMITED)
        private val reader = ReplyReader()

        suspend fun receive(): Reply = replies.receiveCatching().getOrNull() ?: throw BackpackException("Connection lost")
        fun poll(): Reply? = replies.tryReceive().also { if (it.isClosed) throw BackpackException("Connection lost") }.getOrNull()

        override fun incoming(value: ByteArray) { reader.feed(value).forEach { replies.trySend(it) } }
        override fun ended() { replies.close() }
    }

    private companion object {
        /** `adb shell setprop log.tag.BackpackLink DEBUG` logs every packet. */
        const val TAG = "BackpackLink"
        /** The most in flight even when a backpack says it takes more. */
        const val WINDOW = 5
        const val BURST_MS = 1500L
        const val PER_PACKET_MS = 40L
        const val RESEND_MS = 3000L
        val NOTIFY: UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
        val WRITE: UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")
    }
}

/** How many packets the backpack takes before it must answer: `HS:n` in its hello, at most [WINDOW]-ish 5; 1 without. */
internal fun inFlight(info: List<String>): Int =
    info.firstNotNullOfOrNull { o -> o.trim().takeIf { it.startsWith("HS") }?.substringAfter(':', "")?.toIntOrNull() ?: if (o.trim() == "HS") 2 else null }
        ?.coerceIn(1, 5) ?: 1
