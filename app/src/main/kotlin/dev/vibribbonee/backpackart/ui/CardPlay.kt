package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.play.Eights
import dev.vibribbonee.backpackart.play.Hand
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.cardColour
import dev.vibribbonee.backpackart.play.cardNumber
import dev.vibribbonee.backpackart.tr

private val NAMES = listOf(R.string.live_red, R.string.live_blue, R.string.live_green, R.string.live_yellow)
private fun cardColor(c: Int) = Color(Eights.CARD_COLOURS[c] or 0xFF000000.toInt())

/** Your own cards: tap one that can go, or draw. On a shared phone, the hand hides between goes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardHand(hand: Hand?, player: Int, send: (Input) -> Unit) {
    if (hand == null) return
    val who = tr(NAMES[hand.turn])
    if (!hand.shown) return Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(PLAYER_COLOURS[hand.turn]).clickable { send(Input.Button(player, Eights.SHOW)) }, contentAlignment = Alignment.Center) {
        Text(tr(R.string.cards_pass_to, who), color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(24.dp))
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (hand.myTurn) tr(R.string.cards_your_go) else tr(R.string.cards_waiting, who), color = Color.White, style = MaterialTheme.typography.titleLarge)
        if (hand.choosing) {
            Text(tr(R.string.cards_pick_colour), color = Color.White)
            for (row in 0..1) Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (k in 0..1) { val c = row * 2 + k; Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(cardColor(c)).clickable { send(Input.Button(player, Eights.CHOOSE + c)) }) }
            }
            return@Column
        }
        FlowRow(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            hand.cards.forEachIndexed { i, c ->
                val ok = hand.playable.getOrElse(i) { false }
                Box(
                    Modifier.size(64.dp, 92.dp).alpha(if (ok || !hand.myTurn) 1f else 0.35f).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(4.dp)
                        .clip(RoundedCornerShape(7.dp)).background(cardColor(cardColour(c))).then(if (ok) Modifier.border(3.dp, Color.White, RoundedCornerShape(7.dp)) else Modifier)
                        .clickable(enabled = ok) { send(Input.Button(player, i)) },
                    contentAlignment = Alignment.Center,
                ) { Text("${cardNumber(c)}", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold) }
            }
        }
        Button({ send(Input.Button(player, Eights.DRAW)) }, Modifier.fillMaxWidth().height(56.dp), enabled = hand.myTurn) {
            Text(if (hand.playable.any { it }) tr(R.string.cards_draw_or_pass) else tr(R.string.cards_draw))
        }
    }
}
