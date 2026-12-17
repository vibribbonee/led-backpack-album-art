package dev.vibribbonee.backpackart

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS
import android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.ble.scanForBackpacks
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val resumed = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)) { App(resumed.intValue) }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed.intValue++ // permissions may have changed in system settings
        BackpackService.start(this)
    }
}

private val PERMISSIONS = buildList {
    add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_CONNECT)
    if (android.os.Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(resumed: Int) {
    val context = LocalContext.current
    val store = remember { SettingsStore.get(context) }
    val settings by store.flow.collectAsState()
    val status by BackpackService.status.collectAsState()
    val track by NowPlayingListener.track.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var picking by remember { mutableStateOf(false) }
    var asked by remember { mutableIntStateOf(0) }
    val nearby = remember(resumed, asked) {
        listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
    val canSeeMusic = remember(resumed) {
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(NowPlayingListener.component(context))
    }
    val askNearby = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        asked++
        if (r[Manifest.permission.BLUETOOTH_SCAN] == true) picking = true
    }
    fun choose() { if (nearby) picking = true else askNearby.launch(PERMISSIONS.toTypedArray()) }

    LaunchedEffect(status.message) { status.message?.let { snackbar.showSnackbar(it); BackpackService.clearMessage() } }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Backpack Art") }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Panel(status)
            Connection(
                when (status.link) {
                    is LinkState.Ready -> Light.GOOD
                    LinkState.Searching -> Light.WAITING
                    LinkState.PasswordNeeded, LinkState.PasswordWrong -> Light.BAD
                    LinkState.Off -> Light.OFF
                },
                when (status.link) {
                    is LinkState.Ready -> "Backpack connected"
                    LinkState.Searching -> "Looking for the backpack"
                    LinkState.PasswordNeeded, LinkState.PasswordWrong -> "Backpack locked"
                    LinkState.Off -> "Backpack not connected"
                },
                when (status.link) {
                    is LinkState.Ready -> if (status.progress != null) "Sending…" else when (status.showing) {
                        Showing.COVER -> track?.label?.ifBlank { null } ?: "Showing the current cover"
                        Showing.NORMAL -> "Showing its normal picture"
                        Showing.BLANK -> "Dark until music plays"
                        Showing.NOTHING -> "Nothing sent yet"
                    }
                    LinkState.Searching -> "Turn it on, and close LOY SPACE: only one app can be connected."
                    LinkState.PasswordNeeded -> "Enter its password below."
                    LinkState.PasswordWrong -> "That password is not right. Enter it again below."
                    LinkState.Off -> if (settings.address == null) "Choose your backpack to start." else "LOY SPACE can connect now."
                },
            )

            if (settings.address == null) Button(::choose, Modifier.fillMaxWidth()) { Text("Choose backpack") }
            else Toggle("Show album art", "Connects to ${settings.name}", settings.enabled) { on ->
                store.update { it.copy(enabled = on) }
                if (on && !nearby) choose() else BackpackService.start(context)
            }
            if (!canSeeMusic) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Allow access to the current song", style = MaterialTheme.typography.titleSmall)
                    Text("Android shares the song and its cover only with apps that have notification access. Your notifications are not read.")
                    Button({
                        context.startActivity(Intent(ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                            .putExtra(EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, NowPlayingListener.component(context).flattenToString()))
                    }) { Text("Open settings") }
                }
            }
            (status.link as? LinkState.Ready)?.let { Brightness(it) }
            DefaultPicture(settings, status, store)
            ArtSettings(settings, status, store)
            if (settings.address != null) {
                Password(settings, status, store)
                TextButton(::choose) { Text("Use a different backpack") }
            }
        }
    }
    if (picking) Picker({ picking = false }) { name, address ->
        picking = false
        store.update {
            if (it.address == address) it.copy(enabled = true)
            else it.copy(address = address, name = name, enabled = true, password = "", defaultSlot = null, normalPlayback = null)
        }
        BackpackService.start(context)
    }
}

