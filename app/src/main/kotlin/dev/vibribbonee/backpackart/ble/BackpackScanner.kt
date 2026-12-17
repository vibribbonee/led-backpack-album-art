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

data class FoundBackpack(val name: String, val address: String, val rssi: Int)

/** Nearby backpacks, strongest signal first, for as long as the flow is collected. */
@SuppressLint("MissingPermission") // the picker asks for Nearby devices first
fun scanForBackpacks(context: Context): Flow<List<FoundBackpack>> = callbackFlow {
    val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
    val found = LinkedHashMap<String, FoundBackpack>()
    val callback = object : ScanCallback() {
        override fun onScanResult(type: Int, r: ScanResult) {
            val name = r.scanRecord?.deviceName ?: return
            // The vendor app recognises its displays by these two name prefixes.
            if (!name.startsWith("YS") && !name.startsWith("TL")) return
            found[r.device.address] = FoundBackpack(name, r.device.address, r.rssi)
            trySend(found.values.sortedByDescending { it.rssi })
        }
    }
    trySend(emptyList())
    scanner?.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
    awaitClose { scanner?.stopScan(callback) }
}
