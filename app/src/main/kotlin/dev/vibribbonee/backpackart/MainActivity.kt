package dev.vibribbonee.backpackart

import android.Manifest
import android.content.Intent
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
import androidx.compose.foundation.ScrollState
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
import dev.vibribbonee.backpackart.ui.Connect
import dev.vibribbonee.backpackart.ui.LocalConnect
import dev.vibribbonee.backpackart.ui.BatteryPage
import dev.vibribbonee.backpackart.ui.BackpackPage
import dev.vibribbonee.backpackart.ui.OnlinePage
import dev.vibribbonee.backpackart.ui.DayPage
import dev.vibribbonee.backpackart.ui.DefaultPicture
import dev.vibribbonee.backpackart.ui.Home
import dev.vibribbonee.backpackart.ui.Displays
import dev.vibribbonee.backpackart.ui.MusicApps
import dev.vibribbonee.backpackart.ui.FlashApps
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
import dev.vibribbonee.backpackart.ui.MakeHub
import dev.vibribbonee.backpackart.ui.MakeTool
import dev.vibribbonee.backpackart.ui.Shared
import dev.vibribbonee.backpackart.ui.PlayHub
import dev.vibribbonee.backpackart.ui.GamePage
import dev.vibribbonee.backpackart.ui.GameChoice
import dev.vibribbonee.backpackart.ui.SettingsHub
import dev.vibribbonee.backpackart.ui.title
import dev.vibribbonee.backpackart.ui.SupportedPanels
import dev.vibribbonee.backpackart.ui.Toggle

class MainActivity : ComponentActivity() {
    private val resumed = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) shared(intent)
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)) { dev.vibribbonee.backpackart.ui.WithTapSound { App(resumed.intValue) } }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); shared(intent) }

    /** A picture shared from another app: copied here first, as the right to read it may not last. */
    private fun shared(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            dev.vibribbonee.backpackart.party.PartyLink.parse(intent.data)?.let { dev.vibribbonee.backpackart.party.PartyLink.pending.value = it }
            return
        }
        if (intent?.action != Intent.ACTION_SEND) return
        val from = intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java) ?: return
        val app = applicationContext
        Thread {
            runCatching {
                val f = java.io.File(app.cacheDir, "shared")
                app.contentResolver.openInputStream(from)?.use { input -> f.outputStream().use { input.copyTo(it) } } ?: return@Thread
                Shared.incoming.value = android.net.Uri.fromFile(f).buildUpon().appendQueryParameter("t", "${System.currentTimeMillis()}").build()
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        resumed.intValue++ // permissions may have changed in system settings
        BackpackService.start(this)
        Updater.get(this).opened()
        NowPlayingListener.lookAgain()
    }
}

private enum class Tab(val res: Int, val icon: Int) {
    NOW(R.string.tab_now, R.drawable.ic_tab_now), PLAY(R.string.tab_play, R.drawable.ic_tab_play),
    MAKE(R.string.tab_make, R.drawable.ic_tab_make), SETTINGS(R.string.tab_settings, R.drawable.ic_tab_settings),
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

