package dev.vibribbonee.backpackart.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import dev.vibribbonee.backpackart.play.Stage
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.rotate
import dev.vibribbonee.backpackart.play.Feedback
import dev.vibribbonee.backpackart.play.News
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.border
import dev.vibribbonee.backpackart.play.TapGrid
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.play.Colours
import dev.vibribbonee.backpackart.play.Hand
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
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
    LiveGames.COLOUR_WORDS -> R.string.live_words_title
    LiveGames.TARGETS -> R.string.live_targets
    LiveGames.MAZE -> R.string.live_maze
    LiveGames.STAR_SWARM -> R.string.live_star_swarm
    LiveGames.HOT_COLD -> R.string.live_hot_cold
    LiveGames.REVERSI -> R.string.live_reversi
    LiveGames.CHECKERS -> R.string.live_checkers
    LiveGames.GO -> R.string.live_go
    LiveGames.SHOOTING_RANGE -> R.string.live_range
    LiveGames.SHAKE_RACE -> R.string.live_shake
    LiveGames.RAISE_DRAW -> R.string.live_raise
    LiveGames.TILE_HOP -> R.string.live_tile_hop
    LiveGames.RALLY -> R.string.live_rally
    LiveGames.CANVAS -> R.string.live_canvas
    LiveGames.DOTS_AND_BOXES -> R.string.live_dots
    LiveGames.CODE_BREAKER -> R.string.live_code
    LiveGames.WORD_GUESS -> R.string.live_word
    LiveGames.HANGMAN -> R.string.live_hangman
    LiveGames.LOOKOUT -> R.string.live_lookout
    LiveGames.COLOUR_HUNT -> R.string.live_hunt
    LiveGames.EVENING -> R.string.live_evening
    LiveGames.EIGHTS -> R.string.live_eights
    LiveGames.LIFE -> R.string.pattern_life
    LiveGames.SAND -> R.string.sand_box
    LiveGames.SEA_BATTLE -> R.string.sea_battle
    LiveGames.EFFECT -> R.string.light
    LiveGames.SIGNS -> R.string.signs
    LiveGames.MIRROR -> R.string.party_mirror
    LiveGames.WHACK -> R.string.live_whack
    LiveGames.RHYTHM -> R.string.live_rhythm
    LiveGames.CHAIRS -> R.string.live_chairs
    LiveGames.SPOT_THE_DIFFERENCE -> R.string.live_spot
    LiveGames.MEMORY -> R.string.live_memory
    LiveGames.PIXEL_GUESS -> R.string.live_pixel_guess
    LiveGames.SLIDING_PUZZLE -> R.string.live_sliding
})

internal fun LiveGames.hint() = tr(when (this) {
    LiveGames.REACTION -> R.string.live_reaction_hint
    LiveGames.QUICK_DRAW -> R.string.live_quick_draw_hint
    LiveGames.TUG_OF_WAR -> R.string.live_tug_hint
    LiveGames.CYCLES -> R.string.live_cycles_hint
    LiveGames.TIC_TAC_TOE -> R.string.live_tic_tac_toe_hint
    LiveGames.FOUR_IN_A_ROW -> R.string.live_four_hint
    LiveGames.SIMON -> R.string.live_simon_hint
    LiveGames.COLOUR_WORDS -> R.string.live_words_hint
    LiveGames.TARGETS -> R.string.live_targets_hint
    LiveGames.MAZE -> R.string.live_maze_hint
    LiveGames.STAR_SWARM -> R.string.live_star_swarm_hint
    LiveGames.HOT_COLD -> R.string.live_hot_cold_hint
    LiveGames.REVERSI -> R.string.live_reversi_hint
    LiveGames.CHECKERS -> R.string.live_checkers_hint
    LiveGames.GO -> R.string.live_go_hint
    LiveGames.SHOOTING_RANGE -> R.string.live_range_hint
    LiveGames.SHAKE_RACE -> R.string.live_shake_hint
    LiveGames.RAISE_DRAW -> R.string.live_raise_hint
    LiveGames.TILE_HOP -> R.string.live_tile_hop_hint
    LiveGames.RALLY -> R.string.live_rally_hint
    LiveGames.CANVAS -> R.string.live_canvas_hint
    LiveGames.DOTS_AND_BOXES -> R.string.live_dots_hint
    LiveGames.CODE_BREAKER -> R.string.live_code_hint
    LiveGames.WORD_GUESS -> R.string.live_word_hint
    LiveGames.HANGMAN -> R.string.live_hangman_hint
    LiveGames.LOOKOUT -> R.string.live_lookout_hint
    LiveGames.COLOUR_HUNT -> R.string.live_hunt_hint
    LiveGames.EVENING -> R.string.live_evening_hint
    LiveGames.EIGHTS -> R.string.live_eights_hint
    LiveGames.LIFE -> R.string.live_life_hint
    LiveGames.SAND -> R.string.live_sand_hint
    LiveGames.SEA_BATTLE -> R.string.live_sea_battle_hint
    LiveGames.EFFECT -> R.string.effects_live_hint
    LiveGames.SIGNS -> R.string.signs_hint
    LiveGames.MIRROR -> R.string.party_mirror
    LiveGames.WHACK -> R.string.live_whack_hint
    LiveGames.RHYTHM -> R.string.live_rhythm_hint
    LiveGames.CHAIRS -> R.string.live_chairs_hint
    LiveGames.SPOT_THE_DIFFERENCE -> R.string.live_spot_hint
    LiveGames.MEMORY -> R.string.live_memory_hint
    LiveGames.PIXEL_GUESS -> R.string.live_pixel_guess_hint
    LiveGames.SLIDING_PUZZLE -> R.string.live_sliding_hint
})

