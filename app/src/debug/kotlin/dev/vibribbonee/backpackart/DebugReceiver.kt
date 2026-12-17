package dev.vibribbonee.backpackart

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.util.Log
import dev.vibribbonee.backpackart.art.OnlineArt
import dev.vibribbonee.backpackart.image.GifEncoder
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.image.Scaling
import dev.vibribbonee.backpackart.image.TextPicture
import dev.vibribbonee.backpackart.protocol.Packets
import kotlin.concurrent.thread

/**
 * Sends hand-written commands to a connected backpack, each as type byte plus payload in hex:
 * adb shell am broadcast -n dev.vibribbonee.backpackart/.DebugReceiver --es hex 033600
 * Separate several with commas. Or show a made-up animation until the next song: --ei frames 20
 * --es song "Title|Artist|Album" pretends to be a music app. --es text "HELLO" [--ez scroll true] shows text, --es text "" stops it.
 * --ez screen false turns the LEDs off, --ei countdown 10 counts down.
 * --ez update true looks for a new version and downloads it, without installing.
 * --ez clock true shows the clock, --ez programs true lists what is saved.
 * --ez save true saves a test picture, --ei delete 60 removes a program, if this app saved it.
 * --es apple "Title|Artist|Album" shows the moving cover Apple Music has.
 * A long one is saved in a free program; --ez drop true removes it again.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("text")?.let { BackpackService.pin(if (it.isEmpty()) null else Pin.Picture(TextPicture.draw(it, 0xFF8000, intent.hasExtra("scroll"), 64, 64))); return }
        if (intent.hasExtra("update")) return thread {
            val u = Updater.get(context); u.check(); Thread.sleep(5000)
            val r = u.status.value.newer
            Log.i("Updater", "Have ${u.installed}, newer: ${r?.version}, ${r?.let { runCatching { u.fetch(it).length() } }}")
        }.let { }
        if (intent.hasExtra("screen")) return BackpackService.perform(Action.Power(intent.getBooleanExtra("screen", true)))
        intent.getIntExtra("countdown", 0).takeIf { it > 0 }?.let { return BackpackService.pin(Pin.Countdown(System.currentTimeMillis() + it * 1000L)) }
        if (intent.hasExtra("clock")) return BackpackService.pin(Pin.Clock)
        if (intent.hasExtra("save")) return BackpackService.perform(Action.SaveProgram(TextPicture.draw("TEST", 0x20E040, false, 64, 64)))
        intent.getIntExtra("delete", 0).takeIf { n -> BackpackService.status.value.programs?.any { it.number == n && it.kind == Program.Kind.SAVED } == true }
            ?.let { return BackpackService.perform(Action.DeleteProgram(it)) }
        if (intent.hasExtra("programs")) return BackpackService.perform(Action.ListPrograms)
        intent.getStringExtra("apple")?.split('|')?.let { (title, artist, album) ->
            return thread {
                val began = System.nanoTime()
                fun say(m: String) = Log.i("BackpackService", "$m, ${(System.nanoTime() - began) / 1_000_000} ms")
                val art = OnlineArt("") { say(it) }
                val p = art.appleVideo(title, artist, album)?.let { Pictures(64, 64, true, Scaling.SHARP).loop(it) }
                say("${p?.frames?.size} frames, ${p?.frames?.map { it.rgb.contentHashCode() }?.distinct()?.size} different, ${p?.encode(1.6f)?.size} bytes")
                if (p != null) BackpackService.pin(Pin.Picture(p))
            }.let { }
        }
        intent.getStringExtra("song")?.let { return pretend(context.applicationContext, it) }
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

    /** Acts as a music app, to try the song detection without one. An empty title stops it. */
    private fun pretend(context: Context, title: String) {
        player?.release(); player = null
        if (title.isEmpty()) return
        player = MediaSession(context, "pretend").apply {
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title.substringBefore('|')).putString(MediaMetadata.METADATA_KEY_ARTIST, title.substringAfter('|', "Example Artist").substringBefore('|'))
                .putString(MediaMetadata.METADATA_KEY_ALBUM, title.substringAfter('|', "").substringAfter('|', "")).build())
            setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
            isActive = true
        }
    }

    private companion object { var player: MediaSession? = null }
}
