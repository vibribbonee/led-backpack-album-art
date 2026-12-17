package dev.vibribbonee.backpackart

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.vibribbonee.backpackart.ble.BACKPACK_NAMES
import dev.vibribbonee.backpackart.ble.PanelKind
import dev.vibribbonee.backpackart.ui.About
import dev.vibribbonee.backpackart.ui.BatteryPage
import dev.vibribbonee.backpackart.ui.DayPage
import dev.vibribbonee.backpackart.ui.DefaultPicture
import dev.vibribbonee.backpackart.ui.Home
import dev.vibribbonee.backpackart.ui.MatrixPage
import dev.vibribbonee.backpackart.ui.MusicApps
import dev.vibribbonee.backpackart.ui.OnlineCovers
import dev.vibribbonee.backpackart.ui.OwnCoverPage
import dev.vibribbonee.backpackart.ui.Page
import dev.vibribbonee.backpackart.ui.Panel
import dev.vibribbonee.backpackart.ui.Password
import dev.vibribbonee.backpackart.ui.Picker
import dev.vibribbonee.backpackart.ui.PictureLook
import dev.vibribbonee.backpackart.ui.Programs
import dev.vibribbonee.backpackart.ui.Heading
import dev.vibribbonee.backpackart.ui.ShowNow
import dev.vibribbonee.backpackart.ui.SupportedPanels
import dev.vibribbonee.backpackart.ui.Toggle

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
        Updater.get(this).opened()
        NowPlayingListener.lookAgain()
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
    val matrix by BackpackService.matrix.collectAsState()
    val track by remember { Songs.track }.collectAsState(null)
    val snackbar = remember { SnackbarHostState() }
    var picking by remember { mutableStateOf(false) }
    var pickMatrix by rememberSaveable { mutableStateOf(false) }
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
    fun choose(matrix: Boolean) { pickMatrix = matrix; if (nearby) picking = true else askNearby.launch(PERMISSIONS.toTypedArray()) }

    LaunchedEffect(status.message) { status.message?.let { snackbar.showSnackbar(it); BackpackService.clearMessage() } }

    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    BackHandler(page != null) { page = null }
    val homeScroll = rememberScrollState()
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(page?.title ?: "Backpack Art") }, navigationIcon = {
                if (page != null) IconButton({ page = null }) { Icon(painterResource(R.drawable.ic_back), "Back") }
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        // A page opens at its top; the home screen stays where it was.
        val scroll = if (page == null) homeScroll else key(page) { rememberScrollState() }
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (page) {
                null -> Home(settings, status, matrix, track, store, nearby, canSeeMusic, { choose(matrix = settings.address == null && settings.hasDisplay) }) { page = it }
                Page.SHOW -> ShowNow(settings, status, matrix, store)
                Page.OWN -> OwnCoverPage(track, settings, status)
                Page.DAY -> DayPage(settings, store)
                Page.PROGRAMS -> Programs(settings, status)
                Page.LOOK -> PictureLook(settings, status, track, store)
                Page.APPS -> MusicApps(settings, store)
                Page.IDLE -> DefaultPicture(settings, status, store)
                Page.ONLINE -> OnlineCovers(settings, status, store)
                Page.ABOUT -> About()
                Page.BATTERY -> BatteryPage()
                Page.MATRIX -> MatrixPage(settings, matrix, track, store, { choose(matrix = true) }) { BackpackService.start(context) }
                Page.BACKPACK -> {
                    Text(settings.name ?: "No backpack chosen", style = MaterialTheme.typography.titleMedium)
                    Panel(status)
                    Password(settings, status, store)
                    OutlinedButton({ choose(matrix = false) }) { Text(if (settings.address == null) "Choose backpack" else "Use a different backpack") }
                    Heading("Other displays")
                    Toggle("LED panel support", "Adds a page for an LED panel, next to or instead of a backpack", settings.panels) { on ->
                        store.update { it.copy(panels = on) }
                        BackpackService.start(context)
                    }
                    SupportedPanels()
                }
            }
        }
    }
    if (picking && pickMatrix) Picker("LED panel", PanelKind.entries.flatMap { it.names }, "Turn the panel on, and disconnect it everywhere else: in iPixel Color, or in Home Assistant if it uses the panel.", { picking = false }) { _, address ->
        picking = false
        store.update { it.copy(panels = true, matrix = address, matrixOn = true, enabled = true) }
        BackpackService.start(context)
    } else if (picking) Picker("backpack", BACKPACK_NAMES, "Turn the backpack on and disconnect it in LOY SPACE.", { picking = false }) { name, address ->
        picking = false
        store.update {
            if (it.address == address) it.copy(enabled = true)
            else it.copy(address = address, name = name, enabled = true, password = "", defaultSlot = null, normalPlayback = null, coverSlots = emptyList(), slotOnShow = 0)
        }
        BackpackService.start(context)
    }
}