/** Players' colours and names: the backpack's own colours, so a player is the same colour on both. */
internal val PLAYER_COLOURS = Colours.PLAYER.map { Color(it or 0xFF000000.toInt()) }
internal val SEAT_NAMES = listOf(R.string.live_red, R.string.live_blue, R.string.live_green, R.string.live_yellow)

/**
 * The game's buttons over the whole phone screen; the picture is on the backpack. Back, or the cross, ends the game.
 */
@Composable
internal fun LiveScreen(game: LiveGames, vsPhone: Boolean, again: () -> Unit, stop: () -> Unit, seats: Int = 2) = Dialog(
    onDismissRequest = stop,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
) {
    Surface(Modifier.fillMaxSize(), color = Color(0xFF101014)) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(game.title(), color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(again) { Text(tr(R.string.start_over)) }
                TextButton(stop) { Icon(androidx.compose.material.icons.Icons.Filled.Close, tr(R.string.close)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val stage by BackpackService.liveStage.collectAsState()
                GameControls(game, 0, BackpackService::play, BackpackService.liveFrame, BackpackService.liveHands.map { it.getOrNull(0) },
                    BackpackService.liveFeedback.map { it.firstOrNull() }, seats, vsPhone, guest = false)
                val context = LocalContext.current
                val howTo by remember { dev.vibribbonee.backpackart.SettingsStore.get(context) }.flow.collectAsState()
                StageLayer(game, stage, vsPhone, howTo.phoneHowTo)
            }
        }
    }
}

/**
 * What a player's phone shows to play [game]: each kind of control laid out once, for this phone and for party
 * guests alike. A [guest] is [player] on a phone of their own; controls only this phone has say so.
 */
