package dev.vibribbonee.backpackart.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.DayBrightness
import dev.vibribbonee.backpackart.DayPoint
import dev.vibribbonee.backpackart.DayShape
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.SettingsStore
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
internal fun timeText(minute: Int): String {
    val pattern = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    return LocalTime.of(minute / 60 % 24, minute % 60).format(DateTimeFormatter.ofPattern(pattern))
}

internal fun levelText(level: Int) = if (level == 0) "Dark" else "$level"

private fun minuteNow() = LocalTime.now().let { it.hour * 60 + it.minute }

/** The minute of the day, kept up to date. */
@Composable
internal fun nowMinute(): Int = produceState(minuteNow()) { while (true) { value = minuteNow(); delay(5000) } }.value

/** Brightness through the day: a curve to drag, and the same points as a list for exact times. */
@Composable
internal fun DayPage(s: Settings, store: SettingsStore) {
    val now = nowMinute()
    var editing by remember { mutableStateOf<DayPoint?>(null) }
    fun set(d: DayBrightness) = store.update { it.copy(day = d) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Toggle("Follow the time of day", "The slider on the home screen still works. It holds until your next time point", s.dayOn) { on -> store.update { it.copy(dayOn = on) } }
        DayCurve(s.day, now, ::set)
        Hint("Drag a point to change it. Tap an empty spot to add one.")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            DayShape.entries.forEachIndexed { i, shape ->
                SegmentedButton(s.day.shape == shape, { set(s.day.copy(shape = shape)) }, SegmentedButtonDefaults.itemShape(i, DayShape.entries.size)) {
                    Text(when (shape) { DayShape.SMOOTH -> "Smooth"; DayShape.STRAIGHT -> "Straight"; DayShape.STEPS -> "Steps" })
                }
            }
        }
        Column {
            Heading("Time points")
            for (p in s.day.points) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ editing = p }, contentPadding = PaddingValues(0.dp)) { Text(timeText(p.minute)) }
                var level by remember(p) { mutableFloatStateOf(p.level.toFloat()) }
                Slider(level, { level = it }, Modifier.weight(1f).padding(horizontal = 8.dp), valueRange = 0f..15f, steps = 14,
                    onValueChangeFinished = { set(s.day.with(p.copy(level = level.roundToInt()))) })
                Text(levelText(level.roundToInt()), Modifier.width(40.dp))
                TextButton({ set(s.day.copy(points = s.day.points - p)) }, enabled = s.day.points.size > 1) { Text("Remove") }
            }
            TextButton({ editing = DayPoint(-1, s.day.levelAt(now)) }, enabled = s.day.points.size < DayBrightness.MAX_POINTS) { Text("Add a time") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Heading("Start from an example")
            Hint("This replaces your points.")
            for ((name, points) in listOf("Bright by day, dim at night" to DayBrightness.DAYLIGHT, "Only dim in the evening" to DayBrightness.EVENING, "Dark from 23:00 to early morning" to DayBrightness.NIGHT_OFF))
                OutlinedButton({ set(s.day.copy(points = points)) }, Modifier.fillMaxWidth(), enabled = s.day.points != points) { Text(name) }
        }
    }
    editing?.let { p ->
        PickTime(if (p.minute < 0) now else p.minute, { editing = null }) { minute ->
            editing = null
            set((if (p.minute < 0) s.day else s.day.copy(points = s.day.points - p)).with(p.copy(minute = minute)))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickTime(start: Int, close: () -> Unit, pick: (Int) -> Unit) {
    val state = rememberTimePickerState(start / 60, start % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = close,
        text = { TimePicker(state) },
        confirmButton = { TextButton({ pick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
private fun DayCurve(saved: DayBrightness, now: Int, save: (DayBrightness) -> Unit) {
    var day by remember(saved) { mutableStateOf(saved) }
    val current by rememberUpdatedState(save)
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val marker = MaterialTheme.colorScheme.tertiary
    Column {
        Text("Now, ${timeText(now)}: ${levelText(day.levelAt(now))}", style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(200.dp).padding(vertical = 12.dp)
            .semantics { contentDescription = "Brightness through the day. Use the list below to change it." }
            .pointerInput(saved) {
                val edge = 10.dp.toPx(); val reach = 28.dp.toPx()
                fun minute(x: Float) = ((x - edge) / (size.width - 2 * edge) * DayBrightness.DAY / DayBrightness.SNAP).roundToInt().times(DayBrightness.SNAP).coerceIn(0, DayBrightness.DAY - 1)
                fun level(y: Float) = ((1 - (y - edge) / (size.height - 2 * edge)) * DayBrightness.MAX).roundToInt().coerceIn(0, DayBrightness.MAX)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val at = down.position
                    fun away(p: DayPoint) = (Offset(edge + (size.width - 2 * edge) * p.minute / DayBrightness.DAY, edge + (size.height - 2 * edge) * (1 - p.level / 15f)) - at).getDistance()
                    val held = day.points.indices.minByOrNull { away(day.points[it]) }?.takeIf { away(day.points[it]) < reach }
                    if (held != null) down.consume() // otherwise the page scrolls
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (c.changedToUp()) {
                            if (held != null) { if (day != saved) current(day) }
                            else if ((c.position - at).getDistance() < viewConfiguration.touchSlop && day.points.size < DayBrightness.MAX_POINTS)
                                current(day.with(DayPoint(minute(at.x), level(at.y))))
                            c.consume()
                            break
                        }
                        if (!c.pressed || held == null && c.isConsumed) { if (held != null) day = saved; break }
                        if (held != null && (c.position - at).getDistance() > viewConfiguration.touchSlop / 2) {
                            day = day.moved(held, minute(c.position.x), level(c.position.y)); c.consume()
                        }
                    }
                }
            },
        ) {
            val edge = 10.dp.toPx()
            val w = size.width - 2 * edge; val h = size.height - 2 * edge
            fun x(m: Float) = edge + w * m / DayBrightness.DAY
            fun y(l: Float) = edge + h * (1 - l / 15f)
            for (l in listOf(0f, 5f, 10f, 15f)) drawLine(grid, Offset(edge, y(l)), Offset(edge + w, y(l)), 1.dp.toPx())
            for (m in 0..4) drawLine(grid, Offset(x(m * 360f), edge), Offset(x(m * 360f), edge + h), 1.dp.toPx())
            val path = Path()
            for (m in 0..DayBrightness.DAY step 3) {
                val v = y(day.at(minOf(m, DayBrightness.DAY - 1).toFloat()))
                if (m == 0) path.moveTo(x(0f), v) else path.lineTo(x(m.toFloat()), v)
            }
            drawPath(path, line, style = Stroke(3.dp.toPx()))
            drawLine(marker, Offset(x(now.toFloat()), edge), Offset(x(now.toFloat()), edge + h), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            for (p in day.points) drawCircle(line, 8.dp.toPx(), Offset(x(p.minute.toFloat()), y(p.level.toFloat())))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (m in listOf(0, 360, 720, 1080, 1439)) Text(timeText(m), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
