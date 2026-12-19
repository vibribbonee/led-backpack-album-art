package dev.vibribbonee.backpackart.ui

import android.hardware.Sensor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.vibribbonee.backpackart.play.CANVAS_COLOURS
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.party.PartyGuest
import dev.vibribbonee.backpackart.party.PartyHost
import dev.vibribbonee.backpackart.play.Controls
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.LiveGames
import dev.vibribbonee.backpackart.play.News
import dev.vibribbonee.backpackart.play.Stage
import dev.vibribbonee.backpackart.tr

/** On the games page: let friends join this phone's backpack, or join a friend's. */
@Composable
internal fun PartyCard(ready: Boolean) {
    val context = LocalContext.current
    val open by PartyHost.open.collectAsState()
    val joined by PartyHost.joined.collectAsState()
    var joining by remember { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(R.string.party_title), style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.party_let_join), Modifier.weight(1f))
                Switch(open, { if (it) runCatching { PartyHost.start(context) } else PartyHost.stop() }, enabled = ready || open)
            }
            if (open) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (p in 0..PartyHost.MAX_GUESTS) {
                        val here = p == 0 || p in joined
                        Box(Modifier.size(28.dp).clip(CircleShape).background(if (here) PLAYER_COLOURS[p] else Color(0x33808080)), contentAlignment = Alignment.Center) {
                            Text("${p + 1}", color = Color.White)
                        }
                    }
                    Text(if (joined.isEmpty()) tr(R.string.party_waiting) else tr(R.string.party_count, joined.size + 1), Modifier.padding(start = 4.dp))
                }
                Hint(tr(R.string.party_how))
                val link by PartyHost.link.collectAsState()
                link?.let { url ->
                    Hint(tr(R.string.party_scan, url))
                    QrBox(url, Modifier.size(180.dp).align(Alignment.CenterHorizontally))
                    OutlinedButton({ dev.vibribbonee.backpackart.image.QrPicture.draw(url, 64, 64)?.let { dev.vibribbonee.backpackart.BackpackService.pin(dev.vibribbonee.backpackart.Pin.Picture(it)) } }, Modifier.fillMaxWidth(), enabled = ready) {
                        Text(tr(R.string.party_qr_on_backpack))
                    }
                }
                val address by PartyHost.address.collectAsState()
                address?.let { Hint(tr(R.string.party_address_here, it)) }
            }
            TextButton({ joining = true }) { Text(tr(R.string.party_join)) }
        }
    }
    if (joining) GuestScreen { joining = false }
}

/** A phone that joined someone's party: find them, then be a controller. */
@Composable
private fun GuestScreen(close: () -> Unit) = Dialog(
    { PartyGuest.leave(); PartyGuest.stopLooking(); close() },
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(Unit) {
        PartyGuest.look(context); view.keepScreenOn = true
        onDispose { PartyGuest.leave(); PartyGuest.stopLooking(); view.keepScreenOn = false }
    }
    val state by PartyGuest.state.collectAsState()
    val player by PartyGuest.player.collectAsState()
    Surface(Modifier.fillMaxSize(), color = Color(0xFF101014), contentColor = Color.White) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (player >= 0) tr(R.string.party_you_are, player + 1) else tr(R.string.party_join), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    color = if (player >= 0) PLAYER_COLOURS[player] else Color.White)
                TextButton({ PartyGuest.leave(); close() }) { Text("✕", color = Color.White, style = MaterialTheme.typography.titleLarge) }
            }
            when (state) {
                PartyGuest.State.LOOKING, PartyGuest.State.FULL, PartyGuest.State.LOST -> Finder(state)
                PartyGuest.State.JOINING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                PartyGuest.State.JOINED -> Controller(player)
            }
        }
    }
}