@Composable
internal fun GameControls(
    game: LiveGames, player: Int, send: (Input) -> Unit, frames: Flow<IntArray?>, hands: Flow<Hand?>, feedback: Flow<Feedback?>,
    seats: Int, vsPhone: Boolean, guest: Boolean,
) {
    val m = Modifier.fillMaxSize()
    val colour = PLAYER_COLOURS[player.coerceIn(0, 3)]
    when (game.controls) {
        Controls.AIM -> { Sensing(Sensor.TYPE_GYROSCOPE, player = player, send = send); Pad(m, colour, "◎") { send(Input.Button(player, 0)) } }
        Controls.STICK -> Stick(m, colour, player, send)
        // Short enough for a thumb to reach both ends.
        Controls.BATS -> Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (p in if (guest || vsPhone || seats < 2) listOf(player) else listOf(0, 1)) SlidePad(p, Modifier.weight(1f).heightIn(max = 420.dp).fillMaxHeight(), send)
        }
        Controls.TILT -> {
            // A guide (Maze with friends) gets the game's map to tap on instead of rolling.
            val map by BackpackService.livePhone.collectAsState()
            if (!guest && map != null) Crowd(map, player, send)
            else { Sensing(Sensor.TYPE_GRAVITY, player = player, send = send); Pad(m, colour.copy(alpha = 0.5f), tr(R.string.live_tilt)) { send(Input.Touch(32, 32, player)) } }
        }
        Controls.SHAKE -> { Sensing(Sensor.TYPE_LINEAR_ACCELERATION, player = player, send = send); Pad(m, colour, tr(R.string.live_shake_now)) {} }
        Controls.RAISE -> { Sensing(Sensor.TYPE_GRAVITY, raise = true, player = player, send = send); Pad(m, colour.copy(alpha = 0.5f), tr(R.string.live_raise_now)) {} }
        Controls.PHOTO -> PhotoPad(player, colour, send)
        Controls.CARDS -> { val h by hands.collectAsState(null); CardHand(h, player, send) }
        Controls.DRAW -> {
            val f by frames.collectAsState(null); val fb by feedback.collectAsState(null)
            CanvasPad(player, f, fb?.news == News.READY || fb?.news == News.HOLD, send)
        }
        // Board games go round one phone; party tap games are on everyone's.
        Controls.TOUCH -> if (!guest || game.party) { val f by frames.collectAsState(null); Grid(game.grid ?: TapGrid(1, 1, 64), game.canPass, player, f, send) } else HostPlays()
        // A joined phone in a duel is the second player, one big button.
        Controls.HALVES -> if (!guest) Halves(if (vsPhone) 1 else seats) else if (player == 1) HoldPad(m, colour) { down -> send(if (down) Input.Down(player) else Input.Up(player)) } else HostPlays()
        Controls.CROWD -> {
            // The host's phone, or a joined one when the game gives each player a picture of their own.
            val f by (if (guest) dev.vibribbonee.backpackart.party.PartyGuest.phone else BackpackService.livePhone).collectAsState()
            if (guest && f == null) HostPlays() else Crowd(f, player, send)
        }
        // Everyone pours into one sand box, each with a pen of their own.
        Controls.SAND -> { val f by frames.collectAsState(null); SandPad(f, player, send) }
        else -> if (guest) HostPlays() else when (game.controls) {
            Controls.STEER -> Steer(if (vsPhone) 1 else seats)
            Controls.COLOURS -> ColourPad(edit = game == LiveGames.CODE_BREAKER)
            Controls.LETTERS -> Keyboard(0, enter = game == LiveGames.WORD_GUESS, send = send)
            Controls.SIGNAL -> HotColdPad()
            else -> {}
        }
    }
}

@Composable
private fun HostPlays() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(tr(R.string.party_host_plays), textAlign = TextAlign.Center) }

/** Down while touched, up when let go. */
@Composable
private fun HoldPad(modifier: Modifier, colour: Color, change: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(if (down) colour else colour.copy(alpha = 0.6f))
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); down = true; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); change(true); waitForUpOrCancellation(); down = false; change(false) } },
        contentAlignment = Alignment.Center,
    ) { Text(tr(R.string.live_news_hold), color = Color.White, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center) }
}

/**
 * The end of a game, the same on every phone: confetti and the winner, or for a loss a shake and a grey banner.
 */
@Composable
internal fun OverBanner(stage: Stage, text: String) {
    val haptic = LocalHapticFeedback.current
    val shake = remember { Animatable(0f) }
    LaunchedEffect(stage) {
        if (!stage.lost) return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        shake.animateTo(0f, keyframes { durationMillis = 500; 18f at 60; -16f at 140; 10f at 240; -6f at 340; 0f at 500 })
    }
    if (!stage.lost) Confetti(stage.result)
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        Surface(shape = RoundedCornerShape(16.dp), color = if (stage.lost) Color(0xEE3A2A2A) else Color(0xEE000000), modifier = Modifier.graphicsLayer { translationX = shake.value * density }) {
            Text(if (stage.lost) tr(R.string.live_lost) else text, color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
        }
    }
}

/**
 * A half of the phone for each player, held or tapped, several fingers at once. One above the other, the top one
 * upside down, so two people can hold the phone between them.
 */
