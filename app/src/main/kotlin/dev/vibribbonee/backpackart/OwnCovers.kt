package dev.vibribbonee.backpackart

import android.content.Context
import androidx.core.content.edit
import dev.vibribbonee.backpackart.art.OnlineArt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

/** A picture the user chose for a song or album. [file] gets a new name with every change, so a swap is noticed. */
data class OwnCover(val key: String, val file: String) {
    val wholeAlbum get() = key.startsWith("album:")

    companion object {
        fun songKey(t: Track) = key("song", OnlineArt.artists(t.artist).lastOrNull(), OnlineArt.plain(t.title))
        /** The main artist only: guests differ from song to song. */
        fun albumKey(t: Track) = key("album", OnlineArt.artists(t.artist).lastOrNull(), t.album)

        /** A song's own cover goes before its album's. */
        fun find(all: Map<String, OwnCover>, t: Track) = all[songKey(t)] ?: all[albumKey(t)]

        private fun key(kind: String, artist: String?, name: String): String? {
            val a = OnlineArt.letters(artist.orEmpty()); val n = OnlineArt.letters(name)
            return if (a.isEmpty() || n.isEmpty()) null else "$kind:$a|$n"
        }
    }
}

/** Keeps the files in the app's private storage. */
class OwnCoverStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("own_covers", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "own_covers").apply { mkdirs() }
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<Map<String, OwnCover>> = _flow

    /** What it is for, in words. Covers from before 0.5.0 only have a key without spaces. */
    fun label(c: OwnCover) = prefs.getString("label ${c.key}", null) ?: c.key.substringAfter('|')

    fun read(c: OwnCover): ByteArray? = runCatching { File(dir, c.file).readBytes() }.getOrNull()

    @Synchronized
    fun save(key: String, data: ByteArray, label: String) {
        prefs.edit { putString("label $key", label) }
        val name = "${System.currentTimeMillis()}-${Integer.toHexString(key.hashCode())}"
        File(dir, name).writeBytes(data)
        val old = _flow.value[key]
        store(_flow.value + (key to OwnCover(key, name)))
        old?.let { File(dir, it.file).delete() }
    }

    @Synchronized
    fun remove(c: OwnCover) {
        prefs.edit { remove("label ${c.key}") }
        store(_flow.value - c.key)
        File(dir, c.file).delete()
    }

    private fun store(all: Map<String, OwnCover>) {
        prefs.edit { putString("index", JSONObject(all.mapValues { it.value.file }).toString()) }
        _flow.value = all
    }

    private fun load(): Map<String, OwnCover> = runCatching {
        val o = JSONObject(prefs.getString("index", "{}").orEmpty())
        o.keys().asSequence().associateWith { OwnCover(it, o.getString(it)) }
    }.getOrDefault(emptyMap())

    companion object {
        @Volatile private var instance: OwnCoverStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: OwnCoverStore(context.applicationContext).also { instance = it }
        }
    }
}
