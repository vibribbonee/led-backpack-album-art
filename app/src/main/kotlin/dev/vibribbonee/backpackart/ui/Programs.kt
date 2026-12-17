package dev.vibribbonee.backpackart.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.Action
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Pin
import dev.vibribbonee.backpackart.Program
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.protocol.Packets

/** Everything saved on the backpack. It only tells the numbers, so showing one is the way to see what it is. */
@Composable
internal fun Programs(status: Status) {
    val ready = status.link is LinkState.Ready
    val pinned by BackpackService.pinned.collectAsState()
    var deleting by remember { mutableStateOf<Program?>(null) }
    LaunchedEffect(ready) { if (ready) BackpackService.perform(Action.ListPrograms) }
    val all = status.programs
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            !ready -> Hint("Connect your backpack to see what is saved on it.")
            all == null -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Hint("Asking the backpack…") }
            else -> {
                Text("${all.size} of ${Packets.PROGRAMS} in use", style = MaterialTheme.typography.titleMedium)
                Hint("The backpack does not say what they look like. Show one to find out. To add your own, use Show something now.")
                if (pinned != null) OutlinedButton({ BackpackService.pin(null) }, Modifier.fillMaxWidth()) { Text("Back to album art") }
                for (p in all) {
                    HorizontalDivider()
                    Text("Program ${p.number}" + if (pinned == Pin.Program(p.number)) ", on your backpack now" else "", style = MaterialTheme.typography.bodyLarge)
                    Hint(when (p.kind) {
                        Program.Kind.OTHER_APP -> "Saved with another app"
                        Program.Kind.COVER -> "A moving picture this app saved. It may replace it by itself"
                        Program.Kind.NORMAL -> "Shows when nothing is playing"
                        Program.Kind.SAVED -> "Saved with this app"
                    })
                    Row {
                        TextButton({ BackpackService.pin(Pin.Program(p.number)) }, enabled = pinned != Pin.Program(p.number)) { Text("Show") }
                        if (p.kind != Program.Kind.COVER) TextButton({ BackpackService.perform(Action.UseProgram(p.number)) }, enabled = p.kind != Program.Kind.NORMAL) { Text("Use when idle") }
                        TextButton({ deleting = p }) { Text("Delete") }
                    }
                }
            }
        }
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete program ${p.number}?") },
            text = { Text("This removes it from the backpack. It cannot be undone.") },
            confirmButton = { TextButton({ BackpackService.perform(Action.DeleteProgram(p.number)); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleting = null }) { Text("Cancel") } },
        )
    }
}
