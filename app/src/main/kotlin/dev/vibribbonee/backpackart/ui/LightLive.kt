package dev.vibribbonee.backpackart.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.play.EffectLoop
import android.graphics.Bitmap
import android.hardware.Sensor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Pin
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.play.Effect
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.LiveGames
import dev.vibribbonee.backpackart.play.Setup
import dev.vibribbonee.backpackart.tr

/** What the Light page offers live: the effects, then the Game of Life. */
private val LIVE_CHOICES: List<Effect?> = Effect.entries + listOf(null)

internal fun Effect?.title() = tr(when (this) {
    Effect.FIRE -> R.string.effect_fire
    Effect.PLASMA -> R.string.effect_plasma
    Effect.RAIN -> R.string.effect_rain
    Effect.STARFIELD -> R.string.effect_stars
    Effect.RIPPLES -> R.string.effect_ripples
    Effect.SAND -> R.string.effect_sand
    Effect.LAVA_LAMP -> R.string.effect_lava
    Effect.LIQUID -> R.string.effect_liquid
    Effect.BEAT -> R.string.effect_beat
    Effect.HEART -> R.string.effect_heart
    null -> R.string.pattern_life
})

/**
 * Light worked out live on the phone: it never repeats and reacts to taps (and, for the liquid, to how the phone is
 * held), but only while the app is connected. The preview is the backpack's picture, and you can tap it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LiveLight(canShow: Boolean, colours: @Composable (Int, (Int) -> Unit) -> Unit) {
    var choice by rememberSaveable { mutableIntStateOf(0) }
    var colour by rememberSaveable { mutableIntStateOf(0x2070FF) }
    var scale by rememberSaveable { mutableIntStateOf(2) }
    val effect = LIVE_CHOICES[choice.coerceIn(0, LIVE_CHOICES.size - 1)]
    val pinned by BackpackService.pinned.collectAsState()
    val live = pinned as? Pin.Live
    val running = live != null && (live.game == LiveGames.EFFECT || live.game == LiveGames.LIFE)
    fun start(e: Effect? = effect, c: Int = colour, n: Int = scale) = BackpackService.pin(
        if (e == null) Pin.Live(LiveGames.LIFE, Setup(intro = false, colour = c, scale = n), System.currentTimeMillis())
        else Pin.Live(LiveGames.EFFECT, Setup(intro = false, colour = c, effect = e.ordinal), System.currentTimeMillis())
    )
    val frame by BackpackService.liveFrame.collectAsState()
    // Until it is on the backpack, the phone plays it by itself: you see what you pick before showing it.
    val tryOut = remember { arrayOfNulls<dev.vibribbonee.backpackart.play.LiveGame>(1) }
    val trial by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, choice, colour, scale, running) {
        if (running) return@produceState
        val clock = { android.os.SystemClock.elapsedRealtime() }
        val g = effect?.make?.invoke(kotlin.random.Random.Default, colour, clock()) ?: dev.vibribbonee.backpackart.play.Life(kotlin.random.Random.Default, colour, clock(), scale)
        val sc = dev.vibribbonee.backpackart.play.Screen()
        tryOut[0] = g
        try {
            while (true) { synchronized(g) { g.tick(clock()); sc.clear(); g.draw(sc) }; value = frameImage(sc.pixels.copyOf()); kotlinx.coroutines.delay(66) }
        } finally { tryOut[0] = null }
    }
    val picture = if (running) remember(frame) { frameImage(frame) } else trial
    // Pick first, then see it, then show it.
    ScrollRow { LIVE_CHOICES.forEachIndexed { i, e -> FilterChip(choice == i, { choice = i; if (running) start(e = e) }, { Text(e.title()) }) } }
    Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(240.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black).pointerInput(running) {
            awaitEachGesture {
                val p = awaitFirstDown().position
                val touch = Input.Touch((p.x / size.width * 64).toInt().coerceIn(0, 63), (p.y / size.height * 64).toInt().coerceIn(0, 63))
                if (running) BackpackService.play(touch) else tryOut[0]?.let { g -> synchronized(g) { g.input(touch, android.os.SystemClock.elapsedRealtime()) } }
            }
        }, contentAlignment = Alignment.Center) {
            picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None) }
        }
    }
    ShowRow(if (running) tr(R.string.start_over) else tr(R.string.show_now), canShow) { start() }
    // The backpack can keep a loop of it and play it without the phone.
    val status by BackpackService.status.collectAsState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    TextButton({
        saving = true
        val e = effect; val c = colour; val n = scale
        scope.launch {
            val frames = withContext(Dispatchers.Default) {
                EffectLoop.record({ r, t -> e?.make?.invoke(r, c, t) ?: dev.vibribbonee.backpackart.play.Life(r, c, t, n) })
            }
            BackpackService.perform(Action.SaveProgram(PanelPicture(64, 64, frames)))
            saving = false
        }
    }, enabled = status.link is LinkState.Ready && status.progress == null && !saving) { Text(tr(R.string.effect_save_loop)) }
    if (effect == Effect.BEAT) ListenForBeat()
    if (effect == Effect.HEART) HeartWatchRow()
    if (effect == null || effect.takesColour) colours(colour) { colour = it; if (running) start(c = it) }
    if (effect == null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.life_cell_size), Modifier.weight(1f))
        val sizes = listOf(1, 2, 4)
        Choice(sizes.map { "$it" }, sizes.indexOf(scale), Modifier) { scale = sizes[it]; if (running) start(n = sizes[it]) }
    }
    // The liquid follows the phone while this page is open.
    if (running && effect?.tilts == true && live?.game == LiveGames.EFFECT) { Sensing(Sensor.TYPE_GRAVITY); Sensing(Sensor.TYPE_LINEAR_ACCELERATION) }
    Hint(tr(when (effect) { null -> R.string.life_live_hint; Effect.LIQUID -> R.string.effect_liquid_hint; Effect.BEAT -> R.string.effect_beat_hint; Effect.HEART -> R.string.effect_heart_hint; else -> R.string.effects_live_hint }))
}

/** Which watch the Heart light follows, and the pulse it sends. Keeps the watch connected while this is on screen. */
@Composable
private fun HeartWatchRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { dev.vibribbonee.backpackart.SettingsStore.get(context) }
    val s by store.flow.collectAsState()
    val bpm by dev.vibribbonee.backpackart.play.Heart.bpm.collectAsState()
    DisposableEffect(Unit) { dev.vibribbonee.backpackart.play.Heart.wanted.value++; onDispose { dev.vibribbonee.backpackart.play.Heart.wanted.value-- } }
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (s.heartWatch == null) tr(R.string.heart_no_watch) else s.heartWatchName.ifEmpty { tr(R.string.heart_watch) })
            if (s.heartWatch != null) Hint(if (bpm > 0) tr(R.string.heart_bpm, bpm) else tr(R.string.heart_waiting))
        }
        OutlinedButton({ picking = true }) { Text(tr(R.string.choose)) }
    }
    if (picking) Picker(tr(R.string.heart_watch), emptyList(), tr(R.string.heart_pick_hint), { picking = false }, dev.vibribbonee.backpackart.ble.HeartWatch.SERVICE) { name, address ->
        store.update { it.copy(heartWatch = address, heartWatchName = name) }; picking = false
    }
}