@Composable
private fun Halves(seats: Int) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val news by BackpackService.liveFeedback.collectAsState()
    // Players sit round the phone: the far side's buttons are upside down. Two: 1 over 0. Three: 1 and 2 over 0. Four: 1 and 2 over 0 and 3.
    val rows = when (seats) { 1 -> listOf(listOf(0)); 2 -> listOf(listOf(1), listOf(0)); 3 -> listOf(listOf(1, 2), listOf(0)); else -> listOf(listOf(1, 2), listOf(0, 3)) }
    for ((r, row) in rows.withIndex()) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in row) Hold(p, news.getOrNull(p), Modifier.weight(1f).fillMaxHeight(), flipped = r == 0 && rows.size > 1)
    }
}


@Composable
private fun Hold(player: Int, feedback: Feedback?, modifier: Modifier, flipped: Boolean = player == 1) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    val colour = PLAYER_COLOURS[player]
    val news = feedback?.news ?: News.NONE
    // A buzz for news that is about you.
    LaunchedEffect(news) { if (news == News.POINT || news == News.EARLY || news == News.WON) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    // A hop for a point, a shake for being early.
    val hop = remember { Animatable(1f) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(news) {
        when (news) {
            News.POINT, News.WON -> { hop.snapTo(1.12f); hop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 400f)) }
            News.EARLY -> { shake.snapTo(0f); shake.animateTo(0f, keyframes { durationMillis = 420; 24f at 60; -20f at 140; 14f at 220; -8f at 300; 0f at 420 }) }
            else -> {}
        }
    }
    val ground = when (news) {
        News.POINT, News.WON -> Color(0xFF2E9E4A)
        News.EARLY -> Color(0xFF4A4A50)
        else -> if (down) colour else colour.copy(alpha = 0.35f)
    }
    Box(
        modifier.graphicsLayer { scaleX = hop.value; scaleY = hop.value; translationX = shake.value * density }
            .clip(RoundedCornerShape(20.dp)).background(ground)
            .then(if (down) Modifier.border(4.dp, Color.White, RoundedCornerShape(20.dp)) else Modifier)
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
    ) {
        Column(Modifier.rotate(if (flipped) 180f else 0f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tr(SEAT_NAMES[player]), color = Color.White, style = MaterialTheme.typography.titleMedium)
            feedback?.let { Text("${it.score}", color = Color.White, style = MaterialTheme.typography.displayMedium) }
            val line = when (news) {
                News.NONE -> null
                News.HOLD -> R.string.live_news_hold
                News.READY -> R.string.live_news_ready
                News.POINT -> R.string.live_news_point
                News.EARLY -> R.string.live_news_early
                News.MISSED -> R.string.live_news_missed
                News.WON -> R.string.live_news_won
                News.LOST -> R.string.live_news_lost
            }
            line?.let { Text(tr(it), color = Color.White, style = MaterialTheme.typography.headlineSmall) }
            if (news == News.WON || news == News.LOST) Text(tr(R.string.live_tap_again), color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A steering pad for each player on this phone: one, two side by side, or four in the corners. */
@Composable
private fun Steer(players: Int) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val rows = when (players) { 1 -> listOf(listOf(0)); 2 -> listOf(listOf(0, 1)); 3 -> listOf(listOf(0, 1), listOf(2)); else -> listOf(listOf(0, 1), listOf(2, 3)) }
    for (row in rows) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in row) SteerPad(p, Modifier.weight(1f).fillMaxHeight())
    }
}

/**
 * Tap the side you want to go to, or swipe that way: the way as the backpack sees it, 0 right, 1 down, 2 left,
 * 3 up. A tap counts at once; a swipe counts again each time the finger has gone far enough a new way.
 */
