package dev.vibribbonee.backpackart

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class Source { PHONE, CAST, NEARBY }

data class Track(
    val title: String, val artist: String, val album: String,
    val art: Bitmap?, val artUri: String?, val playing: Boolean,
    val source: Source = Source.PHONE,
) {
    val label get() = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" – ")
    fun sameSong(o: Track?) = o != null && title == o.title && artist == o.artist && album == o.album
}

/** A track as far as the panel is concerned: equal when the same song has the same cover. */
class Song(val track: Track) {
    private val look = track.art?.let(::fingerprint) ?: 0
    override fun equals(other: Any?) = other is Song && track.sameSong(other.track) && look == other.look && track.artUri == other.track.artUri
    override fun hashCode() = track.title.hashCode()

    // Players hand out a new copy of the same cover on every play or pause.
    private fun fingerprint(b: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b, 16, 16, true)
        return IntArray(256).also { small.getPixels(it, 0, 16, 0, 0, 16, 16) }.contentHashCode()
    }
}

/** What plays on the phone goes first, then what is being cast, then what the phone hears. */
fun pickSong(phone: Track?, cast: Track?, nearby: Track?): Track? =
    phone?.takeIf { it.playing } ?: cast?.takeIf { it.playing } ?: nearby ?: phone

/** The song that counts right now, whichever way it was found. */
object Songs { val track = combine(NowPlayingListener.track, CastWatcher.track, Nearby.track, ::pickSong) }

/** An app that has a song loaded. */
data class Player(val app: String, val playing: Boolean)

/** Which of [players] to follow, as an index. Android lists the most relevant one first. */
fun choosePlayer(players: List<Player>, settings: Settings): Int? {
    val wanted = players.indices.filter { settings.follows(players[it].app) }
    return wanted.firstOrNull { players[it].playing } ?: wanted.firstOrNull()
}

/**
 * Android only lets an app see other apps' players while it has notification access. It is used
 * for [MediaSessionManager], and when the user asks for it, for the one notification that names songs playing [Nearby].
 */
private const val FLASH_MS = 3000L
private const val FLASH_GAP_MS = 10_000L

