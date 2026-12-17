package dev.vibribbonee.backpackart.art

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/** Looks up covers by title, artist and album. Blocking; call it off the main thread. */
class OnlineArt(private val lastFmKey: String) {

    /** A still cover, from the first service that knows the song. */
    fun cover(title: String, artist: String, album: String): ByteArray? {
        if (title.isBlank() || artist.isBlank()) return null
        val sources = listOf<() -> ByteArray?>(
            { deezer(title, artist, album) },
            { if (lastFmKey.isBlank()) null else lastFm(title, artist, album).firstNotNullOfOrNull { image(it) } },
            { audioDb(title, artist, album) },
            { musicBrainz(title, artist, album) },
        )
        return sources.firstNotNullOfOrNull { attempt(it) }
    }

    /**
     * An animated cover. Last.fm is the only free service where people upload GIF covers, so this needs a key.
     * Its image server returns the original upload when asked for .gif; the caller checks whether it moves.
     */
    fun animated(title: String, artist: String, album: String, accept: (ByteArray) -> Boolean): ByteArray? {
        if (lastFmKey.isBlank() || artist.isBlank()) return null
        return attempt {
            lastFm(title, artist, album).map { it.substringBeforeLast('.') + ".gif" }
                .distinctBy { it.substringAfterLast('/') }
                .firstNotNullOfOrNull { url -> attempt { image(url)?.takeIf(accept) } }
        }
    }

    private fun <T> attempt(block: () -> T?): T? = try { block() } catch (_: IOException) { null } catch (_: org.json.JSONException) { null }

    private fun deezer(title: String, artist: String, album: String): ByteArray? {
        for (a in artists(artist)) {
            val rows = json("https://api.deezer.com/search?limit=10&q=${enc("$a ${plain(title)}")}").optJSONArray("data").rows()
                .filter { same(it.optJSONObject("artist")?.optString("name"), a) && sameTitle(it.optString("title"), title) }
                .mapNotNull { it.optJSONObject("album") }
                .sortedByDescending { album.isNotBlank() && same(it.optString("title"), album) }
            rows.firstNotNullOfOrNull { image(it.optString("cover_big")) }?.let { return it }
        }
        return null
    }

    private fun lastFm(title: String, artist: String, album: String): List<String> {
        val base = "https://ws.audioscrobbler.com/2.0/?format=json&autocorrect=1&api_key=${enc(lastFmKey)}"
        return artists(artist).flatMap { a ->
            listOfNotNull(
                if (album.isBlank()) null else "album" to "&method=album.getInfo&artist=${enc(a)}&album=${enc(album)}",
                "track" to "&method=track.getInfo&artist=${enc(a)}&track=${enc(plain(title))}",
            ).flatMap { (root, query) ->
                val r = attempt { json(base + query) }?.optJSONObject(root)
                val images = (if (root == "track") r?.optJSONObject("album") else r)?.optJSONArray("image")
                images.rows().map { it.optString("#text") }.reversed()
                    .filter { it.isNotBlank() && LASTFM_BLANK !in it }.take(1)
            }
        }.distinct()
    }

    private fun audioDb(title: String, artist: String, album: String): ByteArray? {
        // 123 is the public key TheAudioDB documents for free use.
        val base = "https://www.theaudiodb.com/api/v1/json/123"
        for (a in artists(artist)) {
            if (album.isNotBlank()) {
                json("$base/searchalbum.php?s=${enc(a)}&a=${enc(album)}").optJSONArray("album").rows()
                    .filter { same(it.optString("strArtist"), a) && same(it.optString("strAlbum"), album) }
                    .firstNotNullOfOrNull { image(it.optString("strAlbumThumb")) }?.let { return it }
            }
            json("$base/searchtrack.php?s=${enc(a)}&t=${enc(plain(title))}").optJSONArray("track").rows()
                .filter { same(it.optString("strArtist"), a) && sameTitle(it.optString("strTrack"), title) }
                .firstNotNullOfOrNull { image(it.optString("strTrackThumb")) }?.let { return it }
        }
        return null
    }