@Composable
private fun SteerPad(player: Int, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    val colour = PLAYER_COLOURS[player]
    var lit by remember { mutableIntStateOf(-1) }
    val far = with(androidx.compose.ui.platform.LocalDensity.current) { 28.dp.toPx() }
    fun way(dx: Float, dy: Float) = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) (if (dx > 0) 0 else 2) else (if (dy > 0) 1 else 3)
    fun go(d: Int) { if (d != lit) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); lit = d; BackpackService.play(Input.Button(player, d)) }
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(colour.copy(alpha = 0.3f)).pointerInput(player) {
            awaitEachGesture {
                val down = awaitFirstDown()
                go(way(down.position.x - size.width / 2f, down.position.y - size.height / 2f))
                var anchor = down.position
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!c.pressed) break
                    val d = c.position - anchor
                    if (d.getDistance() > far) { go(way(d.x, d.y)); anchor = c.position }
                    c.consume()
                }
                lit = -1
            }
        },
    ) {
        val arrows = listOf("▶" to Alignment.CenterEnd, "▼" to Alignment.BottomCenter, "◀" to Alignment.CenterStart, "▲" to Alignment.TopCenter)
        arrows.forEachIndexed { d, (a, where) ->
            Text(a, Modifier.align(where).padding(14.dp), color = if (lit == d) Color.White else colour, style = MaterialTheme.typography.displaySmall)
        }
        Text(tr(SEAT_NAMES[player]), Modifier.align(Alignment.Center), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ColourPad(edit: Boolean) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (edit) TurnBanner()
    for (row in 0..1) Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (col in 0..1) { val i = row * 2 + col; Pad(Modifier.weight(1f).fillMaxHeight(), Color(SIMON_COLOURS[i] or 0xFF000000.toInt()), "") { BackpackService.play(Input.Button(0, i)) } }
    }
    if (edit) EditKeys(0) { BackpackService.play(it) }
}

/** The board's cells as buttons, laid out as on the backpack. */
@Composable
private fun Grid(g: TapGrid, canPass: Boolean, player: Int, frame: IntArray?, send: (Input) -> Unit) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val ratio = (g.cols * g.cellW).toFloat() / (g.rows * g.cellH)
        val w = minOf(maxWidth, maxHeight * ratio)
        // The board as the backpack shows it, so you see where you tap; the cells lie on top.
        Box(Modifier.width(w).aspectRatio(ratio).background(Color(0xFF1A1A20))) {
          val px = frame?.takeIf { it.size == 64 * 64 }
          val board = remember(px, g) {
              val cols = minOf(64, g.cols * g.cellW); val rows = minOf(64, g.rows * g.cellH)
              px?.let { f -> frameImage(IntArray(cols * rows) { f[it / cols * 64 + it % cols] }, cols, rows) }
          }
          if (board != null) androidx.compose.foundation.Image(board, null, Modifier.matchParentSize(),
              contentScale = androidx.compose.ui.layout.ContentScale.FillBounds, filterQuality = androidx.compose.ui.graphics.FilterQuality.None)
          Column(Modifier.matchParentSize()) {
            for (r in 0 until g.rows) Row(Modifier.weight(1f).fillMaxWidth()) {
                for (c in 0 until g.cols) {
                    // A short glow where the finger went.
                    val glow = remember { Animatable(0f) }
                    val scope = rememberCoroutineScope()
                    Box(
                        Modifier.weight(1f).fillMaxHeight().then(if (px == null) Modifier.background(if ((r + c) % 2 == 0) Color(0xFF22222A) else Color(0xFF1A1A20)) else Modifier)
                            .border(0.5.dp, Color(0x22FFFFFF)).background(Color.White.copy(alpha = glow.value * 0.4f))
                            .pointerInput(r, c) {
                                awaitEachGesture {
                                    awaitFirstDown(); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); send(g.centre(c, r).copy(player = player))
                                    scope.launch { glow.snapTo(1f); glow.animateTo(0f, tween(350)) }
                                }
                            },
                    )
                }
            }
          }
        }
    }
    if (canPass) OutlinedButton({ send(Input.Button(player, 0)) }) { Text(tr(R.string.live_pass)) }
}

/** A big button that reacts on touch, not on release. */
@Composable
internal fun Pad(modifier: Modifier, colour: Color, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, press: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(if (down) colour else colour.copy(alpha = 0.7f))
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); down = true; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); press(); waitForUpOrCancellation(); down = false } },
        contentAlignment = Alignment.Center,
    ) { if (icon != null) Icon(icon, label, Modifier.size(48.dp), tint = Color.White) else Text(label, color = Color.White, style = MaterialTheme.typography.displaySmall) }
}

