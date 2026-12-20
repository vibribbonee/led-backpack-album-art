package dev.vibribbonee.backpackart.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.SettingsStore
import dev.vibribbonee.backpackart.play.News
import dev.vibribbonee.backpackart.play.Stage
import kotlin.math.PI
import kotlin.math.sin

/** Short beeps made on the phone, no sound files: each is a few notes of a soft square-ish wave. */
internal enum class Beep(vararg val notes: Pair<Float, Int>) {
    TICK(880f to 60), GO(1320f to 180), POINT(990f to 50, 1480f to 70), EARLY(180f to 220),
    WON(660f to 90, 880f to 90, 1320f to 220), LOST(440f to 140, 330f to 260),
}

internal object Sounds {
    private const val RATE = 22050
    private val made = HashMap<Beep, ShortArray>()

    private fun pcm(b: Beep) = made.getOrPut(b) {
        val out = ArrayList<Short>()
        for ((hz, ms) in b.notes) {
            val n = RATE * ms / 1000
            for (i in 0 until n) {
                // A sine with its third harmonic: brighter than a sine, gentler than a square. Fades in and out, no clicks.
                val t = i.toDouble() / RATE
                val edge = minOf(1.0, i / 200.0, (n - i) / 400.0)
                val v = (sin(2 * PI * hz * t) + 0.3 * sin(6 * PI * hz * t)) * 0.25 * edge
                out += (v * Short.MAX_VALUE).toInt().toShort()
            }
        }
        out.toShortArray()
    }

    /** Plays [b] unless the phone is on silent or vibrate. */
    fun play(context: Context, b: Beep) {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val data = pcm(b)
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.size * 2).build()
            track.write(data, 0, data.size)
            track.setNotificationMarkerPosition(data.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack) = t.release()
                override fun onPeriodicNotification(t: AudioTrack) {}
            })
            track.play()
        }
    }
}

/** Listens to the game on stage and beeps for the countdown, points, early taps and the end. [lostIf] says who losing is. */
@Composable
internal fun GameSounds(lostIf: (Int?) -> Boolean) {
    val context = LocalContext.current
    val on by remember { SettingsStore.get(context) }.flow.collectAsState()
    if (!on.gameSounds) return
    val stage by BackpackService.liveStage.collectAsState()
    val news by BackpackService.liveFeedback.collectAsState()
    // Not for where the game already was when the screen opened.
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(stage.step, stage.count) {
        if (!opened) { opened = true; return@LaunchedEffect }
        when (stage.step) {
            Stage.Step.COUNTDOWN -> Sounds.play(context, if (stage.count > 0) Beep.TICK else Beep.GO)
            Stage.Step.OVER -> Sounds.play(context, if (stage.lost || lostIf(stage.result)) Beep.LOST else Beep.WON)
            else -> {}
        }
    }
    var last by remember { mutableStateOf(listOf<News>()) }
    LaunchedEffect(news) {
        val now = news.map { it?.news ?: News.NONE }
        if (stage.step == Stage.Step.PLAYING) for (i in now.indices) if (now[i] != last.getOrNull(i)) when (now[i]) {
            News.POINT -> { Sounds.play(context, Beep.POINT); break }
            News.EARLY, News.MISSED -> { Sounds.play(context, Beep.EARLY); break }
            else -> {}
        }
        last = now
    }
}
