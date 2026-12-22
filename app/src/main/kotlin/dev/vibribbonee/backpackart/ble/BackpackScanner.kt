package dev.vibribbonee.backpackart.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class FoundDisplay(val name: String, val address: String, val rssi: Int)

/** The vendor apps recognise their displays by how the name starts. */
val BACKPACK_NAMES = listOf("YS", "TL")

/** LED panels the app can drive, by the app they come with. One that speaks another language needs its own [dev.vibribbonee.backpackart.Matrix]. */
enum class PanelKind(val app: String, val names: List<String>) { IPIXEL("iPixel Color", listOf("LED_BLE_")) }

/**
 * Nearby displays with such a name, strongest signal first, for as long as the flow is collected. With [service],
 * devices offering that Bluetooth service instead, whatever their name (a nameless one is called [service]'s [unnamed]).
 */
@SuppressLint("MissingPermission") // the picker asks for Nearby devices first
fun scanForDisplays(context: Context, names: List<String>, service: java.util.UUID? = null, unnamed: String = ""): Flow<List<FoundDisplay>> = callbackFlow {
    val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
    val found = LinkedHashMap<String, FoundDisplay>()
    val callback = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val name = if (service != null) {
                if (r.scanRecord?.serviceUuids?.any { it.uuid == service } != true) return
                r.scanRecord?.deviceName ?: unnamed
            } else (r.scanRecord?.deviceName ?: return).takeIf { n -> names.any(n::startsWith) } ?: return
            found[r.device.address] = FoundDisplay(name, r.device.address, r.rssi)
            trySend(found.values.sortedByDescending { it.rssi })
        }
    }
    trySend(emptyList())
    scanner?.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
    awaitClose { scanner?.stopScan(callback) }
}
