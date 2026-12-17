package dev.vibribbonee.backpackart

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Track(
    val title: String, val artist: String, val album: String,
    val art: Bitmap?, val artUri: String?, val playing: Boolean,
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

/**
 * Android only lets an app see other apps' players while it has notification access. Nothing here reads
 * notifications; the access is used for [MediaSessionManager] alone.
 */
class NowPlayingListener : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private val controllers = ArrayList<Pair<MediaController, MediaController.Callback>>()
    private val sessions by lazy { getSystemService(MediaSessionManager::class.java) }
    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    override fun onListenerConnected() {
        val me = ComponentName(this, javaClass)
        sessions.addOnActiveSessionsChangedListener(onSessions, me, handler)
        watch(sessions.getActiveSessions(me))
        _connected.value = true
    }

    override fun onListenerDisconnected() {
        sessions.removeOnActiveSessionsChangedListener(onSessions)
        watch(emptyList())
        _connected.value = false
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
        // Android lists the most relevant player first.
        val all = controllers.map { it.first }.filter { it.metadata != null }
        val c = all.firstOrNull { it.isPlaying() } ?: all.firstOrNull()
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
        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected

        fun component(context: Context) = ComponentName(context, NowPlayingListener::class.java)
    }
}