/** Gyroscope turns become aiming, gravity becomes tilt; only while the game is on screen. */
@Composable
internal fun Sensing(type: Int, raise: Boolean = false, player: Int = 0, send: (Input) -> Unit = BackpackService::play) {
    val context = LocalContext.current
    DisposableEffect(type, player) {
        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sensors.getDefaultSensor(type)
        var last = 0L
        var down = false
        var peak = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                if (type == Sensor.TYPE_GRAVITY && raise) {
                    // Pointing at the floor: the top of the phone down, gravity along -y. Raised: anything well above that.
                    val now = if (e.values[1] < -7f) true else if (e.values[1] > -3f) false else down
                    if (now != down) { down = now; send(if (now) Input.Down(player) else Input.Up(player)) }
                    return
                }
                if (type == Sensor.TYPE_GRAVITY) return send(Input.Tilt(e.values[0], e.values[1], player))
                if (type == Sensor.TYPE_LINEAR_ACCELERATION) {
                    // Each push counts once: from its peak, not for every reading.
                    val a = kotlin.math.sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                    if (a > peak) peak = a else if (peak > 4f && a < peak / 2) { send(Input.Shake(player, peak)); peak = 0f }
                    return
                }
                if (last != 0L) { val dt = (e.timestamp - last) / 1e9f; send(Input.Aim(e.values[2] * dt, e.values[0] * dt, player)) }
                last = e.timestamp
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sensors.unregisterListener(listener) }
    }
}

/** Over the controls: the intro card, the countdown, and confetti at the end. */
@Composable
private fun StageLayer(game: LiveGames, stage: Stage, vsPhone: Boolean, card: Boolean = true) {
    val context = LocalContext.current
    when (stage.step) {
        // Without the card, the rules are on the backpack only; it starts by itself, or now with this.
        Stage.Step.INTRO -> if (!card) Box(Modifier.fillMaxSize().padding(bottom = 24.dp), contentAlignment = Alignment.BottomCenter) {
            Button({ BackpackService.play(Input.Start) }) { Text(tr(R.string.live_start)) }
        } else Box(Modifier.fillMaxSize().background(Color(0xE6101014)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
            Card(Modifier.padding(16.dp).fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(game.title(), style = MaterialTheme.typography.headlineSmall)
                    Text(game.hint(), style = MaterialTheme.typography.bodyLarge)
                    var known by remember { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(known, { known = it }); Text(tr(R.string.live_intro_skip))
                    }
                    Button({ if (known) knowGame(context, game); BackpackService.play(Input.Start) }, Modifier.fillMaxWidth()) { Text(tr(R.string.live_start)) }
                }
            }
        }
        Stage.Step.COUNTDOWN -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val pop = remember { Animatable(0f) }
            LaunchedEffect(stage.count) { pop.snapTo(1.8f); pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f)) }
            Text(if (stage.count > 0) "${stage.count}" else tr(R.string.live_go_now), color = Color.White, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.displayLarge, modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value })
        }
        Stage.Step.OVER -> OverBanner(stage, outcome(game, stage.result, vsPhone))
        Stage.Step.PLAYING -> {}
    }
}

/** Falling bits in the winner's colour; they do not take taps, so the controls still start the next match. */
@Composable
internal fun Confetti(winner: Int?) {
    val bits = remember(winner) { List(70) { floatArrayOf(Math.random().toFloat(), Math.random().toFloat(), 0.5f + Math.random().toFloat(), Math.random().toFloat()) } }
    val colours = if (winner != null && winner in PLAYER_COLOURS.indices) listOf(PLAYER_COLOURS[winner], Color.White, Color(0xFFFFD000)) else PLAYER_COLOURS
    val time by rememberInfiniteTransition(label = "confetti").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "fall")
    Canvas(Modifier.fillMaxSize()) {
        bits.forEachIndexed { i, (x, start, speed, wobble) ->
            val y = ((start + time * speed) % 1f) * size.height
            val dx = kotlin.math.sin((time * 6.28f * 2 + wobble * 6.28f).toDouble()).toFloat() * 14.dp.toPx()
            drawRect(colours[i % colours.size], Offset(x * size.width + dx, y), androidx.compose.ui.geometry.Size(7.dp.toPx(), 11.dp.toPx()))
        }
    }
}

private fun knownGames(context: Context) = context.getSharedPreferences("games", Context.MODE_PRIVATE).getStringSet("known", emptySet())!!
/** Whether the intro is worth showing for [game]. */
internal fun needsIntro(context: Context, game: LiveGames) = game.name !in knownGames(context)
private fun knowGame(context: Context, game: LiveGames) = context.getSharedPreferences("games", Context.MODE_PRIVATE).edit().putStringSet("known", knownGames(context) + game.name).apply()

