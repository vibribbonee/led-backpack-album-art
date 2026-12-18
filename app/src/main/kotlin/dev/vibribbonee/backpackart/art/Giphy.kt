package dev.vibribbonee.backpackart.art

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** One search result. [still] is a small picture for the list, [gif] the moving one for the panel. */
data class GiphyGif(val id: String, val title: String, val still: String, val gif: String)

class GiphyException(message: String, val keyProblem: Boolean = false) : IOException(message)

/**
 * GIF search on GIPHY, with the user's own API key. Only the search words, the key and the phone's address reach
 * GIPHY. No Android in it, so the parsing is tested on its own.
 */
object Giphy {
    const val PAGE = 24
    const val KEYS_PAGE = "https://developers.giphy.com/dashboard/"

    fun search(key: String, words: String, offset: Int = 0): List<GiphyGif> {
        val url = "https://api.giphy.com/v1/gifs/search?api_key=${enc(key.trim())}&q=${enc(words.trim())}" +
            "&limit=$PAGE&offset=$offset&rating=pg"
        return parse(String(get(url, MAX_ANSWER), Charsets.UTF_8))
    }

    /** The moving picture itself. */
    fun download(gif: GiphyGif): ByteArray = get(gif.gif, MAX_GIF)
    fun still(gif: GiphyGif): ByteArray = get(gif.still, MAX_STILL)

    internal fun parse(answer: String): List<GiphyGif> {
        val data = JSONObject(answer).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val images = o.optJSONObject("images") ?: return@mapNotNull null
            fun url(name: String) = images.optJSONObject(name)?.optString("url")?.takeIf { it.startsWith("https://") }
            // A small one is plenty for 64 LEDs, and quick to fetch.
            val gif = url("fixed_width_small") ?: url("fixed_width") ?: url("downsized") ?: return@mapNotNull null
            val still = url("fixed_width_small_still") ?: url("fixed_width_still") ?: gif
            GiphyGif(o.optString("id"), o.optString("title"), still, gif)
        }
    }

    internal fun allowed(host: String) = host == "giphy.com" || host.endsWith(".giphy.com")

    private fun get(start: String, limit: Int): ByteArray {
        var url = URL(start)
        repeat(4) {
            if (url.protocol != "https" || !allowed(url.host)) throw GiphyException("Unexpected address: ${url.host}")
            val c = url.openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = 12000
                c.instanceFollowRedirects = false
                when (val status = c.responseCode) {
                    in 300..399 -> { url = URL(url, c.getHeaderField("Location") ?: throw GiphyException("HTTP $status")); return@repeat }
                    401, 403 -> throw GiphyException("GIPHY did not accept the key", keyProblem = true)
                    429 -> throw GiphyException("GIPHY says too many searches for now. Try again in a while")
                    !in 200..299 -> throw GiphyException("HTTP $status")
                }
                return c.inputStream.use { input ->
                    val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > limit) throw GiphyException("Too large")
                    }
                    out.toByteArray()
                }
            } finally { c.disconnect() }
        }
        throw GiphyException("Too many redirects")
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private const val MAX_ANSWER = 512 * 1024
    private const val MAX_STILL = 256 * 1024
    private const val MAX_GIF = 4 * 1024 * 1024
}
