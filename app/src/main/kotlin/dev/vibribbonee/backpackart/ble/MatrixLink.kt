package dev.vibribbonee.backpackart.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.util.Log
import dev.vibribbonee.backpackart.Matrix
import dev.vibribbonee.backpackart.protocol.MatrixPackets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import java.util.UUID

/** Keeps one LED panel connected. [run] owns the connection; cancel it to hang up. */
@SuppressLint("MissingPermission") // the service only starts this once Nearby devices is granted
class MatrixLink(private val context: Context) : Matrix {
    private val _state = MutableStateFlow<LinkState>(LinkState.Off)
    val state: StateFlow<LinkState> = _state
    private val lock = Mutex()
    private var session: Session? = null

    /** Connects, and reconnects whenever the panel comes back into range. Returns only when that is no use. */
    suspend fun run(address: String) {
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val device = adapter.getRemoteDevice(address)
        val retry = Reconnect()
        try {
            while (true) {
                if (!adapter.isEnabled) { _state.value = LinkState.BluetoothOff; retry.reset(); delay(2000); continue }
                _state.value = LinkState.Searching
                val s = Session(context, device)
                try {
                    s.open(background = retry.background) // the same trade as in BackpackLink
                    session = s
                    val state = greet()
                    _state.value = state
                    if (state !is LinkState.Ready) return
                    retry.connected()
                    s.closed.receive()
                    Log.i(TAG, "Connection lost")
                } catch (e: BackpackException) {
                    Log.i(TAG, "Connect failed: ${e.message}")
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

    private suspend fun greet(): LinkState = exchange { s ->
        s.write(MatrixPackets.hello(LocalTime.now()))
        val answer = s.await { it.takeIf(MatrixPackets::isHello) }
        val (width, height) = MatrixPackets.size(answer) ?: return@exchange LinkState.Unknown(answer[4].toInt() and 255)
        LinkState.Ready(width, height, 0, canHavePassword = false)
    }

    /** Forget why [run] stopped. */
    fun reset() { _state.value = LinkState.Off }

    override suspend fun live(rgb: IntArray) = send(MatrixPackets.live(rgb)) { }
    override suspend fun store(gif: ByteArray, progress: (Float) -> Unit) = send(MatrixPackets.stored(gif), progress)
    override suspend fun drawing(on: Boolean) = exchange { it.write(MatrixPackets.drawing(on)) }
    override suspend fun power(on: Boolean) = exchange { it.write(MatrixPackets.power(on)) }
    override suspend fun ownProgram() = exchange { it.write(MatrixPackets.ownProgram()) }
    suspend fun brightness(percent: Int) = exchange { it.write(MatrixPackets.brightness(percent)) }

    private suspend fun send(blocks: List<ByteArray>, progress: (Float) -> Unit) = exchange { s ->
        s.highSpeed(true)
        try {
            blocks.forEachIndexed { i, block ->
                s.write(block)
                when (val status = s.await { MatrixPackets.status(it, block) }) {
                    1, 3 -> progress((i + 1f) / blocks.size)
                    else -> throw BackpackException(if (status == 2) "The panel has no space for this picture" else "The panel refused this picture", status)
                }
            }
        } finally { s.highSpeed(false) }
    }

    /** Runs to its end even when the next song arrives: the panel would take what follows for the rest of a half message. */
    private suspend fun <T> exchange(talk: suspend (Session) -> T): T = withContext(NonCancellable) {
        lock.withLock { talk((session ?: throw BackpackException("Not connected")).also { it.forget() }) }
    }

    private class Session(context: Context, device: BluetoothDevice) : GattSession(context, device, WRITE, NOTIFY, TAG) {
        private val answers = Channel<ByteArray>(Channel.UNLIMITED)
        override fun incoming(value: ByteArray) { answers.trySend(value) }
        override fun ended() { answers.close() }

        fun forget() { while (answers.tryReceive().isSuccess) Unit }
        suspend fun <T : Any> await(read: (ByteArray) -> T?): T = withTimeoutOrNull(8000) {
            while (true) read(answers.receiveCatching().getOrNull() ?: throw BackpackException("Connection lost"))?.let { return@withTimeoutOrNull it }
            @Suppress("UNREACHABLE_CODE") null
        } ?: throw BackpackException("The panel did not answer")
    }

    private companion object {
        const val TAG = "MatrixLink"
        val WRITE: UUID = UUID.fromString("0000fa02-0000-1000-8000-00805f9b34fb")
        val NOTIFY: UUID = UUID.fromString("0000fa03-0000-1000-8000-00805f9b34fb")
    }
}
