package dev.vibribbonee.backpackart.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.R
import dev.vibribbonee.backpackart.play.FallingSand
import dev.vibribbonee.backpackart.play.Grain
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.tr

/**
 * The sand box's controls: the backpack's picture to pour on with a finger (it keeps pouring while held), the grains to
 * pour, three pen sizes and a button that empties the box.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SandPad(frame: IntArray?, send: (Input) -> Unit) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    var picked by remember { mutableIntStateOf(0) }
    var penSize by remember { mutableIntStateOf(1) }
    val image = remember(frame) { frame?.let { f -> Bitmap.createBitmap(IntArray(64 * 64) { f[it] or 0xFF000000.toInt() }, 64, 64, Bitmap.Config.ARGB_8888).asImageBitmap() } }
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Box(Modifier.size(side).background(Color.Black).border(1.dp, Color(0x55FFFFFF)).pointerInput(Unit) {
            fun at(o: Offset) = Input.Touch((o.x / size.width * 64).toInt().coerceIn(0, 63), (o.y / size.height * 64).toInt().coerceIn(0, 63))
            awaitEachGesture {
                val first = awaitFirstDown()
                send(Input.Down(0)); send(at(first.position))
                var last = at(first.position)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull() ?: break
                    if (!c.pressed) break
                    val now = at(c.position)
                    if (now != last) { send(now); last = now }
                    c.consume()
                }
                send(Input.Up(0))
            }
        }) {
            image?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None) }
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Grain.pens.forEachIndexed { i, g -> GrainChip(g.label(), Color(g.colour or 0xFF000000.toInt()), picked == i) { picked = i; send(Input.Button(0, i)) } }
        GrainChip(tr(R.string.sand_eraser), Color.Black, picked == FallingSand.ERASER) { picked = FallingSand.ERASER; send(Input.Button(0, FallingSand.ERASER)) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(R.string.sand_small, R.string.sand_medium, R.string.sand_large).forEachIndexed { i, res ->
            FilterChip(penSize == i, { penSize = i; send(Input.Button(0, FallingSand.SIZES + i)) }, { Text(tr(res)) })
        }
        Spacer(Modifier.weight(1f))
        TextButton({ send(Input.Button(0, FallingSand.CLEAR)) }) { Text(tr(R.string.sand_clear)) }
    }
}

@Composable
private fun GrainChip(name: String, colour: Color, chosen: Boolean, pick: () -> Unit) = FilterChip(
    chosen, pick, { Text(name) },
    leadingIcon = { Box(Modifier.size(14.dp).clip(CircleShape).background(colour).border(1.dp, Color(0x88FFFFFF), CircleShape)) },
    colors = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedLabelColor = Color.Black, selectedContainerColor = Color.White),
)

@Composable
private fun Grain.label() = tr(when (this) {
    Grain.SAND -> R.string.sand_sand; Grain.WATER -> R.string.sand_water; Grain.WALL -> R.string.sand_wall; Grain.PLANT -> R.string.sand_plant
    Grain.FIRE -> R.string.sand_fire; Grain.OIL -> R.string.sand_oil; Grain.SALT -> R.string.sand_salt; Grain.LAVA -> R.string.sand_lava
    Grain.ICE -> R.string.sand_ice; Grain.GUNPOWDER -> R.string.sand_gunpowder; Grain.SPOUT -> R.string.sand_spout; Grain.TORCH -> R.string.sand_torch
    Grain.STEAM -> R.string.sand_steam; Grain.STONE -> R.string.sand_stone; Grain.EMPTY -> R.string.sand_eraser
})
