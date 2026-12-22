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
class OnlineArt(private val lastFmKey: String, private val log: (String) -> Unit = {}) {
    /** A service could not be reached or refused, so finding nothing does not mean there is nothing. */
    @Volatile var failed = false; private set
    /** Why Last.fm turned the key down, in its own words. Null once it answers. */
    @Volatile var keyProblem: String? = null; private set
    @Volatile var keyWorks = false; private set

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
     * An animated cover. People upload GIF covers to Last.fm. Since December 2026 its API wants a key from a paid Pro account.
     * Its image server returns the original upload when asked for .gif; the caller checks whether it moves.
     */
    fun animated(title: String, artist: String, album: String, accept: (ByteArray) -> Boolean): ByteArray? {
        if (lastFmKey.isBlank() || artist.isBlank()) return null
        return attempt {
            lastFm(title, artist, album).map { it.substringBeforeLast('.') + ".gif" }
                .distinctBy { it.substringAfterLast('/') }
                .also { if (it.isEmpty()) log("Last.fm has no cover for this song") }
                .firstNotNullOfOrNull { url ->
                    val data = attempt { image(url) }
                    val moves = data != null && accept(data)
                    log("${url.substringAfterLast('/')}: ${data?.size ?: "no"} bytes, starts ${data?.take(4)?.joinToString("") { "%02x".format(it) }}, moves=$moves")
                    data?.takeIf { moves }
                }
        }
    }

    /**
     * An album's moving cover from Apple Music, as an MP4. Uses the free iTunes search and the album's public
     * page, so no key or account. Not an official interface: it may stop working. Null for the many albums without one.
     */
    fun appleVideo(title: String, artist: String, album: String): ByteArray? {
        if (artist.isBlank()) return null
        return attempt {
            val page = artists(artist).firstNotNullOfOrNull { a -> applePage(a, title, album) } ?: return@attempt null
            val playlist = AppleVideo.playlist(String(download(page, 5_000_000), Charsets.UTF_8))
            if (playlist == null) { log("Apple Music has no moving cover for this album"); return@attempt null }
            val size = AppleVideo.smallest(String(download(playlist, 500_000), Charsets.UTF_8), playlist) ?: return@attempt null
            val part = AppleVideo.start(String(download(size, 500_000), Charsets.UTF_8), size, APPLE_SECONDS) ?: return@attempt null
            download(part.url, MAX_IMAGE, first = part.bytes).also { log("Apple Music has a moving cover: ${it.size} bytes") }
        }
    }

    private fun applePage(artist: String, title: String, album: String): String? {
        fun search(kind: String, words: String) =
            json("https://itunes.apple.com/search?media=music&limit=10&entity=$kind&term=${enc("$artist $words")}").optJSONArray("results").rows()
                .filter { r -> artists(r.optString("artistName")).any { same(it, artist) } }
        val found = if (album.isNotBlank()) search("album", album).firstOrNull { sameAlbum(it.optString("collectionName"), album) }
            else search("song", plain(title)).firstOrNull { sameTitle(it.optString("trackName"), title) }
        return found?.optString("collectionViewUrl")?.substringBefore('?')?.ifBlank { null }
    }

    /** A cover named by a Cast device. Devices at home may serve theirs over plain http. */
    fun fromCast(link: String): ByteArray? = attempt { download(link, MAX_IMAGE, anyHost = true, home = true) }

    /** A picture from an address the user typed, with the animated version first where one can be derived. */
    fun fromLink(link: String, accept: (ByteArray) -> Boolean): ByteArray? =
        linkCandidates(link).firstNotNullOfOrNull { url -> attempt { download(url, MAX_IMAGE, anyHost = true) }?.takeIf(accept) }

    private fun <T> attempt(block: () -> T?): T? = try { block() } catch (e: IOException) {
        failed = true
        // Never log the address: it holds the key.
        log("Lookup failed: ${e.javaClass.simpleName} ${e.message.orEmpty().takeIf { it.startsWith("HTTP ") || it.startsWith("Unexpected") }.orEmpty()}"); null
    } catch (e: org.json.JSONException) { log("Lookup failed: unexpected answer"); null }