class NowPlayingListener : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private val controllers = ArrayList<Pair<MediaController, MediaController.Callback>>()
    private val sessions by lazy { getSystemService(MediaSessionManager::class.java) }
    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    private val store by lazy { SettingsStore.get(this) }
    private var scope: CoroutineScope? = null

    override fun onListenerConnected() {
        val me = ComponentName(this, javaClass)
        sessions.addOnActiveSessionsChangedListener(onSessions, me, handler)
        watch(sessions.getActiveSessions(me))
        _connected.value = true
        running = this
        scope?.cancel()
        scope = MainScope().also { s -> s.launch { store.flow.map { Triple(it.allowedApps, it.ignoredApps, it.newAppsOn) }.distinctUntilChanged().collect { refresh() } } }
        // A song may have been named before this started, or before it was turned on.
        scope?.launch { store.flow.map { it.nearby }.distinctUntilChanged().collect { look() } }
    }

    /** Looks at what is there already, and whether Android hides it all. */
    private fun look() {
        if (!store.now.nearby) return
        val all = runCatching { activeNotifications }.getOrNull() ?: return
        _hidden.value = all.isEmpty()
        // Each time the app opens, so only a song that is not known yet: it would otherwise stay for longer.
        if (Nearby.track.value == null) all.forEach(::onNotificationPosted)
    }

    override fun onListenerDisconnected() {
        running = null
        scope?.cancel(); scope = null
        sessions.removeOnActiveSessionsChangedListener(onSessions)
        watch(emptyList())
        _connected.value = false
    }

    // Android hands over every silent notification. All but the one from Now Playing are dropped unread.
    override fun onNotificationPosted(n: StatusBarNotification?) {
        if (n != null) _hidden.value = false
        if (n != null && n.packageName in store.now.flashApps && !n.isOngoing && n.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0) flash(n.packageName)
        if (n == null || !store.now.nearby || !Nearby.isSong(n.packageName, n.notification.channelId)) return
        Nearby.heard(n.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(), Nearby.format(this))
        forgetNearby?.cancel()
        // It does not say when a song ends, only when the next one starts.
        forgetNearby = scope?.launch { delay(Nearby.KEEP_MS); Nearby.clear() }
    }
    private var forgetNearby: Job? = null
    private val flashed = HashMap<String, Long>()

    /** The app's icon on the backpack for [FLASH_MS], at most once in [FLASH_GAP_MS] per app; not over a game. */
    private fun flash(app: String) {
        val now = System.currentTimeMillis()
        if (now - (flashed[app] ?: 0) < FLASH_GAP_MS) return
        val before = BackpackService.pinned.value
        if (before is Pin.Game || before is Pin.Live) return
        val ready = BackpackService.status.value.link as? dev.vibribbonee.backpackart.ble.LinkState.Ready ?: return
        flashed[app] = now
        scope?.launch {
            val icon = runCatching { packageManager.getApplicationIcon(app) }.getOrNull() ?: return@launch
            val size = minOf(ready.width, ready.height) * 3 / 4
            val bmp = android.graphics.Bitmap.createBitmap(ready.width, ready.height, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(bmp).also { c -> icon.setBounds((ready.width - size) / 2, (ready.height - size) / 2, (ready.width + size) / 2, (ready.height + size) / 2); icon.draw(c) }
            val pin = Pin.Picture(dev.vibribbonee.backpackart.image.Pictures(ready.width, ready.height, false, dev.vibribbonee.backpackart.image.Scaling.SMOOTH).still(bmp))
            BackpackService.pin(pin)
            delay(FLASH_MS)
            if (BackpackService.pinned.value === pin) BackpackService.pin(before)
        }
    }

    private fun watch(list: List<MediaController>) {
        controllers.forEach { (c, cb) -> c.unregisterCallback(cb) }
        controllers.clear()
        for (c in list) {
            val cb = object : MediaController.Callback() {
                override fun onMetadataChanged(m: MediaMetadata?) = refresh()
                override fun onPlaybackStateChanged(s: PlaybackState?) = refresh()
                override fun onSessionDestroyed() = refresh()
            }
            c.registerCallback(cb, handler)
            controllers += c to cb
        }
        refresh()
    }

    private fun refresh() {
        val all = controllers.map { it.first }.filter { it.metadata != null }
        val players = all.map { Player(it.packageName, it.isPlaying()) }
        val new = players.filter { it.playing }.map { it.app } - store.now.seenApps
        if (new.isNotEmpty()) store.update { it.copy(seenApps = it.seenApps + new) }
        _asking.value = players.firstOrNull { it.playing && store.now.asksAbout(it.app) }?.app
        val c = choosePlayer(players, store.now)?.let { all[it] }
        _track.value = c?.metadata?.let { m ->
            fun s(vararg keys: String) = keys.firstNotNullOfOrNull { m.getString(it)?.trim()?.ifEmpty { null } }.orEmpty()
            Track(
                title = s(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                artist = s(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                album = s(MediaMetadata.METADATA_KEY_ALBUM),
                art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
                artUri = s(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI).ifEmpty { null },
                playing = c.isPlaying(),
            )
        }
    }

    private fun MediaController.isPlaying() = when (playbackState?.state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_SKIPPING_TO_NEXT,
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS, PlaybackState.STATE_FAST_FORWARDING -> true
        else -> false
    }

    companion object {
        private val _track = MutableStateFlow<Track?>(null)
        val track: StateFlow<Track?> = _track
        private val _asking = MutableStateFlow<String?>(null)
        /** An app that is playing while the user has not said yet whether it counts. */
        val asking: StateFlow<String?> = _asking
        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected
        private val _hidden = MutableStateFlow(false)
        /**
         * Android shows us no notification at all, so songs playing nearby cannot work. Version 0.1.0 asked for that, and
         * Android remembers it per phone. Only the user can allow silent ones again.
         */
        val hidden: StateFlow<Boolean> = _hidden
        private var running: NowPlayingListener? = null
        /** The user may have changed it just now. */
        fun lookAgain() { running?.look() }

        /** The name people know an app by, or null when it is not installed. */
        fun label(context: Context, app: String): String? = context.packageManager.run {
            runCatching { getApplicationLabel(getApplicationInfo(app, 0)).toString() }.getOrNull()
        }

        fun component(context: Context) = ComponentName(context, NowPlayingListener::class.java)
    }
}
