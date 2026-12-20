package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Games
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.play.LiveGames
import dev.vibribbonee.backpackart.tr

/** Things to open, two to a row. */
@Composable
internal fun <T> TileGrid(items: List<T>, tile: @Composable (T, Modifier) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    for (row in items.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (item in row) tile(item, Modifier.weight(1f))
        if (row.size == 1) Spacer(Modifier.weight(1f))
    }
}

/** A tile: a big symbol, a name, and a line about it. [on] marks the one running now. */
@Composable
internal fun HubTile(symbol: String, title: String, detail: String, modifier: Modifier, on: Boolean = false, open: () -> Unit) {
    val colours = if (on) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors()
    Card(open, modifier.heightIn(min = 112.dp), colors = colours) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(symbol, fontSize = 28.sp)
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A game in the Play tab: one of the backpack's own, or one the phone draws. Saved by [key]. */
internal sealed interface GameChoice {
    val key: String
    data class Own(val game: Games) : GameChoice { override val key get() = "own:" + game.name }
    data class Live(val game: LiveGames) : GameChoice { override val key get() = "live:" + game.name }

    companion object {
        fun of(key: String?): GameChoice? = when {
            key == null -> null
            key.startsWith("own:") -> Games.entries.firstOrNull { it.name == key.removePrefix("own:") }?.let(::Own)
            key.startsWith("live:") -> LiveGames.entries.firstOrNull { it.name == key.removePrefix("live:") }?.let(::Live)
            else -> null
        }
    }
}

internal fun GameChoice.title() = when (this) { is GameChoice.Own -> game.title(); is GameChoice.Live -> game.title() }

private enum class Shelf(val res: Int) { TOYS(R.string.play_toys), FACE(R.string.play_face), PARTY(R.string.play_party), BOARD(R.string.play_board), SOLO(R.string.play_solo), BACKPACK(R.string.play_backpack) }

private fun LiveGames.shelf() = when {
    party -> Shelf.PARTY
    this == LiveGames.SAND || this == LiveGames.LIFE -> Shelf.TOYS
    controls == dev.vibribbonee.backpackart.play.Controls.HALVES || this == LiveGames.CYCLES -> Shelf.FACE
    controls == dev.vibribbonee.backpackart.play.Controls.TOUCH || this == LiveGames.EIGHTS || this == LiveGames.SEA_BATTLE -> Shelf.BOARD
    else -> Shelf.SOLO
}

private fun LiveGames.symbol() = when (this) {
    LiveGames.REACTION -> "⚡"; LiveGames.QUICK_DRAW -> "🤠"; LiveGames.TUG_OF_WAR -> "🪢"; LiveGames.CYCLES -> "🏍️"
    LiveGames.TIC_TAC_TOE -> "⭕"; LiveGames.FOUR_IN_A_ROW -> "🔴"; LiveGames.SIMON -> "🟢"; LiveGames.COLOUR_WORDS -> "🎨"
    LiveGames.TARGETS -> "🎯"; LiveGames.MAZE -> "🌀"; LiveGames.REVERSI -> "⚫"; LiveGames.CHECKERS -> "🏁"; LiveGames.GO -> "⚪"
    LiveGames.DOTS_AND_BOXES -> "🔲"; LiveGames.SHOOTING_RANGE -> "🔫"; LiveGames.SHAKE_RACE -> "📳"; LiveGames.RAISE_DRAW -> "🙋"
    LiveGames.CANVAS -> "🖍️"; LiveGames.TILE_HOP -> "🟦"; LiveGames.CODE_BREAKER -> "🔐"; LiveGames.WORD_GUESS -> "🔤"
    LiveGames.HANGMAN -> "❓"; LiveGames.LOOKOUT -> "🔍"; LiveGames.COLOUR_HUNT -> "📷"; LiveGames.EVENING -> "🌙"
    LiveGames.SPOT_THE_DIFFERENCE -> "👀"; LiveGames.MEMORY -> "🃏"; LiveGames.PIXEL_GUESS -> "🖼️"; LiveGames.SLIDING_PUZZLE -> "🧩"; LiveGames.EFFECT -> "✨"; LiveGames.SIGNS -> "🚲"; LiveGames.WHACK -> "🔨"; LiveGames.RHYTHM -> "🥁"; LiveGames.CHAIRS -> "🪑"; LiveGames.MIRROR -> "🪞"
    LiveGames.LIFE -> "🦠"; LiveGames.EIGHTS -> "🎴"; LiveGames.SEA_BATTLE -> "🚢"; LiveGames.SAND -> "🏖️"
}

private fun LiveGames.players() = when {
    party -> tr(R.string.play_everyones_phone)
    this == LiveGames.RHYTHM -> tr(R.string.play_on_one_phone, seats)
    this == LiveGames.SAND -> tr(R.string.play_sand)
    this == LiveGames.LIFE -> tr(R.string.play_life)
    minSeats == 1 && seats > 1 -> tr(R.string.play_alone_or_turns, seats)
    seats > 2 -> tr(R.string.play_on_one_phone, seats)
    canVsPhone -> tr(R.string.play_vs_phone_or_two)
    shelf() == Shelf.FACE -> tr(R.string.play_two_on_one_phone)
    else -> tr(R.string.play_one_player)
}

/** Every game, on shelves by how it is played, and the party switch for games on everyone's phone. */
@Composable
internal fun PlayHub(status: Status, open: (GameChoice) -> Unit) {
    val pinned by BackpackService.pinned.collectAsState()
    for (shelf in Shelf.entries) {
        Heading(tr(shelf.res))
        // Joining phones belongs with the games that need them.
        if (shelf == Shelf.PARTY) PartyCard(status.link is dev.vibribbonee.backpackart.ble.LinkState.Ready)
        if (shelf == Shelf.BACKPACK) {
            TileGrid(Games.entries) { g, m ->
                HubTile(if (g == Games.TETRIS) "🧱" else "🐍", g.title(), tr(R.string.play_on_the_backpack), m, on = (pinned as? dev.vibribbonee.backpackart.Pin.Game)?.game == g) { open(GameChoice.Own(g)) }
            }
        } else TileGrid(LiveGames.entries.filter { !it.hidden && it.shelf() == shelf }) { g, m ->
            HubTile(g.symbol(), g.title(), g.players(), m, on = (pinned as? dev.vibribbonee.backpackart.Pin.Live)?.game == g) { open(GameChoice.Live(g)) }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { dev.vibribbonee.backpackart.SettingsStore.get(context) }
    val s by store.flow.collectAsState()
    Toggle(tr(R.string.how_to_on_phone), tr(R.string.how_to_on_phone_detail), s.phoneHowTo) { on -> store.update { it.copy(phoneHowTo = on) } }
    Toggle(tr(R.string.game_sounds), tr(R.string.game_sounds_detail), s.gameSounds) { on -> store.update { it.copy(gameSounds = on) } }
}

/** A game's own page. */
@Composable
internal fun GamePage(choice: GameChoice, status: Status) = when (choice) {
    is GameChoice.Own -> BackpackGamePage(choice.game, status)
    is GameChoice.Live -> LiveGamePage(choice.game, status)
}