private enum class Light(val color: Color) { GOOD(Color(0xFF2E9E4F)), WAITING(Color(0xFFE09A1A)), BAD(Color(0xFFD13B3B)), OFF(Color(0xFF8A8A8A)) }

/** A coloured dot with what it means in words. */
@Composable
private fun Connection(light: Light, title: String, detail: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(12.dp).background(light.color, CircleShape))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
private fun Toggle(title: String, detail: String?, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled) { change(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, change, enabled = enabled)
    }
}

/** What is on the backpack, drawn as separate LEDs. */
@Composable
private fun Panel(status: Status) {
    val p = status.picture
    var frame by remember(p) { mutableIntStateOf(0) }
    if (p != null && p.animated) LaunchedEffect(p) {
        while (true) { delay(p.frames[frame].delayMs.toLong()); frame = (frame + 1) % p.frames.size }
    }
    val image = remember(p, frame) { p?.let { bitmapOf(it, frame).asImageBitmap() } }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 300.dp).fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp)).background(Color.Black).padding(10.dp)) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = if (p == null) "Backpack panel" else "Cover on the backpack" }) {
                if (image == null || p == null) return@Canvas
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.None)
                val step = size.width / p.width
                for (i in 0..p.width) drawLine(Color.Black, androidx.compose.ui.geometry.Offset(i * step, 0f), androidx.compose.ui.geometry.Offset(i * step, size.height), step * .25f)
                for (i in 0..p.height) drawLine(Color.Black, androidx.compose.ui.geometry.Offset(0f, i * step), androidx.compose.ui.geometry.Offset(size.width, i * step), step * .25f)
            }
            status.progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth().align(Alignment.BottomCenter)) }
        }
    }
}

private fun bitmapOf(p: PanelPicture, frame: Int) = p.frames[frame].rgb.let { px ->
    Bitmap.createBitmap(IntArray(px.size) { px[it] or (255 shl 24) }, p.width, p.height, Bitmap.Config.ARGB_8888)
}

@Composable
private fun Brightness(ready: LinkState.Ready) {
    var level by remember(ready.brightness) { mutableFloatStateOf(ready.brightness.toFloat()) }
    Column {
        Heading("Brightness")
        Slider(level, { level = it }, valueRange = 1f..15f, steps = 13,
            onValueChangeFinished = { BackpackService.perform(Action.Brightness(level.roundToInt())) })
    }
}

