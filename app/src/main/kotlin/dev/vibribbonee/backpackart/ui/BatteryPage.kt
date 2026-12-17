package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Battery
import dev.vibribbonee.backpackart.BatteryTracker
import dev.vibribbonee.backpackart.PowerQuestion
import kotlin.math.roundToInt

internal fun Battery.summary(watts: Float?): String {
    if (!on) return "Off"
    val l = level ?: return "Say how full it is to start"
    val hours = watts?.let(::hoursLeft) ?: return "About ${(l * 100).roundToInt()}%"
    return "About ${(l * 100).roundToInt()}%, " + if (hours < 1) "less than an hour left" else "${if (hours > 48) "more than 48" else hours.roundToInt().toString()} hours left"
}

/** On the home screen, only while there is something to ask. */
@Composable
internal fun PowerAsk() {
    val context = LocalContext.current
    val tracker = remember { BatteryTracker.get(context) }
    val battery by tracker.battery.collectAsState()
    val question by tracker.question.collectAsState()
    if (!battery.on) return
    val q = question ?: return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when (q) {
                PowerQuestion.CHARGED -> "Did you charge the power bank?"
                PowerQuestion.GONE -> "Did the power bank run empty?"
                PowerQuestion.PHONE -> "Is your phone charging from the backpack's power bank?"
            }, style = MaterialTheme.typography.titleSmall)
            when (q) {
                PowerQuestion.CHARGED -> {
                    Text("Your answer keeps the estimate right.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ tracker.tell(1f) }) { Text("Yes, it is full") }
                        TextButton({ tracker.dismiss() }) { Text("No") }
                    }
                }
                PowerQuestion.GONE -> {
                    Text("The backpack disappeared. If it was empty, the app learns how much your panel really uses.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ tracker.tell(0f) }) { Text("Yes, empty") }
                        OutlinedButton({ tracker.dismiss() }) { Text("No, turned off") }
                    }
                }
                PowerQuestion.PHONE -> {
                    var always by remember { mutableStateOf(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ tracker.answerPhone(true, always) }) { Text("Yes") }
                        OutlinedButton({ tracker.answerPhone(false, always) }) { Text("No") }
                    }
                    Toggle("Do not ask again", null, always) { always = it }
                }
            }
        }
    }
}

@Composable
internal fun BatteryPage() {
    val context = LocalContext.current
    val tracker = remember { BatteryTracker.get(context) }
    val b by tracker.battery.collectAsState()
    val watts by tracker.watts.collectAsState()
    Toggle("Estimate the power bank", "The backpack cannot say how full it is, so the app works it out from brightness, pictures and time", b.on) { on -> tracker.change { it.copy(on = on) } }
    if (!b.on) return

    val level = b.level
    Text(b.summary(watts), style = MaterialTheme.typography.headlineSmall)
    if (level != null) LinearProgressIndicator({ level }, Modifier.fillMaxWidth())
    Hint(when {
        level == null -> "Charge it, then tap It is full."
        b.learned == 0 -> "A rough guess for now. It gets better each time you set the level, above all when it runs empty."
        else -> "Adjusted to your panel ${if (b.learned == 1) "once" else "${b.learned} times"}."
    })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ tracker.tell(1f) }) { Text("It is full") }
        OutlinedButton({ tracker.tell(0f) }) { Text("It ran empty") }
    }
    var setting by remember { mutableStateOf<Float?>(null) }
    val shown = setting ?: level ?: 1f
    Column {
        Text("Set the level: ${(shown * 100).roundToInt()}%")
        Slider(shown, { setting = it }, steps = 19, onValueChangeFinished = { setting?.let(tracker::tell); setting = null })
        Hint("For a power bank that shows how full it is.")
    }

    Heading("Your power bank")
    var mah by rememberSaveable { mutableStateOf(b.mah.toString()) }
    OutlinedTextField(mah, { v ->
        mah = v.filter { it in '0'..'9' }.take(6)
        mah.toIntOrNull()?.takeIf { it in 1000..200_000 }?.let { n -> tracker.change { it.copy(mah = n) } }
    }, Modifier.fillMaxWidth(), label = { Text("Size in mAh") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    Text("Your phone charges from it too")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        for ((i, o) in listOf("Ask me" to null, "Always" to true, "Never" to false).withIndex())
            SegmentedButton(b.phoneToo == o.second, { tracker.change { it.copy(phoneToo = o.second) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(o.first) }
    }
    Hint("The app then takes off what your phone took in. It only counts while the backpack is connected and the phone charges by cable.")
    Toggle("Warn me when it gets low", "A notification at 20% and at 10%", b.warn) { on -> tracker.change { it.copy(warn = on) } }
    if (b.learned > 0) TextButton({ tracker.change { it.copy(scale = 1f, learned = 0) } }) { Text("Forget what was learned") }
}
