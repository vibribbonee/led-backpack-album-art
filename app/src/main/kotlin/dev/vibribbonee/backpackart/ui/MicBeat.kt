package dev.vibribbonee.backpackart.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.play.Onsets
import dev.vibribbonee.backpackart.play.Tempo
import dev.vibribbonee.backpackart.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * "Listen to the music": while this is on and its page open, the microphone's beats set [Tempo], so the Beat effect
 * lands on the real beat. Sound is looked at block by block and never kept or sent. Asks for the mic only when switched on.
 */
@Composable
internal fun ListenForBeat() {
    val context = LocalContext.current
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var on by rememberSaveable { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> on = ok; refused = !ok }
    Toggle(tr(R.string.listen_for_beat), if (refused) tr(R.string.listen_needs_mic) else null, on && allowed()) { want ->
        if (!want) on = false else if (allowed()) on = true else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
    if (!(on && allowed())) return
    val store = dev.vibribbonee.backpackart.SettingsStore.get(context)
    val s by store.flow.collectAsState()
    LaunchedEffect(Unit) { listen { store.now.beatOffsetMs } }
    // The mic, the phone and Bluetooth each add a little delay: slide until the pulse sits on the beat.
    var offset by remember { mutableFloatStateOf(s.beatOffsetMs.toFloat()) }
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.material3.Text(tr(R.string.beat_offset, offset.toInt()), androidx.compose.ui.Modifier.weight(1f))
        androidx.compose.material3.TextButton({ offset = 0f; store.update { it.copy(beatOffsetMs = 0) } }, enabled = offset != 0f) { androidx.compose.material3.Text(tr(R.string.reset)) }
    }
    androidx.compose.material3.Slider(offset, { offset = (it / 10).toInt() * 10f }, valueRange = -MAX_OFFSET..MAX_OFFSET, steps = 59,
        onValueChangeFinished = { store.update { it.copy(beatOffsetMs = offset.toInt()) } })
}

private const val MAX_OFFSET = 300f

@android.annotation.SuppressLint("MissingPermission") // checked by the caller
private suspend fun listen(offset: () -> Int) = withContext(Dispatchers.IO) {
    val rate = 22_050
    val block = 1024
    val size = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), block * 4)
    val rec = runCatching { AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size) }.getOrNull() ?: return@withContext
    if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return@withContext }
    val onsets = Onsets(rate)
    val samples = ShortArray(block)
    try {
        rec.startRecording()
        while (isActive) {
            val n = rec.read(samples, 0, block)
            if (n <= 0) break
            val now = android.os.SystemClock.elapsedRealtime()
            // The block ends now; its beat was on average half a block earlier.
            if (onsets.feed(samples, n, now)) Tempo.heard(onsets.bpm(), now - n * 500L / rate, offset())
        }
    } finally {
        runCatching { rec.stop() }
        rec.release()
    }
}
