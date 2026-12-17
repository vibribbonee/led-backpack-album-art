package dev.vibribbonee.backpackart

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.vibribbonee.backpackart.protocol.Packets

/**
 * Sends hand-written commands to a connected backpack, each as type byte plus payload in hex:
 * adb shell am broadcast -n dev.vibribbonee.backpackart/.DebugReceiver --es hex 033600
 * Separate several with commas.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val commands = intent.getStringExtra("hex").orEmpty().split(',').filter { it.isNotBlank() }.map { h ->
            val b = h.trim().chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            Packets.raw(b[0].toInt() and 0xFF, b.copyOfRange(1, b.size))
        }
        BackpackService.perform(Action.Raw(commands))
    }
}