@Composable
private fun DefaultPicture(settings: Settings, status: Status, store: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf<PanelPicture?>(null) }
    var reading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val ready = status.link as? LinkState.Ready
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || ready == null) return@rememberLauncherForActivityResult
        reading = true; failed = false
        scope.launch {
            chosen = withContext(Dispatchers.IO) {
                runCatching {
                    val pictures = Pictures(ready.width, ready.height, settings.crop)
                    if (context.contentResolver.getType(uri)?.startsWith("video/") == true) pictures.video(context.contentResolver, uri)
                    else context.contentResolver.openInputStream(uri)?.use { pictures.decode(it.readBytes()) }
                }.getOrNull()
            }
            reading = false; failed = chosen == null
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("When nothing is playing")
        Toggle("Dark screen", "The backpack stays on and lights up with the next song", settings.blankWhenIdle) { on -> store.update { it.copy(blankWhenIdle = on) } }
        Text(
            when {
                reading -> "Preparing your picture…"
                failed -> "That file could not be read. Try another one."
                settings.blankWhenIdle -> "Your normal picture returns when you switch this off."
                settings.defaultSlot != null -> "Your own picture, saved on the backpack (program ${settings.defaultSlot})."
                else -> "Whatever the backpack normally shows."
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ open.launch(arrayOf("image/*", "video/*")) }, enabled = ready != null && !reading) { Text("Pick image, GIF or video") }
            if (settings.defaultSlot != null) TextButton({ BackpackService.perform(Action.UseNormal) }, enabled = ready != null) { Text("Remove") }
        }
    }
    chosen?.let { p ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text("Save on the backpack?") },
            text = { Panel(Status(picture = p)) },
            confirmButton = { TextButton({ BackpackService.perform(Action.SaveDefault(p)); chosen = null }) { Text("Save") } },
            dismissButton = { TextButton({ chosen = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ArtSettings(s: Settings, status: Status, store: SettingsStore) {
    var gamma by remember(s.gamma) { mutableFloatStateOf(s.gamma) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Album art")
        Toggle("Keep showing while paused", null, s.showWhilePaused) { on -> store.update { it.copy(showWhilePaused = on) } }
        Toggle("Fill the panel", "Cuts off the edges of covers that are not square", s.crop) { on -> store.update { it.copy(crop = on) } }
        Column {
            Text("Contrast")
            Slider(gamma, { gamma = it }, valueRange = 1f..2.6f, onValueChangeFinished = { store.update { it.copy(gamma = gamma) } })
        }
        Toggle("Find missing covers online", "Sends the song and artist to Deezer, TheAudioDB and MusicBrainz", s.findMissing) { on -> store.update { it.copy(findMissing = on) } }
        Toggle("Look for animated covers", "Sends every song to Last.fm. Needs an API key from a paid Last.fm Pro account", s.findAnimated) { on -> store.update { it.copy(findAnimated = on) } }
        if (s.findAnimated || s.lastFmKey.isNotEmpty()) {
            var key by remember { mutableStateOf(s.lastFmKey) }
            OutlinedTextField(key, { key = it.trim(); store.update { o -> o.copy(lastFmKey = key) } }, Modifier.fillMaxWidth(),
                label = { Text("Last.fm API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                supportingText = { Text("Create one at last.fm/api/account/create") })
            val answer = status.lastFm?.takeIf { it.key == s.lastFmKey }
            when {
                s.lastFmKey.isEmpty() -> Connection(Light.OFF, "Last.fm not connected", "Enter a key to look for animated covers.")
                answer == null -> Connection(Light.WAITING, "Last.fm not checked yet", "The key is tried with the next song.")
                answer.problem == null -> Connection(Light.GOOD, "Last.fm connected", null)
                else -> Connection(Light.BAD, "Last.fm refused the key", "Its reason: ${answer.problem}.")
            }
        }
    }
}

@Composable
private fun Password(s: Settings, status: Status, store: SettingsStore) {
    val ready = status.link as? LinkState.Ready
    val locked = status.link == LinkState.PasswordNeeded || status.link == LinkState.PasswordWrong
    if (!locked && ready?.canHavePassword != true) return
    var typed by remember(locked) { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Password")
        if (!locked) Text(if (s.password.isEmpty()) "Stops other people from changing your backpack. LOY SPACE will ask for it too." else "Your backpack asks every app for a password.")
        if (locked || s.password.isEmpty()) {
            OutlinedTextField(typed, { v -> typed = v.filter { it in '0'..'9' }.take(6) }, label = { Text("6 digits") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Button({ if (locked) store.update { it.copy(password = typed) } else confirm = true }, enabled = typed.length == 6) {
                Text(if (locked) "Unlock" else "Set password")
            }
        } else OutlinedButton({ BackpackService.perform(Action.RemovePassword) }) { Text("Remove password") }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Set password $typed?") },
        text = { Text("Write it down. There is no known way to reset a forgotten password from this app.") },
        confirmButton = { TextButton({ confirm = false; BackpackService.perform(Action.SetPassword(typed)); typed = "" }) { Text("Set password") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Picker(close: () -> Unit, pick: (String, String) -> Unit) {
    val context = LocalContext.current
    val found by remember { scanForBackpacks(context) }.collectAsState(emptyList())
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Choose your backpack") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (found.isEmpty()) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Turn the backpack on and disconnect it in LOY SPACE.", Modifier.padding(top = 12.dp))
                }
                found.forEach { b ->
                    Text(b.name, Modifier.fillMaxWidth().clickable { pick(b.name, b.address) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = { TextButton(close) { Text("Cancel") } },
    )
}
