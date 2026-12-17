package dev.vibribbonee.backpackart

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.protocol.Packets

/**
 * Sends hand-written commands to a connected backpack, each as type byte plus payload in hex:
 * adb shell am broadcast -n dev.vibribbonee.backpackart/.DebugReceiver --es hex 033600
 * Separate several with commas. Or show a made-up animation until the next song: --ei frames 20
 * A long one is saved in a free program; --ez drop true removes it again.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getIntExtra("frames", 0).takeIf { it > 0 }?.let { n ->
            return BackpackService.perform(Action.Show(animation(n), "debug"))
        }
        if (intent.hasExtra("drop")) return BackpackService.perform(Action.DropCover("debug"))
        val commands = intent.getStringExtra("hex").orEmpty().split(',').filter { it.isNotBlank() }.map { h ->
            val b = h.trim().chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            Packets.raw(b[0].toInt() and 0xFF, b.copyOfRange(1, b.size))
        }
        BackpackService.perform(Action.Raw(commands))
    }

    /** A white bar moving right over a colour gradient. */
    private fun animation(n: Int) = PanelPicture(64, 64, List(n) { f ->
        GifEncoder.Frame(IntArray(64 * 64) { i ->
            val x = i % 64; val y = i / 64
            if ((x - f * 64 / n).mod(64) < 6) 0xFFFFFF else ((x * 2) shl 16) or ((y * 2) shl 8) or 0x40
        }, 100)
    })
}
