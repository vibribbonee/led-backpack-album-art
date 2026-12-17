package dev.vibribbonee.backpackart.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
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
    data class Ready(val width: Int, val height: Int, val brightness: Int, val canHavePassword: Boolean, val on: Boolean = true, /** Quarter turns, or null when it cannot. */ val rotation: Int? = null) : LinkState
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
        var direct = true
        try {
            while (true) {
                if (!adapter.isEnabled) { _state.value = LinkState.BluetoothOff; direct = true; delay(2000); continue }
                _state.value = LinkState.Searching
                val s = Session(device)
                try {
                    // A direct attempt is quick when the backpack is on. After that Android waits for it in the
                    // background, which costs next to no battery.
                    s.open(background = !direct)
                    session = s
                    _state.value = greet(password)
                    direct = true
                    s.closed.receive()
                    Log.i(TAG, "Connection lost")
                } catch (e: BackpackException) {
                    Log.i(TAG, "Connect failed: ${e.message}")
                    if (e.code == Reply.PASSWORD_NEEDED || e.code == Reply.WRONG_PASSWORD) {
                        _state.value = if (e.code == Reply.PASSWORD_NEEDED) LinkState.PasswordNeeded else LinkState.PasswordWrong
                        return
                    }
                    direct = !direct
                } finally {
                    session = null
                    s.close()
                }
                _state.value = LinkState.Searching
                delay(3000)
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
        val (w, h) = r.size ?: throw BackpackException("No panel size")
        return LinkState.Ready(w, h, r.brightness ?: 8, "pwd" in info, r.power ?: true, try { request(Packets.getRotation()).rotation } catch (e: BackpackException) { if (e.code == null) throw e; null })
    }

    suspend fun setBrightness(level: Int) {
        request(Packets.brightness(level))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(brightness = level) }
    }

    suspend fun setPower(on: Boolean) {
        request(Packets.power(on))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(on = on) }
    }

    suspend fun rotate(quarters: Int) {
        request(Packets.rotate(quarters))
        (_state.value as? LinkState.Ready)?.let { _state.value = it.copy(rotation = quarters) }
    }

    suspend fun playback(): Playback? = request(Packets.getPlayback()).playback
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
            val next = if (flying >= WINDOW) -1 else rest.indices.firstOrNull { !done[it] && (sentAt[it] == 0L || t - sentAt[it] >= RESEND_MS) } ?: -1
            if (next >= 0) {
                s.write(rest[next].frame((first + next) and 0xFFFF))
                sentAt[next] = now()
            } else if (left > 0) {
                delay(8) // not receive() with a timeout: that can swallow a reply arriving just as it expires
            }
        }
        commands.drop(1 + rest.size).forEach { exchange(it) }
    }

    private fun check(r: Reply) {
        if (r.error != null && r.error != Reply.HARMLESS) throw BackpackException("The backpack refused a command (${r.error})", r.error)
    }

    private fun nextSno(): Int { val n = sno; sno = (sno + 1) and 0xFFFF; return n }
    private fun now() = android.os.SystemClock.elapsedRealtime()

    private inner class Session(private val device: BluetoothDevice) : BluetoothGattCallback() {
        val closed = Channel<Unit>(Channel.CONFLATED)
        var fast = false
        private val events = Channel<Int>(Channel.UNLIMITED)
        private val written = Channel<Int>(Channel.UNLIMITED)
        private val replies = Channel<Reply>(Channel.UNLIMITED)
        private val reader = ReplyReader()
        private val writeLock = Mutex()
        private var gatt: BluetoothGatt? = null
        private var out: BluetoothGattCharacteristic? = null
        private var chunk = 20

        suspend fun open(background: Boolean) {
            val g = device.connectGatt(context, background, this, BluetoothDevice.TRANSPORT_LE)
                ?: throw BackpackException("Bluetooth is off")
            gatt = g
            if (background) step("connect", null) { true } else step("connect", 12_000) { true }
            step("mtu", 5000) { g.requestMtu(517) }
            val service = findService(g)
            out = service.getCharacteristic(WRITE)
            val notify = service.getCharacteristic(NOTIFY)
            if (out == null || notify == null) throw BackpackException("Not a supported backpack")
            g.setCharacteristicNotification(notify, true)
            notify.getDescriptor(CCCD)?.let { d -> step("notify", 5000) { writeDescriptor(g, d) } }
        }

        /** Right after a reconnect Android can report an empty list while the backpack is still settling. */
        private suspend fun findService(g: BluetoothGatt): BluetoothGattService {
            repeat(5) { attempt ->
                delay(if (attempt == 0) 500 else 1500)
                step("services", 10_000) { g.discoverServices() }
                g.getService(SERVICE)?.let { return it }
                Log.i(TAG, "Services so far: ${g.services.map { it.uuid.toString().take(8) }}")
            }
            throw BackpackException("Not a supported backpack")
        }

        private suspend fun step(name: String, timeout: Long?, start: () -> Boolean) {
            if (!start()) throw BackpackException("Bluetooth refused: $name")
            val status = if (timeout == null) events.receive() else withTimeoutOrNull(timeout) { events.receive() }
            if (status != BluetoothGatt.GATT_SUCCESS) throw BackpackException("Bluetooth failed: $name ($status)")
        }

        @Suppress("DEPRECATION")
        private fun writeDescriptor(g: BluetoothGatt, d: BluetoothGattDescriptor): Boolean {
            val on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            return if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(d, on) == BluetoothStatusCodes.SUCCESS
            else { d.value = on; g.writeDescriptor(d) }
        }

        fun highSpeed(on: Boolean) {
            gatt?.requestConnectionPriority(
                if (on) BluetoothGatt.CONNECTION_PRIORITY_HIGH else BluetoothGatt.CONNECTION_PRIORITY_BALANCED,
            )
        }

        suspend fun write(packet: ByteArray) = writeLock.withLock {
            if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "> " + packet.take(60).joinToString("") { "%02x".format(it) } + " (${packet.size})")
            var at = 0
            while (at < packet.size) {
                val piece = packet.copyOfRange(at, minOf(packet.size, at + chunk))
                writeChunk(piece)
                at += piece.size
            }
        }

        @Suppress("DEPRECATION")
        private suspend fun writeChunk(piece: ByteArray) {
            val g = gatt ?: throw BackpackException("Not connected")
            val c = out ?: throw BackpackException("Not connected")
            val type = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            repeat(50) {
                while (written.tryReceive().isSuccess) Unit
                val ok = if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, piece, type) == BluetoothStatusCodes.SUCCESS
                else { c.writeType = type; c.value = piece; g.writeCharacteristic(c) }
                if (ok) {
                    val status = withTimeoutOrNull(5000) { written.receive() }
                    if (status != BluetoothGatt.GATT_SUCCESS) throw BackpackException("Write failed ($status)")
                    return
                }
                delay(20) // busy with the previous write
            }
            throw BackpackException("Bluetooth stayed busy")
        }

        suspend fun receive(): Reply = replies.receiveCatching().getOrNull() ?: throw BackpackException("Connection lost")
        fun poll(): Reply? = replies.tryReceive().also { if (it.isClosed) throw BackpackException("Connection lost") }.getOrNull()

        fun close() {
            gatt?.disconnect(); gatt?.close(); gatt = null
            lost()
        }

        private fun lost() { replies.close(); events.trySend(-1); written.trySend(-1); closed.trySend(Unit) }

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) events.trySend(status)
            else { Log.i(TAG, "Disconnected, reason $status"); lost() }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            // 509 is the largest piece the firmware takes, whatever the connection allows.
            if (status == BluetoothGatt.GATT_SUCCESS) chunk = minOf(mtu - 3, 509)
            events.trySend(status)
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { events.trySend(status) }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { events.trySend(status) }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { written.trySend(status) }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = incoming(value)
        @Deprecated("Called on Android 12 only")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) = incoming(c.value)
        private fun incoming(value: ByteArray) {
            if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "< " + value.joinToString("") { "%02x".format(it) })
            reader.feed(value).forEach { replies.trySend(it) }
        }
    }

    private companion object {
        /** `adb shell setprop log.tag.BackpackLink DEBUG` logs every packet. */
        const val TAG = "BackpackLink"
        const val WINDOW = 5
        const val RESEND_MS = 3000L
        val SERVICE: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        val NOTIFY: UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
        val WRITE: UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
