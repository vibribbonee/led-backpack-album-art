package dev.vibribbonee.backpackart.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** One connection to a display that takes writes on one characteristic and answers on another. */
@SuppressLint("MissingPermission") // the service only starts this once Nearby devices is granted
internal abstract class GattSession(
    private val context: Context,
    private val device: BluetoothDevice,
    private val write: UUID,
    private val notify: UUID,
    private val tag: String,
) : BluetoothGattCallback() {
    /** Called with every answer, on a Bluetooth thread. */
    protected abstract fun incoming(value: ByteArray)
    protected abstract fun ended()

    val closed = Channel<Unit>(Channel.CONFLATED)
    private val events = Channel<Int>(Channel.UNLIMITED)
    private val written = Channel<Int>(Channel.UNLIMITED)
    private val writeLock = Mutex()
    private var gatt: BluetoothGatt? = null
    private var out: BluetoothGattCharacteristic? = null
    private var chunk = 20
    private val rssiReads = Channel<Int>(Channel.CONFLATED)

    /** How strong the backpack's signal is here, in dBm: about -40 right next to it, -90 far off. Null when busy. */
    suspend fun rssi(): Int? {
        val g = gatt ?: return null
        while (rssiReads.tryReceive().isSuccess) Unit
        if (!g.readRemoteRssi()) return null
        return withTimeoutOrNull(1000) { rssiReads.receive() }
    }

    suspend fun open(background: Boolean) {
        val g = device.connectGatt(context, background, this, BluetoothDevice.TRANSPORT_LE)
            ?: throw BackpackException("Bluetooth is off")
        gatt = g
        step("connect", if (background) Reconnect.BACKGROUND_MS else 12_000) { true }
        step("mtu", 5000) { g.requestMtu(517) }
        val service = findService(g)
        out = service.getCharacteristic(write)
        val answers = service.getCharacteristic(notify)
        if (answers == null) throw BackpackException("Not a supported display")
        g.setCharacteristicNotification(answers, true)
        answers.getDescriptor(CCCD)?.let { d -> step("notify", 5000) { writeDescriptor(g, d) } }
    }

    /** Right after a reconnect Android can report an empty list while the display is still settling. */
    private suspend fun findService(g: BluetoothGatt): BluetoothGattService {
        repeat(5) { attempt ->
            delay(if (attempt == 0) 500 else 1500)
            step("services", 10_000) { g.discoverServices() }
            g.services.firstOrNull { it.getCharacteristic(write) != null }?.let { return it }
            Log.i(tag, "Services so far: ${g.services.map { it.uuid.toString().take(8) }}")
        }
        throw BackpackException("Not a supported display")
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

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var high = false
    private val relax = Runnable {
        high = false
        gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
    }

    /**
     * Short connection intervals while sending. Each change is a negotiation that slows the link for a moment, so
     * it stays fast for a few seconds after a send: pictures sent one after another (drawing, a clock) all benefit.
     */
    fun highSpeed(on: Boolean) {
        handler.removeCallbacks(relax)
        if (!on) { handler.postDelayed(relax, LINGER_MS); return }
        if (!high) { high = true; gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
    }

    suspend fun write(packet: ByteArray) = writeLock.withLock {
        if (Log.isLoggable(tag, Log.DEBUG)) Log.d(tag, "> " + packet.take(60).joinToString("") { "%02x".format(it) } + " (${packet.size})")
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

    fun close() {
        handler.removeCallbacks(relax); high = false
        gatt?.disconnect(); gatt?.close(); gatt = null
        lost()
    }

    private fun lost() { ended(); events.trySend(-1); written.trySend(-1); closed.trySend(Unit) }

    override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
        if (newState == BluetoothProfile.STATE_CONNECTED) events.trySend(status)
        else { Log.i(tag, "Disconnected, reason $status"); lost() }
    }
    override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
        // 509 is the largest piece the firmware takes, whatever the connection allows.
        if (status == BluetoothGatt.GATT_SUCCESS) chunk = minOf(mtu - 3, 509)
        events.trySend(status)
    }
    override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { events.trySend(status) }
    override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) { if (status == BluetoothGatt.GATT_SUCCESS) rssiReads.trySend(rssi) }
    override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { events.trySend(status) }
    override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { written.trySend(status) }
    override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = received(value)
    @Deprecated("Called on Android 12 only")
    @Suppress("DEPRECATION")
    override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) = received(c.value)
    private fun received(value: ByteArray) {
        if (Log.isLoggable(tag, Log.DEBUG)) Log.d(tag, "< " + value.joinToString("") { "%02x".format(it) })
        incoming(value)
    }

    private companion object {
        const val LINGER_MS = 5000L
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }
}
