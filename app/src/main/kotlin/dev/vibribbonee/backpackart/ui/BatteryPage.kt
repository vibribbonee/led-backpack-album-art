package dev.vibribbonee.backpackart.ui

import dev.vibribbonee.backpackart.tr
import dev.vibribbonee.backpackart.R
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
    if (!on) return tr(R.string.off)
    val l = level ?: return tr(R.string.say_how_full_it_is_to_start)
    val hours = watts?.let(::hoursLeft) ?: return tr(R.string.about, (l * 100).roundToInt())
    return tr(R.string.about_2, (l * 100).roundToInt()) + if (hours < 1) tr(R.string.less_than_an_hour_left) else if (hours > 48) tr(R.string.more_than_48_hours_left) else tr(R.string.hours_left, hours.roundToInt())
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
                PowerQuestion.CHARGED -> tr(R.string.did_you_charge_the_power_bank)
                PowerQuestion.GONE -> tr(R.string.did_the_power_bank_run_empty)
                PowerQuestion.PHONE -> tr(R.string.is_your_phone_charging_from_the_backpack)
            }, style = MaterialTheme.typography.titleMedium)
            when (q) {
                PowerQuestion.CHARGED -> {
                    Text(tr(R.string.your_answer_keeps_the_estimate_right))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ tracker.tell(1f) }) { Text(tr(R.string.yes_it_is_full)) }
                        TextButton({ tracker.dismiss() }) { Text(tr(R.string.no)) }
                    }
                }
                PowerQuestion.GONE -> {
                    Text(tr(R.string.the_backpack_disappeared_if_it_was_empty))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ tracker.tell(0f) }) { Text(tr(R.string.yes_empty)) }
                        OutlinedButton({ tracker.dismiss() }) { Text(tr(R.string.no_turned_off)) }
                    }
                }
                PowerQuestion.PHONE -> {
                    var always by remember { mutableStateOf(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ tracker.answerPhone(true, always) }) { Text(tr(R.string.yes)) }
                        OutlinedButton({ tracker.answerPhone(false, always) }) { Text(tr(R.string.no)) }
                    }
                    Toggle(tr(R.string.do_not_ask_again), null, always) { always = it }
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
    Toggle(tr(R.string.estimate_the_power_bank), tr(R.string.the_backpack_cannot_say_how_full_it_is_s), b.on) { on -> tracker.change { it.copy(on = on) } }
    if (!b.on) return

    val level = b.level
    Text(b.summary(watts), style = MaterialTheme.typography.headlineSmall)
    if (level != null) LinearProgressIndicator({ level }, Modifier.fillMaxWidth())
    Hint(when {
        level == null -> tr(R.string.charge_it_then_tap_it_is_full)
        b.learned == 0 -> tr(R.string.a_rough_guess_for_now_it_gets_better_eac)
        else -> if (b.learned == 1) tr(R.string.adjusted_to_your_panel_once) else tr(R.string.adjusted_to_your_panel_times, b.learned)
    })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ tracker.tell(1f) }) { Text(tr(R.string.it_is_full)) }
        OutlinedButton({ tracker.tell(0f) }) { Text(tr(R.string.it_ran_empty)) }
    }
    var setting by remember { mutableStateOf<Float?>(null) }
    val shown = setting ?: level ?: 1f
    Column {
        Text(tr(R.string.set_the_level, (shown * 100).roundToInt()))
        Slider(shown, { setting = it }, steps = 19, onValueChangeFinished = { setting?.let(tracker::tell); setting = null })
        Hint(tr(R.string.for_a_power_bank_that_shows_how_full_it))
    }

    Heading(tr(R.string.your_power_bank))
    var mah by rememberSaveable { mutableStateOf(b.mah.toString()) }
    OutlinedTextField(mah, { v ->
        mah = v.filter { it in '0'..'9' }.take(6)
        mah.toIntOrNull()?.takeIf { it in 1000..200_000 }?.let { n -> tracker.change { it.copy(mah = n) } }
    }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.size_in_mah)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    Text(tr(R.string.your_phone_charges_from_it_too))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        for ((i, o) in listOf(tr(R.string.ask_me) to null, tr(R.string.always) to true, tr(R.string.never) to false).withIndex())
            SegmentedButton(b.phoneToo == o.second, { tracker.change { it.copy(phoneToo = o.second) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(o.first) }
    }
    Hint(tr(R.string.the_app_then_takes_off_what_your_phone_t))
    Toggle(tr(R.string.warn_me_when_it_gets_low), tr(R.string.a_notification_at_20_and_at), b.warn) { on -> tracker.change { it.copy(warn = on) } }
    if (b.learned > 0) TextButton({ tracker.change { it.copy(scale = 1f, learned = 0) } }) { Text(tr(R.string.forget_what_was_learned)) }
}
