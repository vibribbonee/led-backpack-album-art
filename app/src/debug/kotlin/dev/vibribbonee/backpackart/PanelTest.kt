package dev.vibribbonee.backpackart

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import kotlin.concurrent.thread

/** Tries pictures on an iPixel Color panel: adb shell am broadcast -n dev.vibribbonee.backpackart/.PanelTest */
@SuppressLint("MissingPermission")
class PanelTest : BroadcastReceiver() {
    private val events = LinkedBlockingQueue<Pair<String, ByteArray>>()
    private fun say(m: String) = Log.i("PanelTest", m).let { }
    private fun wait(what: String, seconds: Long = 8): ByteArray? {
        val end = System.nanoTime() + seconds * 1_000_000_000
        while (true) {
            val e = events.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS) ?: return null.also { say("no $what") }
            if (e.first == what) return e.second
            if (e.first == "gone") throw IllegalStateException("disconnected while waiting for $what")
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val stay = intent.getBooleanExtra("stay", false)
        thread { try { run(context.applicationContext, stay) } catch (e: Exception) { Log.w("PanelTest", "stopped", e) } }
    }

    private fun run(context: Context, stay: Boolean) {
        val scanner = context.getSystemService(BluetoothManager::class.java).adapter.bluetoothLeScanner
        val found = LinkedBlockingQueue<ScanResult>()
        val scan = object : ScanCallback() { override fun onScanResult(t: Int, r: ScanResult) { if (r.scanRecord?.deviceName?.startsWith("LED_BLE_") == true) found.offer(r) } }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan)
        val r = found.poll(20, TimeUnit.SECONDS); scanner.stopScan(scan)
        if (r == null) return say("no panel found")
        say("found, rssi ${r.rssi}")
        val gatt = r.device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, s: Int, n: Int) { events.offer((if (n == BluetoothProfile.STATE_CONNECTED) "up" else "gone") to byteArrayOf(s.toByte())) }
            override fun onMtuChanged(g: BluetoothGatt, m: Int, s: Int) { say("mtu $m"); events.offer("mtu" to byteArrayOf()) }
            override fun onServicesDiscovered(g: BluetoothGatt, s: Int) { events.offer("services" to byteArrayOf()) }
            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, s: Int) { events.offer("notify" to byteArrayOf()) }
            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, s: Int) { events.offer("written" to byteArrayOf(s.toByte())) }
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, v: ByteArray) { events.offer("answer" to v) }
        }, BluetoothDevice.TRANSPORT_LE)
        try {
            wait("up") ?: return; gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
            gatt.requestMtu(512); wait("mtu"); gatt.discoverServices(); wait("services") ?: return
            for (s in gatt.services) say("service ${s.uuid.toString().take(8)}: " + s.characteristics.joinToString { it.uuid.toString().take(8) + "/" + it.properties })
            val all = gatt.services.flatMap { it.characteristics }
            val out = all.first { it.uuid.toString().startsWith("0000fa02") }; val back = all.first { it.uuid.toString().startsWith("0000fa03") }
            gatt.setCharacteristicNotification(back, true)
            back.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))?.let { gatt.writeDescriptor(it, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE); wait("notify") }
            fun send(m: ByteArray) {
                for (at in m.indices step 509) {
                    gatt.writeCharacteristic(out, m.copyOfRange(at, minOf(at + 509, m.size)), BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
                    wait("written")
                }
            }
            fun ask(name: String, m: ByteArray): ByteArray? {
                events.removeIf { it.first == "answer" }
                val t = System.nanoTime(); send(m); val sent = System.nanoTime(); val a = wait("answer", 10)
                say("$name: ${m.size} bytes, sent ${(sent - t) / 1_000_000} ms, answer ${a?.joinToString(" ") { "%02x".format(it) }} after ${(System.nanoTime() - sent) / 1_000_000} ms")
                return a
            }
            fun le(n: Long, size: Int) = ByteArray(size) { (n shr (8 * it)).toByte() }
            fun live(px: (Int, Int) -> Int) = le(3081, 2) + byteArrayOf(0, 0, 0) + le(12288, 4) + ByteArray(3072) { i -> (px(i / 3 % 32, i / 96) shr (16 - 8 * (i % 3))).toByte() }
            ask("info", byteArrayOf(8, 0, 1, 0x80.toByte(), 12, 0, 0, 0)); ask("firmware", byteArrayOf(4, 0, 5, 0x80.toByte()))

            val covers = listOf(0xFF0000, 0x00FF00, 0x0000FF, 0xFFFF00)
            /** A letter-like mark per part of the test: 1 to 4 white bars over the colour. */
            fun cover(part: Int, rgb: Int) = { x: Int, y: Int -> if (y in 4..9 && x % 8 in 2..4 && x / 8 < part) 0xFFFFFF else rgb }
            fun png(px: (Int, Int) -> Int): ByteArray = java.io.ByteArrayOutputStream().also { out ->
                android.graphics.Bitmap.createBitmap(IntArray(1024) { px(it % 32, it / 32) or (255 shl 24) }, 32, 32, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }.toByteArray()
            fun mode(m: Int) { events.removeIf { it.first == "answer" }; send(byteArrayOf(5, 0, 4, 1, m.toByte())); say("mode $m: ${wait("answer", 2)?.joinToString(" ") { "%02x".format(it) }}") }
            val gif = PanelPicture(32, 32, List(16) { f -> GifEncoder.Frame(IntArray(1024) { i -> if (i % 32 / 2 == f) 0x00FFFF else 0x200020 }, 100) }).gif()
            fun moving() { ask("gif", le(gif.size + 15L, 2) + byteArrayOf(3, 0, 0) + le(gif.size.toLong(), 4) + le(CRC32().apply { update(gif) }.value, 4) + byteArrayOf(2, 0) + gif); Thread.sleep(4000) }
            say("1 bar: over a GIF, without drawing mode"); moving()
            for (c in covers) { ask("live", live(cover(1, c))); Thread.sleep(2000) }
            say("2 bars: over a GIF, in drawing mode"); moving(); mode(3)
            for (c in covers) { ask("live", live(cover(2, c))); Thread.sleep(2000) }
            say("leave drawing mode, GIF again"); mode(2); moving()
            if (stay) Thread.sleep(60_000)
            say("done, letting go")
        } finally { gatt.disconnect(); Thread.sleep(500); gatt.close() }
    }
}
