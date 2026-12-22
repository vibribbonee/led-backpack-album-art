package dev.vibribbonee.backpackart.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import dev.vibribbonee.backpackart.play.Heart
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * A watch or chest strap sending the standard Bluetooth heart rate (most sports watches can, often as "broadcast heart
 * rate"). Only listens: nothing is written to it.
 */
object HeartWatch {
    val SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")

    /** Keeps [Heart] filled from [address], reconnecting when it goes out of reach, until cancelled. */
    suspend fun follow(context: Context, address: String) {
        val device = context.getSystemService(BluetoothManager::class.java)?.adapter?.runCatching { getRemoteDevice(address) }?.getOrNull() ?: return
        val retry = Reconnect()
        try {
            while (true) {
                val session = Session(context, device)
                try {
                    session.open(background = retry.background)
                    retry.connected()
                    session.closed.receive()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    retry.failed()
                } finally { session.close(); Heart.clear() }
                delay(retry.pauseMs)
            }
        } finally { Heart.clear() }
    }

    // The measurement is both "written" and answered: the session only needs to find the service by it.
    private class Session(context: Context, device: BluetoothDevice) : GattSession(context, device, MEASUREMENT, MEASUREMENT, "HeartWatch") {
        override fun incoming(value: ByteArray) { Heart.measured(value)?.let(Heart::set) }
        override fun ended() = Unit
    }
}