    // Four tabs; each can open one page over itself, and back closes that page first.
    var tab by rememberSaveable { mutableStateOf(Tab.NOW) }
    var page by rememberSaveable { mutableStateOf<Page?>(null) }
    var tool by rememberSaveable { mutableStateOf<MakeTool?>(null) }
    var gameKey by rememberSaveable { mutableStateOf<String?>(null) }
    val game = GameChoice.of(gameKey)
    // Something shared from another app opens in Make → Picture.
    val incoming by Shared.incoming.collectAsState()
    LaunchedEffect(incoming) { if (incoming != null) { tab = Tab.MAKE; tool = MakeTool.FILE } }
    dev.vibribbonee.backpackart.ui.JoinFromLink() // a tapped "Open in the app" party link joins over whatever is open
    val inner = when (tab) { Tab.NOW, Tab.SETTINGS -> page != null; Tab.MAKE -> tool != null; Tab.PLAY -> game != null }
    fun back() { when (tab) { Tab.NOW, Tab.SETTINGS -> page = null; Tab.MAKE -> tool = null; Tab.PLAY -> gameKey = null } }
    BackHandler(inner || tab != Tab.NOW) { if (inner) back() else tab = Tab.NOW }
    val title = when (tab) {
        Tab.NOW, Tab.SETTINGS -> page?.title
        Tab.MAKE -> tool?.title
        Tab.PLAY -> game?.title()
    } ?: if (tab == Tab.NOW) tr(R.string.app_name) else tr(tab.res)
    val scrolls = remember { Tab.entries.associateWith { ScrollState(0) } }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(title) }, navigationIcon = {
                if (inner) IconButton(::back) { Icon(painterResource(R.drawable.ic_back), tr(R.string.back)) }
            })
        },
        bottomBar = {
            NavigationBar {
                for (t in Tab.entries) NavigationBarItem(tab == t, {
                    // Tapping the tab you are on goes back to its start.
                    if (tab == t) back() else tab = t
                }, { Icon(painterResource(t.icon), null) }, label = { Text(tr(t.res)) })
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad -> CompositionLocalProvider(LocalConnect provides Connect({ choose(it) }, { tab = Tab.NOW; page = null })) {
        // A tab keeps its place; a page opens at its top.
        val scroll = if (!inner) scrolls.getValue(tab) else key(tab, page, tool, gameKey) { rememberScrollState() }
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val open: (Page) -> Unit = { page = it }
            when {
                tab == Tab.MAKE && tool != null -> ShowNow(settings, status, matrix, store, tool!!)
                tab == Tab.MAKE -> MakeHub(settings) { tool = it }
                tab == Tab.PLAY && game != null -> GamePage(game, status)
                tab == Tab.PLAY -> PlayHub(status) { gameKey = it.key }
                page != null -> when (page!!) {
                    Page.SHOW -> LaunchedEffect(Unit) { tab = Tab.MAKE; page = null } // from an older version's saved state
                    Page.OWN -> OwnCoverPage(track, settings, status)
                    Page.DAY -> DayPage(settings, store)
                    Page.LOOK -> PictureLook(settings, status, track, store)
                    Page.APPS -> MusicApps(settings, store)
                    Page.FLASH -> FlashApps(settings, store)
                    Page.IDLE -> DefaultPicture(settings, status, store)
                    Page.ONLINE -> OnlineCovers(settings, status, store)
                    Page.ABOUT -> About()
                    Page.BATTERY -> BatteryPage()
                    Page.BACKPACK -> BackpackPage(settings, status, store)
                    Page.NET -> OnlinePage(settings, status, store)
                    Page.DISPLAYS -> Displays(settings, status, matrix, track, store, ::choose) { BackpackService.start(context) }
                }
                tab == Tab.SETTINGS -> SettingsHub(settings, status, open)
                else -> Home(settings, status, matrix, track, store, nearby, canSeeMusic, { choose(matrix = settings.activeBackpack == null && settings.hasDisplay) }, open)
            }
        }
    } }
    if (picking && pickMatrix) Picker(tr(R.string.led_panel), PanelKind.entries.flatMap { it.names }, tr(R.string.turn_the_panel_on_and_disconnect_it_ever), { picking = false }) { _, address ->
        picking = false
        store.update { it.copy(panels = true, matrix = address, enabled = true) }
        BackpackService.start(context)
    } else if (picking) Picker(tr(R.string.word_backpack), BACKPACK_NAMES, tr(R.string.turn_the_backpack_on_and_disconnect_it_i), { picking = false }) { name, address ->
        picking = false
        store.update {
            if (it.address == address) it.copy(enabled = true, backpacks = true)
            else it.copy(address = address, name = name, enabled = true, backpacks = true, password = "", defaultSlot = null, normalPlayback = null, coverSlots = emptyList(), slotOnShow = 0)
        }
        BackpackService.start(context)
    }
}
