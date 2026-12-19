package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Games
import dev.vibribbonee.backpackart.Pin
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.protocol.GameKey
import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.play.LiveGames
import dev.vibribbonee.backpackart.play.Setup
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun Games.title() = tr(if (this == Games.TETRIS) R.string.game_tetris else R.string.game_snake)

/**
 * Two kinds: the backpack's own games, with the phone as gamepad, and the phone's games, drawn LED by LED. While
 * either is on, covers wait.
 */
@Composable
internal fun GameTool(status: Status) {
    val pinned by BackpackService.pinned.collectAsState()
    val ready = status.link is LinkState.Ready
    val on = pinned as? Pin.Game
    val live = pinned as? Pin.Live
    var game by rememberSaveable { mutableStateOf(on?.game ?: Games.TETRIS) }
    var liveGame by rememberSaveable { mutableStateOf(live?.game) }
    var vsPhone by rememberSaveable { mutableStateOf(live?.setup?.vsPhone ?: true) }
    var tricky by rememberSaveable { mutableStateOf(live?.setup?.tricky ?: true) }
    val view = LocalView.current
    DisposableEffect(on != null || live != null) {
        view.keepScreenOn = on != null || live != null // a game is no time for the phone to lock
        onDispose { view.keepScreenOn = false }
    }

    PartyCard(ready)
    if (!ready) Hint(tr(R.string.these_run_on_the_backpack_so_they_need_o))
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Games.entries.forEach { g -> FilterChip(liveGame == null && game == g, { game = g; liveGame = null }, { Text(g.title()) }) }
        LiveGames.entries.filter { !it.hidden }.forEach { g -> FilterChip(liveGame == g, { liveGame = g }, { Text(g.title()) }) }
    }
    // Each game starts with its own default for the extra switch.
    LaunchedEffect(liveGame) { liveGame?.let { if (live?.game != it) tricky = it.tricksOn } }
    liveGame?.let { g -> return LiveTool(g, live, ready, vsPhone, tricky, { vsPhone = it }, { tricky = it }) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ BackpackService.pin(Pin.Game(game, System.currentTimeMillis())) }, Modifier.weight(1f), enabled = ready) {
            Text(if (on?.game == game) tr(R.string.start_over) else tr(R.string.game_play))
        }
        if (on != null) OutlinedButton({ BackpackService.press(GameKey.PAUSE) }) { Text(tr(R.string.game_pause)) }
    }
    if (on != null) {
        Gamepad(turn = on.game == Games.TETRIS)
        OutlinedButton({ BackpackService.pin(null) }, Modifier.fillMaxWidth()) { Text(tr(R.string.back_to_album_art)) }
    }
    Hint(tr(R.string.game_hint))
}

@Composable
private fun LiveTool(g: LiveGames, live: Pin.Live?, ready: Boolean, vsPhone: Boolean, tricky: Boolean, setVs: (Boolean) -> Unit, setTricky: (Boolean) -> Unit) {
    val playing = live?.game == g
    val context = androidx.compose.ui.platform.LocalContext.current
    var seats by rememberSaveable { mutableStateOf(live?.setup?.seats ?: 2) }
    var word by remember { mutableStateOf("") }
    var lifeScale by rememberSaveable { mutableStateOf(live?.setup?.scale ?: 2) }
    var faces by remember { mutableStateOf(live?.setup?.faces ?: emptyList()) }
    fun start(vs: Boolean = vsPhone, tr: Boolean = tricky, n: Int = seats) = BackpackService.pin(Pin.Live(g, Setup(vs, tr, needsIntro(context, g), players = if (g.party || g == LiveGames.EIGHTS) dev.vibribbonee.backpackart.party.PartyHost.players else 1, seats = n.coerceAtMost(g.seats),
        word = word.takeIf { g == LiveGames.HANGMAN && it.length >= 2 }, faces = if (g == LiveGames.LOOKOUT) faces else emptyList(), scale = lifeScale), System.currentTimeMillis()))
    Hint(g.hint())
    if (g.party) Hint(tr(R.string.party_game_hint))
    if (g == LiveGames.HANGMAN) SecretWord(word) { word = it }
    if (g == LiveGames.LOOKOUT) FacePicker(faces) { faces = it }
    if (g == LiveGames.LIFE) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.life_cell_size), Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow { listOf(1, 2, 4).forEachIndexed { i, n -> SegmentedButton(lifeScale == n, { lifeScale = n; if (playing) start() }, SegmentedButtonDefaults.itemShape(i, 3)) { Text("$n") } } }
    }
    if (g.seats > 2) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.live_players_here), Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow { (2..g.seats).forEachIndexed { i, n -> SegmentedButton(seats == n, { seats = n; if (playing) start(n = n) }, SegmentedButtonDefaults.itemShape(i, g.seats - 1)) { Text("$n") } } }
    }
    if (g.canVsPhone) SwitchRow(tr(R.string.live_vs_phone), vsPhone) { setVs(it); if (playing) start(vs = it) }
    if (g.hasTricks) SwitchRow(tr(when (g) { LiveGames.SIMON -> R.string.live_simon_hard; LiveGames.MAZE -> R.string.live_maze_hard; LiveGames.CANVAS -> R.string.live_canvas_place; else -> R.string.live_fake_outs }), tricky) { setTricky(it); if (playing) start(tr = it) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ start() }, Modifier.weight(1f)) { Text(if (playing) tr(R.string.start_over) else tr(R.string.game_play)) }
        if (playing) OutlinedButton({ BackpackService.pin(null) }) { Text(tr(R.string.back_to_album_art)) }
    }
    if (playing) LiveScreen(g, live!!.setup.vsPhone, { start() }, { BackpackService.pin(null) }, live.setup.seats)
    if (!ready) Hint(tr(R.string.live_without_backpack))
}

@Composable
private fun SwitchRow(label: String, on: Boolean, change: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f)); Switch(on, change)
}

/** A D-pad on the left and, for Tetris, the round turn button on the right, as on LOY PLAY's gamepad. */
@Composable
private fun Gamepad(turn: Boolean) = Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PadButton("▲", tr(R.string.game_up), GameKey.UP, repeat = false, size = 64)
        Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            PadButton("◀", tr(R.string.game_left), GameKey.LEFT, repeat = true, size = 64)
            PadButton("▶", tr(R.string.game_right), GameKey.RIGHT, repeat = true, size = 64)
        }
        PadButton("▼", tr(R.string.game_down), GameKey.DOWN, repeat = true, size = 64)
    }
    if (turn) PadButton("⟲", tr(R.string.game_turn), GameKey.TURN, repeat = false, size = 96)
}

/** Sends on touch, not on release, and again and again while held when [repeat]. */
@Composable
private fun PadButton(symbol: String, name: String, key: GameKey, repeat: Boolean, size: Int) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(size.dp)
            .semantics { contentDescription = name; role = Role.Button; onClick { BackpackService.press(key); true } }
            .pointerInput(key) {
                awaitEachGesture {
                    awaitFirstDown()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    BackpackService.press(key)
                    val held = if (repeat) scope.launch { delay(HOLD_MS); while (true) { BackpackService.press(key); delay(REPEAT_MS) } } else null
                    waitForUpOrCancellation()
                    held?.cancel()
                }
            },
    ) {
        Box(contentAlignment = Alignment.Center) { Text(symbol, style = MaterialTheme.typography.headlineMedium) }
    }
}

private const val HOLD_MS = 280L
private const val REPEAT_MS = 110L