@Composable
private fun Finder(state: PartyGuest.State) {
    val context = LocalContext.current
    val hosts by PartyGuest.hosts.collectAsState()
    if (state == PartyGuest.State.FULL) Text(tr(R.string.party_full), color = Color(0xFFFF8080))
    if (state == PartyGuest.State.LOST) Text(tr(R.string.party_lost), color = Color(0xFFFF8080))
    Text(tr(R.string.party_finding))
    for (h in hosts) Button({ PartyGuest.join(h) }, Modifier.fillMaxWidth().height(56.dp)) { Text(h.name.removePrefix("Backpack Art ")) }
    if (hosts.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
    TextButton({ PartyGuest.look(context) }) { Text(tr(R.string.party_look_again)) }
    // For networks that hide phones from each other's search: the host's address, from its party card.
    var address by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(address, { address = it.trim() }, Modifier.weight(1f), singleLine = true, label = { Text(tr(R.string.party_address)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        val parts = address.split(':')
        OutlinedButton({ PartyGuest.join(parts[0], parts[1].toInt()) }, enabled = parts.size == 2 && parts[1].toIntOrNull() != null) { Text(tr(R.string.party_go)) }
    }
}

/** The buttons for the game on the backpack, sending to the host instead of to our own game. */
@Composable
private fun Controller(player: Int) {
    val name by PartyGuest.game.collectAsState()
    val stage by PartyGuest.stage.collectAsState()
    val feedback by PartyGuest.feedback.collectAsState()
    val game = name?.let { n -> LiveGames.entries.firstOrNull { it.name == n } }
    val colour = PLAYER_COLOURS[player]
    if (game == null) return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(tr(R.string.party_wait_for_game), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall)
    }
    Text(game.title(), style = MaterialTheme.typography.headlineSmall)
    Text(listOfNotNull(feedback?.let { tr(R.string.party_score, it.score) }, feedback?.news?.let(::newsText)).joinToString("  ·  "),
        style = MaterialTheme.typography.titleMedium, color = if (feedback?.news == News.POINT || feedback?.news == News.WON) Color(0xFF60FF80) else Color.White)
    Box(Modifier.fillMaxSize()) {
        val send = PartyGuest::send
        val m = Modifier.fillMaxSize()
        when {
            stage.step == Stage.Step.INTRO -> Column(m, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(game.hint(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(12.dp)); Text(tr(R.string.party_host_starts), color = Color.Gray)
            }
            game.controls == Controls.DRAW -> { val f by PartyGuest.frame.collectAsState(); DrawPad(player, f, feedback?.news == News.READY || feedback?.news == News.HOLD, send) }
            game.controls == Controls.AIM -> { Sensing(Sensor.TYPE_GYROSCOPE, player = player, send = send); Pad(m, colour, "◎") { send(Input.Button(player, 0)) } }
            game.controls == Controls.STICK -> Stick(m, colour, player, send)
            game.controls == Controls.PHOTO -> PhotoPad(player, colour, send)
            game.controls == Controls.CARDS -> { val h by PartyGuest.hand.collectAsState(); CardHand(h, player, send) }
            game.controls == Controls.TILT -> { Sensing(Sensor.TYPE_GRAVITY, player = player, send = send); Pad(m, colour.copy(alpha = 0.5f), tr(R.string.live_tilt)) {} }
            game.controls == Controls.SHAKE -> { Sensing(Sensor.TYPE_LINEAR_ACCELERATION, player = player, send = send); Pad(m, colour, tr(R.string.live_shake_now)) {} }
            game.controls == Controls.RAISE -> { Sensing(Sensor.TYPE_GRAVITY, raise = true, player = player, send = send); Pad(m, colour.copy(alpha = 0.5f), tr(R.string.live_raise_now)) {} }
            // Two-player duels: a joined phone is the second player, held as one big button.
            game.controls == Controls.HALVES && player == 1 -> HoldPad(m, colour) { down -> send(if (down) Input.Down(player) else Input.Up(player)) }
            else -> Box(m, contentAlignment = Alignment.Center) { Text(tr(R.string.party_host_plays), textAlign = TextAlign.Center) }
        }
        if (stage.step == Stage.Step.COUNTDOWN) Box(m.background(Color(0xAA000000)), contentAlignment = Alignment.Center) {
            Text(if (stage.count > 0) "${stage.count}" else tr(R.string.live_go_now), style = MaterialTheme.typography.displayLarge)
        }
        if (stage.step == Stage.Step.OVER) {
            Confetti(stage.result)
            val r = stage.result
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xEE000000)) {
                    Text(when { r == null || r < 0 -> tr(R.string.live_over); r == player -> tr(R.string.live_news_won); else -> tr(R.string.party_player_wins, r + 1) },
                        color = Color.White, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
                }
            }
        }
    }
}

private fun newsText(n: News) = when (n) {
    News.NONE -> null
    News.HOLD -> tr(R.string.live_news_hold)
    News.READY -> tr(R.string.live_news_ready)
    News.POINT -> tr(R.string.live_news_point)
    News.EARLY -> tr(R.string.live_news_early)
    News.MISSED -> tr(R.string.live_news_missed)
    News.WON -> tr(R.string.live_news_won)
    News.LOST -> tr(R.string.live_news_lost)
}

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
 * Draw on the backpack's picture with a finger; every pixel crossed goes out as a touch, so fast strokes leave no
 * gaps. The colours along the bottom pick what [player] draws with.
 */
@Composable
internal fun DrawPad(player: Int, frame: IntArray?, place: Boolean, send: (Input) -> Unit) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    var picked by remember(player) { mutableIntStateOf(player.coerceIn(0, 3)) }
    val image = remember(frame) { frame?.let { f -> android.graphics.Bitmap.createBitmap(IntArray(64 * 64) { f[it] or 0xFF000000.toInt() }, 64, 64, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap() } }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Box(Modifier.size(side).background(Color.Black).border(1.dp, Color(0x55FFFFFF))
            .pointerInput(player) {
                fun cell(o: androidx.compose.ui.geometry.Offset) = Pair((o.x / size.width * 64).toInt().coerceIn(0, 63), (o.y / size.height * 64).toInt().coerceIn(0, 63))
                awaitEachGesture {
                    val first = awaitFirstDown()
                    var last = cell(first.position)
                    send(Input.Touch(last.first, last.second, player))
                    if (place) return@awaitEachGesture // one pixel a go
                    while (true) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        val now = cell(c.position)
                        if (now != last) {
                            // Every pixel between the last one and this one.
                            val n = maxOf(kotlin.math.abs(now.first - last.first), kotlin.math.abs(now.second - last.second))
                            for (k in 1..n) send(Input.Touch(last.first + (now.first - last.first) * k / n, last.second + (now.second - last.second) * k / n, player))
                            last = now
                        }
                        c.consume()
                    }
                }
            }) {
            image?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None) }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        CANVAS_COLOURS.forEachIndexed { i, c ->
            Box(Modifier.size(if (i == picked) 34.dp else 26.dp).clip(CircleShape).background(Color(c or 0xFF000000.toInt()))
                .border(2.dp, if (i == picked) Color.White else Color(0x55FFFFFF), CircleShape)
                .clickable { picked = i; send(Input.Button(player, i)) })
        }
    }
    LaunchedEffect(player) { send(Input.Button(player, picked)) }
}

/** A QR code drawn by the phone, dark on white with a quiet border. */
@Composable
internal fun QrBox(text: String, modifier: Modifier) {
    val q = remember(text) { dev.vibribbonee.backpackart.image.Qr.of(text) } ?: return
    androidx.compose.foundation.Canvas(modifier.background(Color.White).padding(12.dp)) {
        val m = size.minDimension / q.size
        for (y in 0 until q.size) for (x in 0 until q.size) if (q[x, y])
            drawRect(Color.Black, androidx.compose.ui.geometry.Offset(x * m, y * m), androidx.compose.ui.geometry.Size(m + 0.5f, m + 0.5f))
    }
}
