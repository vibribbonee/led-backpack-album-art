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
import dev.vibribbonee.backpackart.art.OnlineArt
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.ble.MatrixLink
import dev.vibribbonee.backpackart.image.Faces
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.protocol.GameKey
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
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.LocalTime

@OptIn(ExperimentalCoroutinesApi::class) // transformLatest
/** Runs while the switch is on: keeps the displays connected and decides what they show. */
class BackpackService : Service() {
    // Anything that slips through is logged, not a crash of the whole app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> Log.w(TAG, "Background work failed", e) })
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
            covers,
            store, _status, keep = { key, p -> store.now.address?.let { programs.keep(it, key, p) }; toLoy(key, p) },
            hold = { if (store.now.safetyNet) Director.SAFETY_HOLD_S else Packets.LONGEST },
        ) { Log.i(TAG, it) }
    }
    private val covers by lazy { PhoneCovers(scope, contentResolver, ownCovers, _status) { Log.i(TAG, it) } }
    private val matrixLink by lazy { MatrixLink(this) }
    private val matrixRedraw = MutableStateFlow(0)
    private val matrixDirector by lazy { MatrixDirector(matrixLink, MatrixCovers(), _matrix) { Log.i(TAG, it) } }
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
            scope.launch { matrixLink.state.collect { s -> _matrix.update { it.copy(link = s, message = null) } } }
            scope.launch { manageMatrixLink() }
            scope.launch { manageMatrixPicture() }
            scope.launch { manageMatrixBrightness() }
            scope.launch { manageCast() }
            scope.launch { manageBrightness() }
            scope.launch { endCountdown() }
            scope.launch { manageTempo() }
            scope.launch { manageHeart() }
            scope.launch { playTogether() }
            scope.launch { BatteryTracker.get(this@BackpackService).run(_status) }
            // Left behind when the app stopped while showing a long one. Not if one was chosen just now.
            if (_pinned.value == null) director.dropSaved(Director.PINNED)
            scope.launch { store.flow.map { it.nearby }.distinctUntilChanged().collect { if (!it) Nearby.clear() } }
            scope.launch { for (a in actions) perform(a) }
            // Game buttons go straight to the backpack. Presses it cannot keep up with are dropped, not queued.
            scope.launch { for (k in keys) quietly { if (link.state.value is LinkState.Ready) link.request(Packets.gameKey(k)) } }
            scope.launch(oneAtATime) { playLive() }
            scope.launch { keepUp() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        _status.value = Status(message = _status.value.message)
        _matrix.value = Status()
        _pinned.value = null
        byHand.value = null
        getSystemService(AlarmManager::class.java).cancel(wake())
    }

    // Each is true while that display may still need the service, to hang up properly.
    @Volatile private var backpackBusy = true
    @Volatile private var matrixBusy = true

    private fun stopIfDone() {
        // Not when it was switched on again meanwhile: hanging up takes a few seconds.
        if (!backpackBusy && !matrixBusy && !store.now.let { it.enabled && it.hasDisplay }) stopSelf(lastStart)
    }

    /** The safety net: what is on show is shown again before its minute runs out, while connected. */
    private suspend fun keepUp() {
        while (true) {
            delay(Director.KEEP_UP_MS)
            // Also when off: the director then gives a picture still on its minute the long time, once.
            if (link.state.value is LinkState.Ready) quietly { director.keepUp() }
        }
    }

    private suspend fun manageLink() {
        store.flow.map { Triple(it.enabled, it.activeBackpack, it.password) }.distinctUntilChanged().collect { (enabled, address, password) ->
            if (!enabled || address == null) {
                // Leave the backpack as we found it before hanging up.
                withTimeoutOrNull(6000) { quietly { if (link.state.value is LinkState.Ready) director.showNormal() } }
                linkJob?.cancelAndJoin()
                backpackBusy = false
                stopIfDone()
            } else {
                backpackBusy = true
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

    /** Puts together what a display should show, from everything that has a say in it. */
    private fun wanted(state: Flow<LinkState>, redraw: Flow<Int>, clock: Flow<PanelPicture?>, look: Wanted.(Settings) -> Wanted): Flow<Wanted> {
        val size = state.map { (it as? LinkState.Ready)?.let { r -> r.width to r.height } }.distinctUntilChanged()
        return combine(size, Songs.track, store.flow, ownCovers.flow, combine(redraw, _pinned, dark, clock, ::Screen)) { sz, t, s, own, screen ->
            val track = t?.takeIf { s.enabled && s.albumArt && (it.playing || s.showWhilePaused) }
            Wanted(
                size = sz, song = track?.let(::Song), own = track?.let { OwnCover.find(own, it) }, crop = s.crop, scaling = s.scaling, gamma = s.gamma,
                findMissing = s.findMissing, findAnimated = s.findAnimated, lastFmKey = s.lastFmKey,
                autoContrast = s.autoContrast, smoothCovers = s.smoothCovers,
                pinned = if (screen.pin == Pin.Clock) screen.clock?.let(Pin::Picture) else screen.pin,
                dark = screen.dark, clock = screen.clock, redraw = screen.redraw,
            ).look(s)
        }.distinctUntilChanged()
    }

    private suspend fun managePicture() {
        wanted(link.state, redraw, clocks(link.state) { it.clockWhenIdle }) { s ->
            // Dark for a song without a cover.
            copy(blankWhenIdle = s.blankWhenIdle || s.clockWhenIdle, clock = clock.takeIf { s.clockWhenIdle })
        }.collectLatest { w ->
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

    private suspend fun manageMatrixLink() {
        var job: Job? = null
        store.flow.map { s -> s.activeMatrix?.takeIf { s.enabled } }.distinctUntilChanged().collect { address ->
            withTimeoutOrNull(6000) { quietly { if (matrixLink.state.value is LinkState.Ready) matrixDirector.letGo(store.now.matrixIdle != MatrixIdle.OWN) } }
            job?.cancelAndJoin()
            matrixLink.reset()
            matrixBusy = address != null
            if (address == null) stopIfDone() else job = scope.launch { matrixLink.run(address) }
        }
    }

    private suspend fun manageMatrixPicture() {
        wanted(matrixLink.state, matrixRedraw, clocks(matrixLink.state) { it.matrixIdle == MatrixIdle.CLOCK }) { s ->
            copy(blankWhenIdle = s.matrixIdle != MatrixIdle.OWN, clock = clock.takeIf { s.matrixIdle == MatrixIdle.CLOCK }, turns = s.matrixTurns)
        }.collectLatest { w ->
            try {
                matrixDirector.update(w)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not update the LED panel", e)
                _matrix.update { it.copy(message = e.message, progress = null) }
                matrixDirector.forget()
                if (matrixLink.state.value is LinkState.Ready) { delay(5000); matrixRedraw.value++ }
            }
        }
    }

    private suspend fun manageMatrixBrightness() =
        combine(matrixLink.state.map { it is LinkState.Ready }, store.flow.map { it.matrixBrightness }, dayLevel) { ready, most, day ->
            if (!ready) null else if (day == null) most else (most * day / DayBrightness.MAX).coerceAtLeast(1)
        }.distinctUntilChanged().collectLatest { level -> if (level != null) quietly { matrixLink.brightness(level) } }

    /** Online covers are made once, at the backpack's size, when both displays want them. */
    private inner class MatrixCovers : Covers by covers {
        override suspend fun animated(w: Wanted) = shared(w) { covers.animated(it) }
        override suspend fun missing(w: Wanted) = shared(w) { covers.missing(it) }
        private suspend fun shared(w: Wanted, find: suspend (Wanted) -> PanelPicture?): PanelPicture? {
            val (width, height) = w.size!!
            val other = (link.state.value as? LinkState.Ready)?.takeIf { width == height && it.width == it.height && it.width > width }
            return find(if (other == null) w else w.copy(size = other.width to other.height))?.resized(width, height)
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
    private fun clocks(state: Flow<LinkState>, wanted: (Settings) -> Boolean): Flow<PanelPicture?> = combine(store.flow, _pinned, state, Songs.track, dark) { s, pin, l, t, off ->
        val idle = wanted(s) && !off && s.enabled && (t == null || !t.playing && !s.showWhilePaused)
        (l as? LinkState.Ready)?.takeIf { pin == Pin.Clock || idle && pin == null }?.let { Triple(it.width to it.height, s.clockColour, s.clockDate) }
    }.distinctUntilChanged().transformLatest { look ->
        if (look == null) return@transformLatest emit(null)
        val (size, rgb, date) = look
        val awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BackpackArt:clock").apply { setReferenceCounted(false) }
        try {
            while (true) {
                awake.acquire(90_000) // the phone would otherwise sleep through the minutes
                val now = LocalDateTime.now()
                emit(Faces.clock(now, DateFormat.is24HourFormat(this@BackpackService), date, rgb, size.first, size.second))
                delay(60_050L - now.second * 1000 - now.nano / 1_000_000)
            }
        } finally { if (awake.isHeld) awake.release() }
    }

    private class ByHand(val level: Int, val until: Long)
    private val byHand = MutableStateFlow<ByHand?>(null)
    private val dark = MutableStateFlow(false)
    /** Null while the brightness does not follow the day. */
    private val dayLevel = MutableStateFlow<Int?>(null)
    /** Goes up when an alarm says the brightness is due, as [delay] stands still while the phone sleeps. */
    private val due = MutableStateFlow(0)

    /**
     * Keeps [Tempo] on the current song's beat, for the Beat light effect. Looks the tempo up online, so only when
     * online covers are allowed; nothing extra is sent (just title and artist, as the cover lookup already sends).
     */
    private suspend fun manageTempo() {
        combine(Songs.track, store.flow) { t, s -> t?.takeIf { it.playing && s.findMissing }?.let { Triple(it.title, it.artist, it.album) } to s.lastFmKey }
            .distinctUntilChanged().collectLatest { (song, key) ->
                if (song == null) { dev.vibribbonee.backpackart.play.Tempo.clear(); return@collectLatest }
                val (title, artist, album) = song
                val bpm = withContext(Dispatchers.IO) { runCatching { OnlineArt(key).bpm(title, artist, album) }.getOrNull() }
                dev.vibribbonee.backpackart.play.Tempo.set(bpm ?: 0, android.os.SystemClock.elapsedRealtime())
            }
    }

    /** A picture just saved by hand goes to LOY too, when the user wants that. Quietly: a failure only leaves it off LOY. */
    private fun toLoy(key: String, p: PanelPicture) {
        val s = store.now
        if (!s.loyKeepsPictures || s.loyGuest.isEmpty() || !director.savedByHand(key)) return
        scope.launch(Dispatchers.IO) {
            runCatching { s.loy().keepProgram(key, ProgramStore.file(p), p.width, p.height, p.animated) }
                .onFailure { Log.i(TAG, "LOY did not keep a picture: ${it.message}") }
        }
    }

    /**
     * Keeps a just-set password on LOY's server with [contact], when asked and LOY is allowed. Without a contact, one
     * kept there before is blanked, so LOY never hands back an old password.
     */
    private suspend fun tellLoy(password: String, contact: String?) {
        val s = store.now
        val name = s.name ?: return
        if (s.loyGuest.isEmpty() || (contact.isNullOrBlank() && !s.loyKeepsPassword)) return
        val keep = !contact.isNullOrBlank() && password.isNotEmpty()
        val ok = withContext(Dispatchers.IO) {
            val key = dev.vibribbonee.backpackart.art.LoyKey.known(this@BackpackService) ?: return@withContext false
            runCatching { dev.vibribbonee.backpackart.art.LoyLibrary.savePassword(name, if (keep) password else "", contact.orEmpty(), key) }.getOrDefault(false)
        }
        if (ok) store.update { it.copy(loyKeepsPassword = keep) }
        if (keep) _status.update { it.copy(message = tr(if (ok) R.string.password_kept_loy else R.string.password_not_kept_loy)) }
    }

    /**
     * On the host: a group on every backpack. Each step this backpack shows the next picture and every joined phone is
     * told to show its copy at once. Anything else shown here ends it.
     */
    private suspend fun playTogether() {
        val together = dev.vibribbonee.backpackart.party.Together
        together.hosting.collectLatest { r ->
            if (r == null) return@collectLatest
            var k = 0
            while (true) {
                val p = Pin.Program(r.numbers[k])
                pin(p)
                dev.vibribbonee.backpackart.party.PartyHost.together(r, k)
                delay(r.stepMs)
                if (_pinned.value != p || together.hosting.value !== r) { if (together.hosting.value === r) together.host(null); return@collectLatest }
                k = (k + 1) % r.numbers.size
            }
        }
    }

    /** The watch is followed while the Heart light shows on the backpack or its page is open, and only then. */
    private suspend fun manageHeart() {
        val heart = dev.vibribbonee.backpackart.play.Effect.HEART.ordinal
        combine(_pinned, dev.vibribbonee.backpackart.play.Heart.wanted, store.flow.map { it.heartWatch }) { pin, wanted, watch ->
            watch?.takeIf { wanted > 0 || (pin as? Pin.Live)?.let { it.game == dev.vibribbonee.backpackart.play.LiveGames.EFFECT && it.setup.effect == heart } == true }
        }.distinctUntilChanged().collectLatest { watch ->
            if (watch == null) dev.vibribbonee.backpackart.play.Heart.clear()
            else dev.vibribbonee.backpackart.ble.HeartWatch.follow(this, watch)
        }
    }

    private suspend fun manageBrightness() {
        val ready = link.state.map { (it as? LinkState.Ready)?.brightness }.distinctUntilChanged()
        combine(store.flow.map { s -> s.takeIf { s.dayOn } }.distinctUntilChanged { a, b -> a?.day == b?.day && a?.daySun == b?.daySun && a?.sunAt == b?.sunAt && (a == null) == (b == null) }, ready, byHand, due) { day, level, hand, _ -> Triple(day, level, hand) }
            .collectLatest { (daySettings, current, hand) ->
                val alarms = getSystemService(AlarmManager::class.java)
                if (daySettings == null) { dark.value = false; dayLevel.value = null; byHand.value = null; _status.update { it.copy(handUntil = null) }; return@collectLatest alarms.cancel(wake()) }
                while (true) {
                    val now = LocalTime.now(); val minute = now.hour * 60 + now.minute
                    val day = daySettings.dayToday()
                    val held = hand?.takeIf { System.currentTimeMillis() < it.until }
                    _status.update { it.copy(handUntil = held?.until) }
                    val level = held?.level ?: day.levelAt(minute)
                    dark.value = level == 0
                    dayLevel.value = level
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
        val wait = s.dayToday().untilPoint(now.hour * 60 + now.minute) * 60_000L - now.second * 1000
        byHand.value = ByHand(level, System.currentTimeMillis() + wait)
    }

    /** Only looks around while it matters: a display is there and the phone itself is quiet. */
    private suspend fun manageCast() {
        combine(store.flow, link.state, matrixLink.state, NowPlayingListener.track) { s, l, m, t -> s.cast && (l is LinkState.Ready || m is LinkState.Ready) && t?.playing != true }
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
                    val n = director.saveProgram(a.picture, store.now.gamma, store.now.playSeconds)
                    _status.update { it.copy(progress = null, message = tr(R.string.saved_as_program, n)) }
                    redraw.value++
                    listPrograms()
                }
                is Action.SaveAll -> {
                    val slots = a.pictures.mapIndexed { i, p ->
                        _status.update { it.copy(progress = i.toFloat() / a.pictures.size) }
                        director.saveProgram(p, store.now.gamma, store.now.playSeconds)
                    }
                    if (slots.isNotEmpty()) director.loop(slots)
                    _status.update { it.copy(progress = null, message = tr(R.string.saved_in_turn, slots.size)) }
                    redraw.value++
                    listPrograms()
                }
                is Action.SaveProgramAt -> {
                    director.saveProgramAt(a.picture, store.now.gamma, a.slot, store.now.playSeconds)
                    _status.update { it.copy(progress = null, message = tr(R.string.saved_as_program, a.slot)) }
                    redraw.value++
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
                is Action.PowerOn -> link.setPowerOn(a.state)
                is Action.HideAfter -> link.hideAfter(a.minutes)
                is Action.ScreenTimes -> link.setScreenTimes(a.between)
                is Action.UseProgram -> { director.useProgram(a.number); director.forget(); redraw.value++; listPrograms() }
                is Action.SaveDefault -> {
                    director.saveDefault(a.picture, store.now.gamma)
                    _status.update { it.copy(progress = null, message = tr(R.string.saved_on_the_backpack)) }
                    redraw.value++
                }
                is Action.DropCover -> { director.dropSaved(a.key); redraw.value++ }
                is Action.Show -> director.showAnimation(a.picture, store.now.gamma, a.name)
                is Action.Raw -> link.send(a.commands)
                Action.UseNormal -> {
                    director.removeDefault()
                    redraw.value++
                }
                is Action.PlayTogether -> {
                    val backpack = store.now.address ?: return
                    val ready = link.state.value as? LinkState.Ready ?: return
                    val keys = director.programs().associate { it.number to it.key }
                    // Only pictures this phone has a copy of can travel; the backpack cannot send them.
                    val sent = withContext(Dispatchers.IO) {
                        a.numbers.mapNotNull { n -> keys[n]?.let { k -> programs.read(backpack, k, ready.width, ready.height) }?.let { n to ProgramStore.file(it) } }
                    }.take(dev.vibribbonee.backpackart.party.Together.MAX_PICTURES)
                    if (sent.isEmpty()) _status.update { it.copy(message = tr(R.string.together_no_copies)) }
                    else {
                        dev.vibribbonee.backpackart.party.PartyHost.start(this)
                        dev.vibribbonee.backpackart.party.Together.host(dev.vibribbonee.backpackart.party.Together.Round(System.currentTimeMillis(), a.name, sent.map { it.first }, sent.map { it.second }, a.stepMs))
                    }
                }
                is Action.Follow -> {
                    val ready = link.state.value as? LinkState.Ready ?: return
                    val s = store.now
                    val pictures = dev.vibribbonee.backpackart.image.Pictures(ready.width, ready.height, s.crop, s.scaling, s.autoContrast)
                    val numbers = a.files.mapIndexed { i, f ->
                        dev.vibribbonee.backpackart.party.Together.copied(a.round, i, a.files.size)
                        val p = withContext(Dispatchers.Default) { pictures.decode(f) } ?: throw BackpackException(tr(R.string.together_bad_picture))
                        director.findOrSave(p, s.gamma)
                    }
                    listPrograms()
                    dev.vibribbonee.backpackart.party.Together.ready(a.round, numbers) { n -> pin(n?.let { Pin.Program(it) }) }
                }
                is Action.SetPassword -> {
                    link.request(Packets.setPassword(a.password))
                    justSet = a.password
                    store.update { it.copy(password = a.password) }
                    _status.update { it.copy(message = tr(R.string.password_set)) }
                    tellLoy(a.password, a.loyContact)
                }
                Action.RemovePassword -> {
                    link.request(Packets.removePassword())
                    justSet = ""
                    store.update { it.copy(password = "") }
                    _status.update { it.copy(message = tr(R.string.password_removed)) }
                    tellLoy("", null)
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

    /** Live games change their state from taps and from the frame loop, so both run on one thread at a time. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val oneAtATime = Dispatchers.Default.limitedParallelism(1)

    /** Runs the pinned live game: input as it comes, a frame every [FRAME_MS], and only the changed LEDs sent. */
    private suspend fun playLive() = pinned.map { it as? Pin.Live }.distinctUntilChanged().collectLatest { pin ->
        _liveFrame.value = null
        if (pin == null) return@collectLatest
        // A game with a bug stops with a message instead of taking the app down.
        try { runLive(pin) } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Log.w(TAG, "Game ${pin.game} failed", e)
            _status.update { it.copy(message = tr(R.string.game_stopped)) }
            if (_pinned.value == pin) _pinned.value = null
        }
    }

    private suspend fun runLive(pin: Pin.Live) {
        val clock = { android.os.SystemClock.elapsedRealtime() }
        val game = dev.vibribbonee.backpackart.play.Staged(pin.game, pin.setup, kotlin.random.Random.Default, clock())
        val screen = dev.vibribbonee.backpackart.play.Screen()
        while (liveInput.tryReceive().isSuccess) Unit // taps meant for the last game
        kotlinx.coroutines.coroutineScope {
            // Taps and frames take turns with the game: games are not made to be changed while they draw,
            // and a flood of taps changing one mid-frame made it misbehave.
            val turn = kotlinx.coroutines.sync.Mutex()
            launch { for (e in liveInput) turn.withLock { game.input(e, clock()) } }
            // Hot or cold: how near the backpack is, from its signal, smoothed so one odd reading does not jump.
            if (pin.game == dev.vibribbonee.backpackart.play.LiveGames.HOT_COLD) launch {
                var smooth: Float? = null
                while (true) {
                    link.rssi()?.let { r ->
                        val s = store.now
                        val now = smooth?.let { it + (r - it) * s.hotSteady } ?: r.toFloat()
                        smooth = now; _signal.value = now.toInt()
                        val level = ((now - (s.hotNear - s.hotRange)) / s.hotRange).coerceIn(0f, 1f)
                        turn.withLock { game.input(dev.vibribbonee.backpackart.play.Input.Near(level), clock()) }
                    }
                    delay(SIGNAL_MS)
                }
            }
            // The backpack gets the newest frame whenever it is ready for one, skipping any it was too slow for:
            // the game, the phone's picture and taps keep their own pace however slow the link is.
            launch {
                val diff = dev.vibribbonee.backpackart.play.LiveDiff
                // What the backpack shows, as far as we know. Each burst carries only what fits in about a frame's
                // time (`LiveBudget`); the rest of a big frame follows in the next bursts, part by part. Sending a
                // whole colourful frame at once took seconds and froze the game on the backpack.
                var before: IntArray? = null
                var entered = false
                var failed = 0
                val budget = dev.vibribbonee.backpackart.play.LiveBudget()
                _liveFrame.collect { frame ->
                    if (frame == null) return@collect
                    if (link.state.value !is LinkState.Ready) { entered = false; before = null; return@collect }
                    try {
                        if (!entered) { link.request(Packets.liveDrawing()); entered = true; before = null }
                        val all = diff.pieces(before, diff.thin(frame, budget.levels))
                        if (all.isEmpty()) return@collect
                        val sent = diff.pick(all, budget.packets, budget.turn)
                        val t = clock()
                        val ok = link.burst(sent.map { it.command })
                        budget.after(sent.size, clock() - t, ok, all.size)
                        // Part of a failed burst may have arrived: its LEDs are not known, so they go again.
                        // Only after a few failures in a row start the screen afresh.
                        if (ok) { before = diff.applied(before, sent, frame.size); failed = 0 }
                        else if (++failed >= 3) { before = null; failed = 0 }
                        else before = before?.let { diff.unsure(it, sent) }
                        if (!ok) delay(300) // let it catch up rather than pile more on
                    } catch (e: CancellationException) { throw e } catch (_: Exception) { entered = false; before = null }
                }
            }
            while (true) {
                val t = clock()
                turn.withLock {
                    game.tick(t); screen.clear(); game.draw(screen)
                    _liveFrame.value = screen.pixels.copyOf()
                    _liveFeedback.value = List(dev.vibribbonee.backpackart.play.Staged.MAX_PLAYERS) { game.feedback(it) }
                    _liveStage.value = game.stage
                    _livePhone.value = game.phone()?.let { PhoneFrame(it.width, it.height, it.pixels.copyOf()) }
                    _livePhones.value = List(dev.vibribbonee.backpackart.play.Staged.MAX_PLAYERS) { p -> if (p == 0) _livePhone.value else game.phone(p)?.let { PhoneFrame(it.width, it.height, it.pixels.copyOf()) } }
                    _liveOwn.value = List(dev.vibribbonee.backpackart.play.Staged.MAX_PLAYERS) { p -> game.backpack(p)?.pixels?.copyOf() }
                    _liveKeys.value = game.keys()
                    _liveHands.value = List(dev.vibribbonee.backpackart.play.Staged.MAX_PLAYERS) { game.hand(it) }
                }
                delay((FRAME_MS - (clock() - t)).coerceAtLeast(5))
            }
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
            .setContentTitle(if (label != null) tr(R.string.show_covers_from, label) else if (store.now.activeBackpack == null) tr(R.string.album_art_on_your_led_panel) else tr(R.string.album_art_on_your_backpack))
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .apply {
                // Android shows three buttons at most.
                if (label == null) addAction(button(tr(R.string.turn_off), TURN_OFF, 1))
                else { addAction(button(tr(R.string.show), SHOW_APP, 2)); addAction(button(tr(R.string.dont_show), HIDE_APP, 3)); addAction(button(tr(R.string.dont_ask), STOP_ASKING, 4)) }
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
        private val _matrix = MutableStateFlow(Status())
        /** The same for an LED panel, next to or instead of a backpack. */
        val matrix: StateFlow<Status> = _matrix
        private val _pinned = MutableStateFlow<Pin?>(null)
        val pinned: StateFlow<Pin?> = _pinned
        /** Shows [p] until it is taken away again with null. */
        fun pin(p: Pin?) {
            val before = _pinned.value
            _pinned.value = p
            if (p !is Pin.Picture && before is Pin.Picture) perform(Action.DropCover(Director.PINNED)) // its program, if it was too long for a preview
            val playing = { q: Pin? -> q is Pin.Game || q is Pin.Live }
            if (playing(before) && !playing(p)) press(GameKey.EXIT)
        }
        private val actions = Channel<Action>(Channel.BUFFERED)

        fun perform(a: Action) { actions.trySend(a) }
        private val keys = Channel<GameKey>(4, BufferOverflow.DROP_OLDEST)
        /** A button of the game on show. */
        fun press(key: GameKey) { keys.trySend(key) }
        private val liveInput = Channel<dev.vibribbonee.backpackart.play.Input>(64, BufferOverflow.DROP_OLDEST)
        /** A tap, button or movement for the live game on show. */
        fun play(e: dev.vibribbonee.backpackart.play.Input) { if (_pinned.value is Pin.Live) liveInput.trySend(e) }
        private val _liveFrame = MutableStateFlow<IntArray?>(null)
        /** What the live game on show looks like, for the phone's copy. */
        val liveFrame: StateFlow<IntArray?> = _liveFrame
        private val _liveFeedback = MutableStateFlow<List<dev.vibribbonee.backpackart.play.Feedback?>>(listOf(null, null))
        /** What each player's half of the phone says. */
        val liveFeedback: StateFlow<List<dev.vibribbonee.backpackart.play.Feedback?>> = _liveFeedback
        private val _liveStage = MutableStateFlow(dev.vibribbonee.backpackart.play.Stage(dev.vibribbonee.backpackart.play.Stage.Step.INTRO))
        /** Intro, countdown, playing or over, for the phone's controls. */
        val liveStage: StateFlow<dev.vibribbonee.backpackart.play.Stage> = _liveStage
        /** A game's own picture for the phone. */
        class PhoneFrame(val width: Int, val height: Int, val rgb: IntArray)
        private val _signal = MutableStateFlow<Int?>(null)
        /** The backpack's signal while Hot or cold runs, in dBm, smoothed. */
        val signal: StateFlow<Int?> = _signal
        private const val SIGNAL_MS = 300L
        private val _livePhone = MutableStateFlow<PhoneFrame?>(null)
        val livePhone: StateFlow<PhoneFrame?> = _livePhone
        private val _livePhones = MutableStateFlow<List<PhoneFrame?>>(emptyList())
        /** Each player's own phone picture, for joined phones. */
        val livePhones: StateFlow<List<PhoneFrame?>> = _livePhones
        private val _liveOwn = MutableStateFlow<List<IntArray?>>(emptyList())
        /** What each player's own backpack shows, when not the main picture. */
        val liveOwn: StateFlow<List<IntArray?>> = _liveOwn
        private val _liveKeys = MutableStateFlow<IntArray?>(null)
        /** For keyboard games, each letter's colour. */
        val liveKeys: StateFlow<IntArray?> = _liveKeys
        private val _liveHands = MutableStateFlow<List<dev.vibribbonee.backpackart.play.Hand?>>(emptyList())
        /** For card games, each player's own hand. */
        val liveHands: StateFlow<List<dev.vibribbonee.backpackart.play.Hand?>> = _liveHands
        private const val FRAME_MS = 70L
        fun clearMessage() = _status.update { it.copy(message = null) }

        fun canRun(context: Context) =
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

        /** Does nothing unless the switch is on and there is a display. */
        fun start(context: Context) {
            val s = SettingsStore.get(context).now
            if (!s.enabled || !s.hasDisplay || !canRun(context)) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, tr(R.string.backpack_connection), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
            context.startForegroundService(Intent(context, BackpackService::class.java))
        }
    }
}

/** Picks up again after a restart or an app update. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = BackpackService.start(context)
}
