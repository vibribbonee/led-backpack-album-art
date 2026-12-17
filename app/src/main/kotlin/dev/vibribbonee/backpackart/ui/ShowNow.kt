package dev.vibribbonee.backpackart.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Settings
import dev.vibribbonee.backpackart.Status
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.image.TextPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val COLOURS = listOf("White" to 0xFFFFFF, "Red" to 0xFF2020, "Orange" to 0xFF8000, "Yellow" to 0xFFE000, "Green" to 0x20E040, "Blue" to 0x2070FF, "Pink" to 0xFF40B0)

/** Puts something on the backpack right away. It stays until the user goes back to album art. */
@Composable
internal fun ShowNow(s: Settings, status: Status) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ready = status.link as? LinkState.Ready
    val (width, height) = (ready?.width ?: 64) to (ready?.height ?: 64)
    val pinned by BackpackService.pinned.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var colour by rememberSaveable { mutableIntStateOf(0xFFFFFF) }
    var scroll by rememberSaveable { mutableStateOf(false) }
    var file by remember { mutableStateOf<PanelPicture?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            note = "Preparing your picture…"
            scope.launch {
                file = readPicked(context, uri, Pictures(width, height, s.crop, s.scaling, s.autoContrast))?.picture
                note = if (file == null) "That file could not be read. Try another one." else null
            }
        }
    }
    val words by produceState<PanelPicture?>(null, text, colour, scroll, width, height) {
        delay(150) // not for every letter
        value = if (text.isBlank()) null else withContext(Dispatchers.Default) { TextPicture.draw(text.trim(), colour, scroll, width, height) }
    }
    val preview = file ?: words

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PanelPreview(remember(preview, pinned, s.gamma) { (preview ?: pinned)?.asSeen(s.gamma) }, status.progress, 240.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ BackpackService.pin(preview) }, Modifier.weight(1f), enabled = ready != null && preview != null && preview !== pinned) { Text("Show on backpack") }
            if (pinned != null) OutlinedButton({ BackpackService.pin(null) }) { Text("Back to album art") }
        }
        if (ready == null) Hint("Connect your backpack first.")
        OutlinedTextField(text, { text = it.take(100); file = null }, Modifier.fillMaxWidth(), label = { Text("Text") })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for ((name, rgb) in COLOURS) Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .border(3.dp, if (rgb == colour) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                    .selectable(rgb == colour) { colour = rgb; file = null }.semantics { contentDescription = name }.padding(6.dp)
                    .background(Color(0xFF000000 or rgb.toLong()), CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        }
        Toggle("Scroll the text", "Large letters that move past", scroll) { scroll = it; file = null }
        HorizontalDivider()
        OutlinedButton({ open.launch(PICTURE_TYPES) }, Modifier.fillMaxWidth()) { Text("Pick image, GIF or video") }
        note?.let { Hint(it) }
        if (preview?.animated == true) Hint("Long animations take a while to send the first time.")
    }
}
