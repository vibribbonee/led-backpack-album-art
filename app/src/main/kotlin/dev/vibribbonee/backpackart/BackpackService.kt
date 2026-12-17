package dev.vibribbonee.backpackart

import android.Manifest
import android.app.AlarmManager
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
import android.os.PowerManager
import android.text.format.DateFormat
import android.util.Log
import dev.vibribbonee.backpackart.ble.BackpackException
import dev.vibribbonee.backpackart.ble.BackpackLink
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.Faces
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.protocol.Packets
import dev.vibribbonee.backpackart.protocol.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class) // transformLatest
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
            store, _status, keep = { key, p -> store.now.address?.let { programs.keep(it, key, p) } },
        ) { Log.i(TAG, it) }
    }
    private val programs by lazy { ProgramStore.get(this) }
    private val ownCovers by lazy { OwnCoverStore.get(this) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification(question(NowPlayingListener.asking.value, store.now)), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        lastStart = startId
        val app = intent?.getStringExtra(APP)
        when (intent?.action) {
            WAKE -> due.value++
            TURN_OFF -> store.update { it.copy(enabled = false) }
            STOP_ASKING -> store.update { it.copy(askInNotification = false) }
            SHOW_APP, HIDE_APP -> if (app != null) store.update { it.answer(app, intent.action == SHOW_APP) }
        }
        if (!started) {
            started = true
            scope.launch { link.state.collect { s -> _status.update { it.copy(link = s, programs = it.programs.takeIf { s is LinkState.Ready }) } } }
            scope.launch {
                combine(NowPlayingListener.asking, store.flow, ::question).distinctUntilChanged()
                    .collect { getSystemService(NotificationManager::class.java).notify(1, notification(it)) }
            }
            scope.launch { manageLink() }
            scope.launch { managePicture() }
            scope.launch { manageCast() }
            scope.launch { manageBrightness() }
            scope.launch { endCountdown() }
            // Left behind when the app stopped while showing a long one. Not if one was chosen just now.
            if (_pinned.value == null) director.dropSaved(Director.PINNED)
            scope.launch { store.flow.map { it.nearby }.distinctUntilChanged().collect { if (!it) Nearby.clear() } }
            scope.launch { for (a in actions) perform(a) }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        _status.value = Status(message = _status.value.message)
        _pinned.value = null
        byHand.value = null
        getSystemService(AlarmManager::class.java).cancel(wake())
        if (awake.isHeld) awake.release()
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
        combine(size, Songs.track, store.flow, ownCovers.flow, combine(redraw, _pinned, dark, clocks(), ::Screen)) { sz, t, s, own, screen ->
            val track = t?.takeIf { s.enabled && (it.playing || s.showWhilePaused) }
            Wanted(
                size = sz, song = track?.let(::Song), own = track?.let { OwnCover.find(own, it) }, crop = s.crop, scaling = s.scaling, gamma = s.gamma,
                findMissing = s.findMissing, findAnimated = s.findAnimated, lastFmKey = s.lastFmKey,
                blankWhenIdle = s.blankWhenIdle || s.clockWhenIdle, // dark for a song without a cover
                autoContrast = s.autoContrast, smoothCovers = s.smoothCovers,
                pinned = if (screen.pin == Pin.Clock) screen.clock?.let(Pin::Picture) else screen.pin,
                dark = screen.dark, clock = screen.clock.takeIf { s.clockWhenIdle }, redraw = screen.redraw,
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

    /** Back to album art once everyone has seen the zeros. */
    private suspend fun endCountdown() = _pinned.collectLatest { p ->
        if (p !is Pin.Countdown) return@collectLatest
        delay((p.end - System.currentTimeMillis()).coerceAtLeast(0) + 20_000)
        _pinned.compareAndSet(p, null)
    }

    private class Screen(val redraw: Int, val pin: Pin?, val dark: Boolean, val clock: PanelPicture?)

    /** The time as a picture, anew every minute, or null while nobody wants it. */
    private fun clocks(): Flow<PanelPicture?> = combine(store.flow, _pinned, link.state, Songs.track, dark) { s, pin, l, t, off ->
        val idle = s.clockWhenIdle && !off && s.enabled && (t == null || !t.playing && !s.showWhilePaused)
        (l as? LinkState.Ready)?.takeIf { pin == Pin.Clock || idle && pin == null }?.let { Triple(it.width to it.height, s.clockColour, s.clockDate) }
    }.distinctUntilChanged().transformLatest { look ->
        if (look == null) return@transformLatest emit(null)
        val (size, rgb, date) = look
        try {
            while (true) {
                awake.acquire(90_000) // the phone would otherwise sleep through the minutes
                val now = LocalDateTime.now()
                emit(Faces.clock(now, DateFormat.is24HourFormat(this@BackpackService), date, rgb, size.first, size.second))
                delay(60_050L - now.second * 1000 - now.nano / 1_000_000)
            }
        } finally { if (awake.isHeld) awake.release() }
    }
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BackpackArt:clock").apply { setReferenceCounted(false) }
    }

    private class ByHand(val level: Int, val until: Long)
    private val byHand = MutableStateFlow<ByHand?>(null)
    private val dark = MutableStateFlow(false)
    /** Goes up when an alarm says the brightness is due, as [delay] stands still while the phone sleeps. */
    private val due = MutableStateFlow(0)

    private suspend fun manageBrightness() {
        val ready = link.state.map { (it as? LinkState.Ready)?.brightness }.distinctUntilChanged()
        combine(store.flow.map { s -> s.day.takeIf { s.dayOn } }.distinctUntilChanged(), ready, byHand, due) { day, level, hand, _ -> Triple(day, level, hand) }
            .collectLatest { (day, current, hand) ->
                val alarms = getSystemService(AlarmManager::class.java)
                if (day == null) { dark.value = false; byHand.value = null; _status.update { it.copy(handUntil = null) }; return@collectLatest alarms.cancel(wake()) }
                while (true) {
                    val now = LocalTime.now(); val minute = now.hour * 60 + now.minute
                    val held = hand?.takeIf { System.currentTimeMillis() < it.until }
                    _status.update { it.copy(handUntil = held?.until) }
                    val level = held?.level ?: day.levelAt(minute)
                    dark.value = level == 0
                    if (current != null && level > 0 && current != level) {
                        // Its answer changes the state, which starts this over.
                        try { link.setBrightness(level) } catch (e: BackpackException) { Log.w(TAG, "Brightness: ${e.message}"); delay(10_000); continue }
                    }
                    val wait = if (held != null) held.until - System.currentTimeMillis() else day.untilChange(minute) * 60_000L - now.second * 1000
                    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + wait.coerceAtLeast(1000), wake())
                    delay(wait.coerceIn(1000, 15 * 60_000)) // in between too, in case the clock or time zone changes
                }
            }
    }

    private fun wake() = PendingIntent.getForegroundService(
        this, 9, Intent(this, BackpackService::class.java).setAction(WAKE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** With a daily brightness, a change by hand lasts until its next point. */
    private suspend fun setBrightness(level: Int) {
        val s = store.now
        if (!s.dayOn) return link.setBrightness(level)
        val now = LocalTime.now()
        val wait = s.day.untilPoint(now.hour * 60 + now.minute) * 60_000L - now.second * 1000
        byHand.value = ByHand(level, System.currentTimeMillis() + wait)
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
                is Action.Brightness -> setBrightness(a.level)
                Action.DayBrightness -> byHand.value = null
                Action.ListPrograms -> listPrograms()
                is Action.SaveProgram -> {
                    val n = director.saveProgram(a.picture, store.now.gamma)
                    _status.update { it.copy(progress = null, message = "Saved as program $n") }
                    redraw.value++
                    listPrograms()
                }
                is Action.DeleteProgram -> {
                    if (_pinned.value == Pin.Program(a.number)) _pinned.value = null
                    director.deleteProgram(a.number)
                    redraw.value++
                    listPrograms()
                }
                is Action.Loop -> { director.loop(a.numbers); redraw.value++; listPrograms() }
                is Action.Power -> link.setPower(a.on)
                is Action.Rotate -> link.rotate(a.quarters)
                is Action.UseProgram -> { director.useProgram(a.number); director.forget(); redraw.value++; listPrograms() }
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "${a.javaClass.simpleName} failed: ${e.message} (${(e as? BackpackException)?.code})")
            director.forget()
            _status.update { it.copy(message = e.message, progress = null) }
        }
    }

    private suspend fun listPrograms() = director.programs().let { all -> Log.i(TAG, "Programs: ${all.groupingBy { it.kind }.eachCount()}"); store.now.address?.let { programs.tidy(it, all.map(Program::key).toSet()) }; _status.update { it.copy(programs = all) } }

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
        private const val WAKE = "dev.vibribbonee.backpackart.WAKE"
        private const val APP = "app"

        private val _status = MutableStateFlow(Status())
        val status: StateFlow<Status> = _status
        private val _pinned = MutableStateFlow<Pin?>(null)
        val pinned: StateFlow<Pin?> = _pinned
        /** Shows [p] until it is taken away again with null. */
        fun pin(p: Pin?) {
            val before = _pinned.value
            _pinned.value = p
            if (p !is Pin.Picture && before is Pin.Picture) perform(Action.DropCover(Director.PINNED)) // its program, if it was too long for a preview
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