    /** The song's beats per minute from Deezer (it tags most tracks), or null when it is not known. Blocking. */
    fun bpm(title: String, artist: String, album: String): Int? {
        if (title.isBlank() || artist.isBlank()) return null
        for (a in artists(artist)) {
            val track = attempt {
                json("https://api.deezer.com/search?limit=10&q=${enc("$a ${plain(title)}")}").optJSONArray("data").rows()
                    .firstOrNull { same(it.optJSONObject("artist")?.optString("name"), a) && sameTitle(it.optString("title"), title) }
            }
            val value = track?.optDouble("bpm", 0.0)?.toInt() ?: 0
            if (value in 40..300) return value
        }
        return null
    }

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
        val base = "https://$LASTFM_API/2.0/?format=json&autocorrect=1&api_key=${enc(lastFmKey)}"
        return artists(artist).flatMap { a ->
            listOfNotNull(
                if (album.isBlank()) null else "album" to "&method=album.getInfo&artist=${enc(a)}&album=${enc(album)}",
                "track" to "&method=track.getInfo&artist=${enc(a)}&track=${enc(plain(title))}",
            ).flatMap { (root, query) ->
                val answer = if (keyProblem != null) null else attempt { json(base + query) }
                if (answer != null) keyWorks = true
                val r = answer?.optJSONObject(root)
                (if (root == "track") r?.optJSONObject("album") else r)?.optJSONArray("image").rows()
                    .map { it.optString("#text") }.reversed()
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
        if (url.isNullOrBlank()) null else attempt { download(url.replaceFirst("http://", "https://"), MAX_IMAGE) }

    /** @param first only this many bytes from the start. @param home also allow http, to addresses in a home network only. */
    private fun download(start: String, limit: Int, anyHost: Boolean = false, home: Boolean = false, first: Int? = null): ByteArray {
        var url = URL(start)
        repeat(5) {
            val safe = url.protocol == "https" || (home && url.protocol == "http" && isHome(url.host))
            if (!safe || !(anyHost || allowed(url.host))) throw IOException("Unexpected address: ${url.host}")
            val c = url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = 12000
                c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", USER_AGENT)
                if (first != null) c.setRequestProperty("Range", "bytes=0-${first - 1}")
                val status = c.responseCode
                if (status in 300..399) {
                    val next = URL(url, c.getHeaderField("Location") ?: throw IOException("Empty redirect"))
                    url = if (next.protocol == "http" && !(home && isHome(next.host))) URL("https", next.host, next.file) else next
                    return@repeat
                }
                if (status != 200 && url.host == LASTFM_API) {
                    // It explains itself in the body: 10 is an unknown key, 26 a blocked one, 33 one whose owner has no paid Pro account.
                    val why = runCatching { JSONObject(c.errorStream.use { String(it.readBytes(), Charsets.UTF_8) }) }.getOrNull()
                    val code = why?.optInt("error") ?: 0
                    val words = why?.optString("message").orEmpty().replace(lastFmKey, "<key>")
                    log("Last.fm error $code: $words")
                    if (status == 403) keyProblem = when (code) {
                        10 -> "it does not know this key. Use the API key, not the shared secret"
                        33 -> "the key is valid, but Last.fm wants a paid Pro account for cover lookups"
                        else -> "$words (error $code)"
                    }
                }
                if (status != 200 && !(first != null && status == 206)) throw IOException("HTTP $status")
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
        private const val LASTFM_API = "ws.audioscrobbler.com"
        private const val USER_AGENT = "BackpackArt/0.1 ( https://github.com/vibribbonee/led-backpack-album-art )"
        /** Last.fm's grey star, returned when it has no cover. */
        private const val LASTFM_BLANK = "2a96cbd8b46e442fc41c2b86b821562f"
        private val HOSTS = listOf(
            "deezer.com", "dzcdn.net", "audioscrobbler.com", "last.fm", "lastfm.freetls.fastly.net",
            "theaudiodb.com", "musicbrainz.org", "coverartarchive.org", "archive.org", "itunes.apple.com", "music.apple.com",
        )
        private val FEATURE = Regex("""\s*[\[(](?:feat\.?|ft\.?|featuring)\s+[^])]+[])]\s*$|\s+(?:feat\.?|ft\.?|featuring)\s+.+$""", RegexOption.IGNORE_CASE)
        private val SEPARATOR = Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+|,\s*|;\s*|\s+&\s+""", RegexOption.IGNORE_CASE)

        private const val MAX_IMAGE = 15_000_000
        private const val APPLE_SECONDS = 30.0
        private val EDITION = Regex("""\s*-\s*(?:Single|EP)$|\s*[\[(][^\])]*(?:edition|version|deluxe|remaster)[^\])]*[\])]\s*$""", RegexOption.IGNORE_CASE)
        private val LASTFM_PAGE = Regex("""last\.fm/.*/\+images/([0-9a-f]{32})""")
        private val LASTFM_IMAGE = Regex("""lastfm[^/]*\.(?:fastly|akamaized)\.net/i/u/[^/]+/([0-9a-f]{32})""")

        /** Last.fm shows animated covers as stills, but serves the original when asked for .gif. */
        internal fun linkCandidates(link: String): List<String> {
            val url = link.trim().let { if ("://" in it) it.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://") else "https://$it" }
            if (!url.startsWith("https://", ignoreCase = true)) return emptyList()
            val upload = (LASTFM_PAGE.find(url) ?: LASTFM_IMAGE.find(url))?.groupValues?.get(1)
            return listOfNotNull(upload?.let { "https://lastfm.freetls.fastly.net/i/u/ar0/$it.gif" }, url)
        }

        internal fun allowed(host: String) = HOSTS.any { host == it || host.endsWith(".$it") }
        internal fun plain(title: String) = title.replace(FEATURE, "").trim().ifEmpty { title }
        /** The full credit first, then the main artist alone. */
        internal fun artists(artist: String) = listOf(artist.trim(), artist.split(SEPARATOR, 2)[0].trim()).filter { it.isNotEmpty() }.distinct()
        internal fun same(a: String?, b: String) = letters(a.orEmpty()).let { it.isNotEmpty() && it == letters(b) }
        internal fun sameTitle(a: String, b: String) = same(a, b) || same(plain(a), plain(b))
        /** "Example" and "Example (Deluxe Edition)" share their cover closely enough. */
        internal fun sameAlbum(a: String, b: String) = same(a, b) || same(a.replace(EDITION, ""), b.replace(EDITION, ""))
        /** Private IPv4 addresses, written as numbers. A name could point anywhere. */
        internal fun isHome(host: String): Boolean {
            val n = host.split('.').map { it.toIntOrNull() ?: return false }
            if (n.size != 4 || n.any { it !in 0..255 }) return false
            return n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168)
        }
        internal fun letters(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFKD).filter { it.isLetterOrDigit() }
        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        private fun JSONArray?.rows() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    }
}
