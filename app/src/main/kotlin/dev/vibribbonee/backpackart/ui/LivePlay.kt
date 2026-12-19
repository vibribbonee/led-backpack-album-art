package dev.vibribbonee.backpackart.ui

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.play.Controls
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.LiveGames
import dev.vibribbonee.backpackart.play.SIMON_COLOURS
import dev.vibribbonee.backpackart.tr

internal fun LiveGames.title() = tr(when (this) {
    LiveGames.REACTION -> R.string.live_reaction
    LiveGames.QUICK_DRAW -> R.string.live_quick_draw
    LiveGames.TUG_OF_WAR -> R.string.live_tug
    LiveGames.CYCLES -> R.string.live_cycles
    LiveGames.TIC_TAC_TOE -> R.string.live_tic_tac_toe
    LiveGames.FOUR_IN_A_ROW -> R.string.live_four
    LiveGames.SIMON -> R.string.live_simon
    LiveGames.MOLES -> R.string.live_moles
    LiveGames.TARGETS -> R.string.live_targets
    LiveGames.MAZE -> R.string.live_maze
})

internal fun LiveGames.hint() = tr(when (this) {
    LiveGames.REACTION -> R.string.live_reaction_hint
    LiveGames.QUICK_DRAW -> R.string.live_quick_draw_hint
    LiveGames.TUG_OF_WAR -> R.string.live_tug_hint
    LiveGames.CYCLES -> R.string.live_cycles_hint
    LiveGames.TIC_TAC_TOE -> R.string.live_tic_tac_toe_hint
    LiveGames.FOUR_IN_A_ROW -> R.string.live_four_hint
    LiveGames.SIMON -> R.string.live_simon_hint
    LiveGames.MOLES -> R.string.live_moles_hint
    LiveGames.TARGETS -> R.string.live_targets_hint
    LiveGames.MAZE -> R.string.live_maze_hint
})

private val RED = Color(0xFFD03030)
private val BLUE = Color(0xFF2F60E0)

/** The phone's copy of the backpack, and the buttons the game needs. */
@Composable
internal fun LiveControls(game: LiveGames, vsPhone: Boolean) {
    Preview(big = game.controls == Controls.TOUCH || game.controls == Controls.TILT)
    when (game.controls) {
        Controls.HALVES -> Halves()
        Controls.TURNS -> Turns(vsPhone)
        Controls.COLOURS -> ColourPad()
        Controls.AIM -> { Sensing(Sensor.TYPE_GYROSCOPE); Fire() }
        Controls.TILT -> Sensing(Sensor.TYPE_GRAVITY)
        Controls.TOUCH -> {}
    }
}

@Composable
private fun Preview(big: Boolean) {
    val frame by BackpackService.liveFrame.collectAsState()
    val picture = remember(frame) {
        frame?.let { f -> Bitmap.createBitmap(IntArray(f.size) { f[it] or 0xFF000000.toInt() }, 64, 64, Bitmap.Config.ARGB_8888).asImageBitmap() }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.then(if (big) Modifier.fillMaxWidth() else Modifier.size(180.dp)).aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp)).background(Color.Black)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown()
                        BackpackService.play(Input.Touch((d.position.x * 64 / size.width).toInt().coerceIn(0, 63), (d.position.y * 64 / size.height).toInt().coerceIn(0, 63)))
                    }
                },
        ) {
            picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None) }
        }
    }
}

/** A half of the phone for each player, held or tapped, several fingers at once. */
@Composable
private fun Halves() = Row(Modifier.fillMaxWidth().height(260.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (p in 0..1) Hold(p, Modifier.weight(1f).fillMaxHeight())
}

@Composable
private fun Hold(player: Int, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    val colour = if (player == 0) RED else BLUE
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(if (down) colour else colour.copy(alpha = 0.35f))
            .pointerInput(player) {
                awaitEachGesture {
                    awaitFirstDown(); down = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    BackpackService.play(Input.Down(player))
                    waitForUpOrCancellation(); down = false
                    BackpackService.play(Input.Up(player))
                }
            },
        contentAlignment = Alignment.Center,
    ) { Text(tr(if (player == 0) R.string.live_red else R.string.live_blue), color = Color.White, style = MaterialTheme.typography.titleLarge) }
}

@Composable
private fun Turns(vsPhone: Boolean) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
    for (p in 0..(if (vsPhone) 0 else 1)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Key("◀", if (p == 0) RED else BLUE) { BackpackService.play(Input.Button(p, 0)) }
        Key("▶", if (p == 0) RED else BLUE) { BackpackService.play(Input.Button(p, 1)) }
    }
}

@Composable
private fun ColourPad() = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (col in 0..1) { val i = row * 2 + col; Key("", Color(SIMON_COLOURS[i] or 0xFF000000.toInt()), size = 120) { BackpackService.play(Input.Button(0, i)) } }
    }
}

@Composable
private fun Fire() = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Key("◎", RED, size = 140) { BackpackService.play(Input.Button(0, 0)) }
}

/** Reacts on touch, not on release. */
@Composable
private fun Key(symbol: String, colour: Color, size: Int = 84, press: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = CircleShape, color = colour,
        modifier = Modifier.size(size.dp).pointerInput(Unit) {
            awaitEachGesture { awaitFirstDown(); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); press(); waitForUpOrCancellation() }
        },
    ) { Box(contentAlignment = Alignment.Center) { Text(symbol, color = Color.White, style = MaterialTheme.typography.headlineMedium) } }
}

/** Gyroscope turns become aiming, gravity becomes tilt; only while the game is on screen. */
@Composable
private fun Sensing(type: Int) {
    val context = LocalContext.current
    DisposableEffect(type) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sensors.getDefaultSensor(type)
        var last = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (type == Sensor.TYPE_GRAVITY) return BackpackService.play(Input.Tilt(e.values[0], e.values[1]))
                if (last != 0L) { val dt = (e.timestamp - last) / 1e9f; BackpackService.play(Input.Aim(e.values[2] * dt, e.values[0] * dt)) }
                last = e.timestamp
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sensors.unregisterListener(listener) }
    }
}