/** Who the two sides are in [game]: their colours, as on the backpack. */
private fun side(game: LiveGames, player: Int) = tr(when (game) {
    LiveGames.CHECKERS -> if (player == 0) R.string.live_side_red else R.string.live_side_white
    LiveGames.GO -> if (player == 0) R.string.live_side_blue else R.string.live_side_white
    LiveGames.FOUR_IN_A_ROW -> if (player == 0) R.string.live_side_red else R.string.live_side_yellow
    LiveGames.TIC_TAC_TOE -> if (player == 0) R.string.live_side_x else R.string.live_side_o
    else -> listOf(R.string.live_side_red, R.string.live_side_blue, R.string.live_side_green, R.string.live_side_yellow)[player.coerceIn(0, 3)]
})

/** The banner at the end: who won, or that it is over. */
private fun outcome(game: LiveGames, result: Int?, vsPhone: Boolean): String {
    val solo = game == LiveGames.SIMON || game == LiveGames.COLOUR_WORDS || game == LiveGames.TARGETS || game == LiveGames.MAZE || game == LiveGames.STAR_SWARM || game == LiveGames.HOT_COLD
    return when {
        game == LiveGames.CANVAS || result == null || solo && result < 0 -> tr(R.string.live_over)
        result < 0 -> tr(R.string.live_draw)
        game.party || solo -> tr(R.string.party_player_wins, result + 1)
        vsPhone && game.canVsPhone -> tr(if (result == 0) R.string.live_news_won else R.string.live_phone_wins)
        else -> tr(R.string.live_side_wins, side(game, result))
    }
}

/** Slide a finger up and down: the bat goes where the finger is. The bar shows it, as high as on the backpack. */
@Composable
private fun SlidePad(player: Int, modifier: Modifier, send: (Input) -> Unit) {
    val colour = PLAYER_COLOURS[player]
    var at by remember { mutableFloatStateOf(0.5f) }
    var used by remember { mutableStateOf(false) }
    val led = remember { intArrayOf(-1) }
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(colour.copy(alpha = 0.25f)).pointerInput(player) {
        fun go(y: Float) {
            at = (y / size.height).coerceIn(0f, 1f); used = true
            val l = (at * 63).toInt()
            if (l != led[0]) { led[0] = l; send(Input.Touch(if (player == 0) 0 else 63, l, player)) }
        }
        awaitEachGesture {
            val down = awaitFirstDown(); go(down.position.y)
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                go(c.position.y); c.consume()
            }
        }
    }) {
        Canvas(Modifier.fillMaxSize()) {
            val h = size.height * 12 / 64; val w = size.width * 0.5f
            val y = (at * size.height - h / 2).coerceIn(0f, size.height - h)
            drawRoundRect(colour, Offset((size.width - w) / 2, y), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()))
        }
        if (!used) Text(tr(R.string.live_slide), color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp), style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * A thumb joystick: put a thumb down anywhere and drag; how far and which way from where it went down is how hard
 * the ball rolls. Let go and it stops pushing.
 */
@Composable
internal fun Stick(modifier: Modifier, colour: Color, player: Int = 0, send: (Input) -> Unit) {
    var centre by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var knob by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val reach = with(androidx.compose.ui.platform.LocalDensity.current) { 70.dp.toPx() }
    fun push(d: androidx.compose.ui.geometry.Offset) {
        val len = d.getDistance().coerceAtLeast(1f); val k = minOf(1f, len / reach)
        knob = d / len * minOf(len, reach)
        send(Input.Tilt(-d.x / len * k * GRAVITY, d.y / len * k * GRAVITY, player))
    }
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(colour.copy(alpha = 0.25f))
            .pointerInput(player) {
                awaitEachGesture {
                    val down = awaitFirstDown(); centre = down.position; knob = androidx.compose.ui.geometry.Offset.Zero
                    while (true) {
                        val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        push(c.position - down.position); c.consume()
                    }
                    centre = null; send(Input.Tilt(0f, 0f, player))
                }
            },
    ) {
        val c = centre
        if (c == null) Text(tr(R.string.live_stick), color = Color.White, modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium)
        else androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            drawCircle(colour.copy(alpha = 0.35f), reach, c)
            drawCircle(colour, reach / 2.5f, c + knob)
        }
    }
}

private const val GRAVITY = 9.8f
