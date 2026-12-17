package dev.vibribbonee.backpackart

import android.content.ContentResolver
import android.net.Uri
import android.util.LruCache
import dev.vibribbonee.backpackart.art.OnlineArt
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Finds covers on the phone and, when allowed, online. [scope] outlives a song, so a slow lookup can finish. */
class PhoneCovers(
    private val scope: CoroutineScope,
    private val resolver: ContentResolver,
    private val ownCovers: OwnCoverStore,
    private val status: MutableStateFlow<Status>,
    private val log: (String) -> Unit,
) : Covers {
    private class Found(val picture: PanelPicture?)

    /** Finished lookups at panel size, including ones that found nothing. Counted in KB. */
    private val finished = object : LruCache<String, Found>(16 * 1024) {
        override fun sizeOf(key: String, value: Found) = 1 + (value.picture?.let { it.frames.size * it.width * it.height * 4 / 1024 } ?: 0)
    }
    private val running = ConcurrentHashMap<String, Deferred<PanelPicture?>>()

    override suspend fun own(w: Wanted) = withContext(Dispatchers.IO) { w.own?.let(ownCovers::read)?.let(pictures(w)::decode) }

    override suspend fun local(w: Wanted): PanelPicture? = withContext(Dispatchers.IO) {
        val t = w.song?.track
        t?.art?.let(pictures(w)::still) ?: t?.artUri?.let(::read)?.let(pictures(w)::decode)
            ?: if (t?.source != Source.CAST || t.artUri == null) null
            else lookup("cast", w) { art, _ -> art.fromCast(t.artUri)?.let(pictures(w)::decode) }
    }

    override suspend fun animated(w: Wanted) = if (!w.findAnimated) null else lookup("gif", w) { art, t ->
        val started = System.nanoTime()
        var moving = art.appleVideo(t.title, t.artist, t.album)?.let { data -> runCatching { pictures(w).loop(data, w.smoothCovers) }.getOrNull() }?.takeIf { it.animated }
        if (moving != null) log("Moving cover ready: ${moving.frames.size} frames after ${(System.nanoTime() - started) / 1_000_000} ms")
        else art.animated(t.title, t.artist, t.album) { data -> pictures(w).decode(data)?.takeIf { it.animated }.also { moving = it } != null }
        moving
    }

    override suspend fun missing(w: Wanted) = if (!w.findMissing && w.song?.track?.source != Source.NEARBY) null else lookup("still", w) { art, t ->
        art.cover(t.title, t.artist, t.album)?.let(pictures(w)::decode)
    }

    private fun pictures(w: Wanted) = Pictures(w.size!!.first, w.size.second, w.crop, w.scaling, w.autoContrast)

    private suspend fun lookup(kind: String, w: Wanted, find: (OnlineArt, Track) -> PanelPicture?): PanelPicture? {
        val t = w.song?.track ?: return null
        val id = listOf(kind, w.lastFmKey, w.size, w.crop, w.scaling, w.autoContrast, w.smoothCovers, t.title, t.artist, t.album, t.artUri).joinToString("\u0000")
        finished.get(id)?.let { return it.picture }
        return running.getOrPut(id) {
            scope.async(Dispatchers.IO, CoroutineStart.LAZY) { // await starts it, once it is in the list
                // A refused key stays unused until it is changed or the app restarts.
                val refused = status.value.lastFm?.let { it.key == w.lastFmKey && it.problem != null } == true
                val art = OnlineArt(if (refused) "" else w.lastFmKey, log)
                val found = runCatching { find(art, t) }.getOrNull()
                if (art.keyProblem != null || art.keyWorks) status.update { it.copy(lastFm = LastFm(w.lastFmKey, art.keyProblem)) }
                // No signal now does not mean no cover later.
                if (found != null || !art.failed) finished.put(id, Found(found))
                running.remove(id)
                found
            }
        }.await()
    }

    // Web addresses are left to the online search, which the user has to switch on.
    private fun read(uri: String): ByteArray? = if (!uri.startsWith("content://")) null
        else runCatching { resolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() } }.getOrNull()
}
