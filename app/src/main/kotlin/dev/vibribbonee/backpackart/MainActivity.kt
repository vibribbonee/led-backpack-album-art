package dev.vibribbonee.backpackart

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS
import android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.ui.ArtSettings
import dev.vibribbonee.backpackart.ui.Brightness
import dev.vibribbonee.backpackart.ui.Connection
import dev.vibribbonee.backpackart.ui.DefaultPicture
import dev.vibribbonee.backpackart.ui.Light
import dev.vibribbonee.backpackart.ui.MusicApps
import dev.vibribbonee.backpackart.ui.NewApp
import dev.vibribbonee.backpackart.ui.OwnCoverSection
import dev.vibribbonee.backpackart.ui.PanelPreview
import dev.vibribbonee.backpackart.ui.Password
import dev.vibribbonee.backpackart.ui.Picker
import dev.vibribbonee.backpackart.ui.Toggle
import kotlinx.coroutines.launch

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
    val asking by NowPlayingListener.asking.collectAsState()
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
            PanelPreview(status.picture, status.progress)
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
                        Showing.BLANK -> "Dark"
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
            asking?.let { NewApp(it, store) }
            (status.link as? LinkState.Ready)?.let { Brightness(it) }
            track?.let { OwnCoverSection(it, settings, status) }
            DefaultPicture(settings, status, store)
            ArtSettings(settings, status, store)
            MusicApps(settings, store)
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
            else it.copy(address = address, name = name, enabled = true, password = "", defaultSlot = null, normalPlayback = null, coverSlots = emptyList())
        }
        BackpackService.start(context)
    }
}
