package dev.vibribbonee.backpackart

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.LruCache
import dev.vibribbonee.backpackart.art.OnlineArt
import dev.vibribbonee.backpackart.ble.BackpackException
import dev.vibribbonee.backpackart.ble.BackpackLink
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.protocol.Packets
import dev.vibribbonee.backpackart.protocol.Playback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest

enum class Showing { NOTHING, COVER, NORMAL, BLANK }

data class Status(
    val link: LinkState = LinkState.Off,
    val showing: Showing = Showing.NOTHING,
    val picture: PanelPicture? = null,
    /** 0..1 while a picture is on its way to the backpack. */
    val progress: Float? = null,
    val message: String? = null,
    /** How Last.fm last answered. Null until it has been asked. */
    val lastFm: LastFm? = null,
)

/** @param problem why it refused [key], or null when it works. */
data class LastFm(val key: String, val problem: String?)

sealed interface Action {
    class SaveDefault(val picture: PanelPicture) : Action
    data object UseNormal : Action
    class Brightness(val level: Int) : Action
    class SetPassword(val password: String) : Action
    data object RemovePassword : Action
    /** Only sent by the debug build. */
    class Raw(val commands: List<dev.vibribbonee.backpackart.protocol.Packets.Command>) : Action
}

/** Runs while the switch is on: keeps the backpack connected and decides what it shows. */
class BackpackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store by lazy { SettingsStore.get(this) }
    private val link by lazy { BackpackLink(this) }
    private var started = false
    private var linkJob: Job? = null

    /** The file on the panel right now, so an unchanged cover is not sent twice. Null when unknown. */
    @Volatile private var onPanel: ByteArray? = null
    private val redraw = MutableStateFlow(0)

    /** Finished online lookups, including ones that found nothing. */
    private val lookups = LruCache<String, Deferred<ByteArray?>>(40)

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (!started) {
            started = true
            scope.launch { link.state.collect { s -> _status.update { it.copy(link = s) } } }
            scope.launch { manageLink() }
            scope.launch { managePicture() }
            scope.launch { for (a in actions) perform(a) }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        _status.value = Status(message = _status.value.message)
    }

    private suspend fun manageLink() {
        store.flow.map { Triple(it.enabled, it.address, it.password) }.distinctUntilChanged().collect { (enabled, address, password) ->
            if (!enabled || address == null) {
                // Leave the backpack as we found it before hanging up.
                withTimeoutOrNull(6000) { quietly { if (link.state.value is LinkState.Ready) showNormal() } }
                linkJob?.cancelAndJoin()
                stopSelf()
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

    private data class Wanted(
        val size: Pair<Int, Int>?, val song: Song?, val crop: Boolean, val gamma: Float,
        val missing: Boolean, val animated: Boolean, val key: String, val blank: Boolean, val redraw: Int,
    )
    private class Song(val track: Track) {
        private val look = track.art?.let(::fingerprint) ?: 0
        override fun equals(other: Any?) = other is Song && track.sameSong(other.track) && look == other.look && track.artUri == other.track.artUri
        override fun hashCode() = track.title.hashCode()
        // Players hand out a new copy of the same cover on every play or pause.
        private fun fingerprint(b: Bitmap): Int {
            val small = Bitmap.createScaledBitmap(if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b, 16, 16, true)
            return IntArray(256).also { small.getPixels(it, 0, 16, 0, 0, 16, 16) }.contentHashCode()
        }
    }

    private suspend fun managePicture() {
        val size = link.state.map { (it as? LinkState.Ready)?.let { r -> r.width to r.height } }.distinctUntilChanged()
        var lastSize: Pair<Int, Int>? = null
        combine(size, NowPlayingListener.track, store.flow, redraw) { sz, t, s, n ->
            val song = t?.takeIf { s.enabled && (it.playing || s.showWhilePaused) }?.let(::Song)
            Wanted(sz, song, s.crop, s.gamma, s.findMissing, s.findAnimated, s.lastFmKey, s.blankWhenIdle, n)
        }.distinctUntilChanged().collectLatest { w ->
            if (w.size != lastSize) { onPanel = null; lastSize = w.size }
            if (w.size == null) { _status.update { it.copy(showing = Showing.NOTHING, picture = null, progress = null) }; return@collectLatest }
            try {
                rememberNormal()
                if (w.song == null) {
                    // A pause between songs should not flash the normal picture. After a reconnect that is already showing.
                    delay(if (w.blank && onPanel == null) SKIP_GRACE_MS else PAUSE_GRACE_MS)
                    showIdle(w)
                } else {
                    delay(SKIP_GRACE_MS) // skipping through songs should not send every cover
                    showCover(w, w.song.track)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not update the backpack", e)
                _status.update { it.copy(message = e.message, progress = null) }
                onPanel = null
                if (link.state.value is LinkState.Ready) { delay(5000); redraw.value++ }
            }
        }
    }

    private suspend fun showCover(w: Wanted, track: Track) {
        val pictures = Pictures(w.size!!.first, w.size.second, w.crop)
        // A refused key stays unused until it is changed or the app restarts.
        val refused = status.value.lastFm?.let { it.key == w.key && it.problem != null } == true
        val online = OnlineArt(if (refused) "" else w.key) { Log.i(TAG, it) }
        val local = track.art?.let(pictures::still) ?: track.artUri?.let { readUri(it) }?.let(pictures::decode)
        if (local != null) send(local, w)
        val animated = if (!w.animated) null else lookup("gif", w.key, track, online) {
            online.animated(track.title, track.artist, track.album) { data -> pictures.decode(data)?.animated == true }
        }?.let(pictures::decode)
        if (animated != null) return send(animated, w)
        if (local != null) return
        val found = if (!w.missing) null else lookup("still", w.key, track, online) { online.cover(track.title, track.artist, track.album) }?.let(pictures::decode)
        if (found != null) return send(found, w)
        delay(ART_GRACE_MS) // players often name the song first and add its cover a moment later
        showIdle(w)
    }

    /** Lookups carry on when the song changes, so a slow service never holds up the next cover. */
    private suspend fun lookup(kind: String, key: String, t: Track, online: OnlineArt, find: () -> ByteArray?): ByteArray? {
        val id = listOf(kind, key, t.title, t.artist, t.album).joinToString("\u0000")
        val job = lookups.get(id) ?: scope.async(Dispatchers.IO) { runCatching(find).getOrNull() }.also { lookups.put(id, it) }
        val found = job.await()
        if (found == null && online.failed) lookups.remove(id) // no signal now does not mean no cover later
        if (online.keyProblem != null || online.keyWorks) _status.update { it.copy(lastFm = LastFm(key, online.keyProblem)) }
        return found
    }

    private suspend fun readUri(uri: String): ByteArray? = withContext(Dispatchers.IO) {
        // Web addresses are left to the online search, which the user has to switch on.
        if (!uri.startsWith("content://")) null
        else runCatching { contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() } }.getOrNull()
    }

    private suspend fun send(p: PanelPicture, w: Wanted, what: Showing = Showing.COVER) {
        val file = p.encode(w.gamma)
        if (!file.contentEquals(onPanel)) {
            onPanel = null
            val started = System.nanoTime()
            // Clearing the slot on show would let the saved program through.
            val slot = if (store.now.slotOnShow == Packets.OTHER_PREVIEW_ID) Packets.PREVIEW_ID else Packets.OTHER_PREVIEW_ID
            link.send(Packets.preview(p.width, p.height, file, slot)) { f -> _status.update { it.copy(progress = f) } }
            Log.i(TAG, "Sent ${file.size} bytes to slot $slot, ${p.frames.size} frame(s), in ${(System.nanoTime() - started) / 1_000_000} ms")
            onPanel = file
            store.update { it.copy(slotOnShow = slot) }
        }
        _status.update { it.copy(showing = what, picture = p, progress = null, message = null) }
    }

    /** Notes what the backpack plays by itself, unless that is our own preview. */
    private suspend fun rememberNormal() {
        val p = link.playback() ?: return
        Log.i(TAG, "Backpack is playing $p")
        if (onPanel != null || p.ids.any { it > Packets.PROGRAMS } || p.ids.isEmpty()) return
        if (store.now.defaultSlot != null && p.ids == listOf(store.now.defaultSlot)) return
        store.update { it.copy(normalPlayback = (listOf(p.mode, p.index) + p.ids).joinToString(",")) }
    }

    private suspend fun showIdle(w: Wanted) =
        if (w.blank) send(PanelPicture.black(w.size!!.first, w.size.second), w, Showing.BLANK) else showNormal()

    private suspend fun showNormal() {
        val slot = store.now.defaultSlot
        val normal = store.now.normalPlayback?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size >= 3 }
            ?.let { Playback(it[0], it[1], it.drop(2)) }
        Log.i(TAG, "Back to the normal picture")
        when {
            slot != null -> link.request(Packets.play(1, 0, listOf(slot)))
            normal != null -> link.request(Packets.play(normal.mode, normal.index, normal.ids))
        }
        onPanel = null
        _status.update { it.copy(showing = Showing.NORMAL, picture = null, progress = null, message = null) }
    }

    private suspend fun perform(a: Action) {
        try {
            when (a) {
                is Action.Brightness -> link.setBrightness(a.level)
                is Action.SaveDefault -> saveDefault(a.picture)
                is Action.Raw -> link.send(a.commands)
                Action.UseNormal -> {
                    store.now.defaultSlot?.let { link.request(Packets.deleteStored(it)) }
                    store.update { it.copy(defaultSlot = null) }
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
            _status.update { it.copy(message = e.message, progress = null) }
        }
    }

    private suspend fun saveDefault(p: PanelPicture) {
        val file = p.encode(store.now.gamma)
        val taken = link.storedKeys().keys + store.now.normalPlayback?.split(',')?.drop(2)?.mapNotNull { it.toIntOrNull() }.orEmpty()
        // Reuse our own slot, otherwise take the highest free one: the vendor app fills them from 1.
        val slot = store.now.defaultSlot ?: (60 downTo 1).firstOrNull { it !in taken }
            ?: throw BackpackException("The backpack has no free program left")
        val key = byteArrayOf(0, 0, 0, slot.toByte()) + MessageDigest.getInstance("MD5").digest(file)
        onPanel = null
        link.send(Packets.store(slot, p.width, p.height, file, key)) { f -> _status.update { it.copy(progress = f) } }
        store.update { it.copy(defaultSlot = slot) }
        _status.update { it.copy(progress = null, message = "Saved on the backpack") }
        redraw.value++
    }

    private suspend fun quietly(block: suspend () -> Unit) = try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { }

    private fun notification() = android.app.Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_backpack)
        .setContentTitle("Album art on your backpack")
        .setOngoing(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .build()

    companion object {
        private const val TAG = "BackpackService"
        private const val CHANNEL = "link"
        private const val SKIP_GRACE_MS = 600L
        private const val PAUSE_GRACE_MS = 4000L
        private const val ART_GRACE_MS = 1500L

        private val _status = MutableStateFlow(Status())
        val status: StateFlow<Status> = _status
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
