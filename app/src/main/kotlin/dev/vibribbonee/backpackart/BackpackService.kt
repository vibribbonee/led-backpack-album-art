package dev.vibribbonee.backpackart

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.util.Log
import dev.vibribbonee.backpackart.ble.BackpackException
import dev.vibribbonee.backpackart.ble.BackpackLink
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.protocol.Packets
import dev.vibribbonee.backpackart.protocol.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Runs while the switch is on: keeps the backpack connected and decides what it shows. */
class BackpackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store by lazy { SettingsStore.get(this) }
    private val link by lazy { BackpackLink(this) }
    private var started = false
    @Volatile private var lastStart = 0
    private var linkJob: Job? = null

    private val redraw = MutableStateFlow(0)
    private val director by lazy {
        Director(
            object : Panel {
                override suspend fun playback() = link.playback()
                override suspend fun play(p: Playback) { link.request(Packets.play(p.mode, p.index, p.ids)) }
                override suspend fun send(commands: List<Packets.Command>, progress: (Float) -> Unit) = link.send(commands, progress)
                override suspend fun request(command: Packets.Command) { link.request(command) }
                override suspend fun storedKeys() = link.storedKeys()
            },
            PhoneCovers(scope, contentResolver, ownCovers, _status) { Log.i(TAG, it) },
            store, _status,
        ) { Log.i(TAG, it) }
    }
    private val ownCovers by lazy { OwnCoverStore.get(this) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification(question(NowPlayingListener.asking.value, store.now)), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        lastStart = startId
        val app = intent?.getStringExtra(APP)
        when (intent?.action) {
            TURN_OFF -> store.update { it.copy(enabled = false) }
            STOP_ASKING -> store.update { it.copy(askInNotification = false) }
            SHOW_APP, HIDE_APP -> if (app != null) store.update { it.answer(app, intent.action == SHOW_APP) }
        }
        if (!started) {
            started = true
            scope.launch { link.state.collect { s -> _status.update { it.copy(link = s) } } }
            scope.launch {
                combine(NowPlayingListener.asking, store.flow, ::question).distinctUntilChanged()
                    .collect { getSystemService(NotificationManager::class.java).notify(1, notification(it)) }
            }
            scope.launch { manageLink() }
            scope.launch { managePicture() }
            scope.launch { manageCast() }
            scope.launch { store.flow.map { it.nearby }.distinctUntilChanged().collect { if (!it) Nearby.clear() } }
            scope.launch { for (a in actions) perform(a) }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        _status.value = Status(message = _status.value.message)
        _pinned.value = null
    }

    private suspend fun manageLink() {
        store.flow.map { Triple(it.enabled, it.address, it.password) }.distinctUntilChanged().collect { (enabled, address, password) ->
            if (!enabled || address == null) {
                // Leave the backpack as we found it before hanging up.
                withTimeoutOrNull(6000) { quietly { if (link.state.value is LinkState.Ready) director.showNormal() } }
                linkJob?.cancelAndJoin()
                // Not when it was switched on again meanwhile: hanging up takes a few seconds.
                if (store.now.let { !it.enabled || it.address == null }) stopSelf(lastStart)
            } else {
                // Setting a password from here already unlocked this connection.
                if (link.state.value is LinkState.Ready && address == linkedTo && password == justSet) return@collect
                linkJob?.cancelAndJoin()
                linkedTo = address
                linkJob = scope.launch { link.run(address, password) }
            }
        }
    }
    private var linkedTo: String? = null
    @Volatile private var justSet: String? = null

    private suspend fun managePicture() {
        val size = link.state.map { (it as? LinkState.Ready)?.let { r -> r.width to r.height } }.distinctUntilChanged()
        combine(size, Songs.track, store.flow, ownCovers.flow, combine(redraw, _pinned, ::Pair)) { sz, t, s, own, (n, pin) ->
            val track = t?.takeIf { s.enabled && (it.playing || s.showWhilePaused) }
            Wanted(
                size = sz, song = track?.let(::Song), own = track?.let { OwnCover.find(own, it) }, crop = s.crop, scaling = s.scaling, gamma = s.gamma,
                findMissing = s.findMissing, findAnimated = s.findAnimated, lastFmKey = s.lastFmKey,
                blankWhenIdle = s.blankWhenIdle, autoContrast = s.autoContrast, pinned = pin, redraw = n,
            )
        }.distinctUntilChanged().collectLatest { w ->
            try {
                director.update(w)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not update the backpack", e)
                _status.update { it.copy(message = e.message, progress = null) }
                director.forget()
                if (link.state.value is LinkState.Ready) { delay(5000); redraw.value++ }
            }
        }
    }

    /** Only looks around while it matters: the backpack is there and the phone itself is quiet. */
    private suspend fun manageCast() {
        combine(store.flow, link.state, NowPlayingListener.track) { s, l, t -> s.cast && l is LinkState.Ready && t?.playing != true }
            .distinctUntilChanged().collectLatest { look ->
                if (!look) return@collectLatest
                delay(2000) // not for every pause between songs
                quietly { CastWatcher.run(this) }
            }
    }

    private suspend fun perform(a: Action) {
        try {
            when (a) {
                is Action.Brightness -> link.setBrightness(a.level)
                is Action.SaveDefault -> {
                    director.saveDefault(a.picture, store.now.gamma)
                    _status.update { it.copy(progress = null, message = "Saved on the backpack") }
                    redraw.value++
                }
                is Action.DropCover -> { director.dropSaved(a.key); redraw.value++ }
                is Action.Show -> director.showAnimation(a.picture, store.now.gamma, a.name)
                is Action.Raw -> link.send(a.commands)
                Action.UseNormal -> {
                    director.removeDefault()
                    redraw.value++
                }
                is Action.SetPassword -> {
                    link.request(Packets.setPassword(a.password))
                    justSet = a.password
                    store.update { it.copy(password = a.password) }
                    _status.update { it.copy(message = "Password set") }
                }
                Action.RemovePassword -> {
                    link.request(Packets.removePassword())
                    justSet = ""
                    store.update { it.copy(password = "") }
                    _status.update { it.copy(message = "Password removed") }
                }
            }
        } catch (e: BackpackException) {
            Log.w(TAG, "${a.javaClass.simpleName} failed: ${e.message} (${e.code})")
            director.forget()
            _status.update { it.copy(message = e.message, progress = null) }
        }
    }

    private suspend fun quietly(block: suspend () -> Unit) = try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { }

    /** The app to ask about in the notification, if the user wants that. */
    private fun question(asking: String?, s: Settings) = asking?.takeIf { s.askInNotification }

    /** Android requires one while the app works in the background. */
    private fun notification(asking: String? = null): Notification {
        val label = asking?.let { NowPlayingListener.label(this, it) }
        fun button(text: String, action: String, id: Int) = Notification.Action.Builder(
            null, text,
            PendingIntent.getService(
                this, id, Intent(this, BackpackService::class.java).setAction(action).putExtra(APP, asking),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ).build()
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_backpack)
            .setContentTitle(if (label == null) "Album art on your backpack" else "Show covers from $label?")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .apply {
                // Android shows three buttons at most.
                if (label == null) addAction(button("Turn off", TURN_OFF, 1))
                else { addAction(button("Show", SHOW_APP, 2)); addAction(button("Don't show", HIDE_APP, 3)); addAction(button("Don't ask", STOP_ASKING, 4)) }
            }
            .build()
    }

    companion object {
        private const val TAG = "BackpackService"
        private const val CHANNEL = "link"
        private const val TURN_OFF = "dev.vibribbonee.backpackart.TURN_OFF"
        private const val SHOW_APP = "dev.vibribbonee.backpackart.SHOW_APP"
        private const val HIDE_APP = "dev.vibribbonee.backpackart.HIDE_APP"
        private const val STOP_ASKING = "dev.vibribbonee.backpackart.STOP_ASKING"
        private const val APP = "app"

        private val _status = MutableStateFlow(Status())
        val status: StateFlow<Status> = _status
        private val _pinned = MutableStateFlow<PanelPicture?>(null)
        val pinned: StateFlow<PanelPicture?> = _pinned
        /** Shows [p] until it is taken away again with null. */
        fun pin(p: PanelPicture?) {
            _pinned.value = p
            if (p == null) perform(Action.DropCover(Director.PINNED)) // its program, if it was too long for a preview
        }
        private val actions = Channel<Action>(Channel.BUFFERED)

        fun perform(a: Action) { actions.trySend(a) }
        fun clearMessage() = _status.update { it.copy(message = null) }

        fun canRun(context: Context) =
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /** Does nothing unless the switch is on and a backpack is chosen. */
        fun start(context: Context) {
            val s = SettingsStore.get(context).now
            if (!s.enabled || s.address == null || !canRun(context)) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Backpack connection", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
            context.startForegroundService(Intent(context, BackpackService::class.java))
        }
    }
}

/** Picks up again after a restart or an app update. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = BackpackService.start(context)
}