    private fun musicBrainz(title: String, artist: String, album: String): ByteArray? {
        fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        val a = artists(artist).last()
        val releases = if (album.isNotBlank()) {
            json("https://musicbrainz.org/ws/2/release/?fmt=json&limit=5&query=${enc("release:${quote(album)} AND artist:${quote(a)}")}")
                .optJSONArray("releases").rows().filter { same(it.optString("title"), album) }
        } else {
            json("https://musicbrainz.org/ws/2/recording/?fmt=json&limit=5&query=${enc("recording:${quote(plain(title))} AND artist:${quote(a)}")}")
                .optJSONArray("recordings").rows().filter { sameTitle(it.optString("title"), title) }
                .flatMap { it.optJSONArray("releases").rows() }
        }
        return releases.map { it.optString("id") }.filter { it.isNotBlank() }.distinct().take(3)
            .firstNotNullOfOrNull { attempt { image("https://coverartarchive.org/release/$it/front-250") } }
    }

    private fun json(url: String) = JSONObject(String(download(url, 1_000_000), Charsets.UTF_8))

    private fun image(url: String?): ByteArray? =
        if (url.isNullOrBlank()) null else attempt { download(url.replaceFirst("http://", "https://"), 15_000_000) }

    private fun download(start: String, limit: Int): ByteArray {
        var url = URL(start)
        repeat(5) {
            if (url.protocol != "https" || !allowed(url.host)) throw IOException("Unexpected address: ${url.host}")
            val c = url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = 12000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", USER_AGENT)
                val status = c.responseCode
                if (status in 300..399) {
                    val next = URL(url, c.getHeaderField("Location") ?: throw IOException("Empty redirect"))
                    url = if (next.protocol == "http") URL("https", next.host, next.file) else next
                    return@repeat
                }
                if (status != 200) throw IOException("HTTP $status")
                val out = ByteArrayOutputStream()
                c.inputStream.use { s ->
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = s.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > limit) throw IOException("Too large")
                    }
                }
                return out.toByteArray()
            } finally { c.disconnect() }
        }
        throw IOException("Too many redirects")
    }

    companion object {
        private const val USER_AGENT = "BackpackArt/0.1 ( https://github.com/vibribbonee/led-backpack-album-art )"
        /** Last.fm's grey star, returned when it has no cover. */
        private const val LASTFM_BLANK = "2a96cbd8b46e442fc41c2b86b821562f"
        private val HOSTS = listOf(
            "deezer.com", "dzcdn.net", "audioscrobbler.com", "last.fm", "lastfm.freetls.fastly.net",
            "theaudiodb.com", "musicbrainz.org", "coverartarchive.org", "archive.org",
        )
        private val FEATURE = Regex("""\s*[\[(](?:feat\.?|ft\.?|featuring)\s+[^])]+[])]\s*$|\s+(?:feat\.?|ft\.?|featuring)\s+.+$""", RegexOption.IGNORE_CASE)
        private val SEPARATOR = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+|,\s*|;\s*|\s+&\s+""", RegexOption.IGNORE_CASE)

        internal fun allowed(host: String) = HOSTS.any { host == it || host.endsWith(".$it") }
        internal fun plain(title: String) = title.replace(FEATURE, "").trim().ifEmpty { title }
        /** The full credit first, then the main artist alone. */
        internal fun artists(artist: String) = listOf(artist.trim(), artist.split(SEPARATOR, 2)[0].trim()).filter { it.isNotEmpty() }.distinct()
        internal fun same(a: String?, b: String) = key(a.orEmpty()).let { it.isNotEmpty() && it == key(b) }
        internal fun sameTitle(a: String, b: String) = same(a, b) || same(plain(a), plain(b))
        private fun key(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFKD).filter { it.isLetterOrDigit() }
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private fun JSONArray?.rows() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    }
}
