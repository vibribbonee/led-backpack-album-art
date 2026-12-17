package dev.vibribbonee.backpackart.art

import java.net.URL

/** Finds the video in an Apple Music album page and its playlists. Text in, addresses out. */
internal object AppleVideo {
    class Part(val url: String, val bytes: Int)

    private val VIDEO = Regex(""""video":"(https://[^"\\]+\.m3u8)"""")
    private val RESOLUTION = Regex("""RESOLUTION=(\d+)x(\d+)""")
    private val RANGE = Regex("""(\d+)@(\d+)""")

    /** The first one belongs to the album itself; later ones are about other albums. */
    fun playlist(page: String): String? {
        val own = page.substringAfter("\"videoArtwork\":", "").take(4000)
        if (!own.startsWith("{")) return null
        return VIDEO.find(own.substringAfter("\"motionDetailSquare\":", ""))?.groupValues?.get(1)
    }

    /** The smallest version in a format every phone can play. */
    fun smallest(master: String, base: String): String? {
        val lines = master.lines()
        return lines.indices.filter { lines[it].startsWith("#EXT-X-STREAM-INF") && "avc1" in lines[it] }
            .minByOrNull { RESOLUTION.find(lines[it])?.groupValues?.get(1)?.toInt() ?: Int.MAX_VALUE }
            ?.let { i -> lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } }
            ?.let { URL(URL(base), it.trim()).toString() }
    }

    /** All pieces are ranges of one file, so its first bytes are a playable video of at least [seconds]. */
    fun start(playlist: String, base: String, seconds: Double): Part? {
        var length = 0.0; var end = 0; var range: String? = null; var file: String? = null
        for (line in playlist.lines().map { it.trim() }) when {
            line.startsWith("#EXTINF:") -> { if (length >= seconds) break; length += line.substring(8).substringBefore(',').toDoubleOrNull() ?: return null }
            line.startsWith("#EXT-X-BYTERANGE:") -> range = line.substringAfter(':')
            line.isNotEmpty() && !line.startsWith("#") -> {
                val (n, at) = RANGE.find(range ?: return null)?.destructured ?: return null
                if (file != null && file != line) return null
                file = line; end = maxOf(end, n.toInt() + at.toInt())
            }
        }
        return file?.let { Part(URL(URL(base), it).toString(), end) }
    }
}
