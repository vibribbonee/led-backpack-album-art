package dev.vibribbonee.backpackart

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Songs that a Pixel phone recognises around it. Its notification is the only way to learn about them. */
object Nearby {
    const val KEEP_MS = 5 * 60_000L
    private const val SYSTEM = "com.google.android.as"
    private const val APP = "com.google.android.apps.pixel.nowplaying"
    /** "by" in a few languages, for when the phone's own wording cannot be read. */
    private val BY = listOf(" by ", " van ", " von ", " par ", " de ", " di ", " – ", " - ")

    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track

    fun isSong(app: String, channel: String?) =
        (app == SYSTEM || app == APP) && channel?.endsWith("MusicNotificationChannel") == true

    fun heard(text: String?, format: String?) { parse(text ?: return, format)?.let { _track.value = it } }
    fun clear() { _track.value = null }

    /** How this phone words it, such as "%1$s by %2$s". */
    fun format(context: Context): String? = listOf(SYSTEM, APP).firstNotNullOfOrNull { app ->
        runCatching {
            val r = context.packageManager.getResourcesForApplication(app)
            listOf(app, "com.google.intelligence.sense").map { r.getIdentifier("song_format_string", "string", it) }.firstOrNull { it != 0 }?.let(r::getString)
        }.getOrNull()
    }

    internal fun parse(text: String, format: String?): Track? {
        val between = format?.let { Regex("""^%1\${'$'}s(.+)%2\${'$'}s$""").find(it)?.groupValues?.get(1) }
        // The last one: "Stand by Me by Ben" is by Ben.
        val by = (listOfNotNull(between) + BY).firstOrNull { text.lastIndexOf(it) > 0 } ?: return null
        val at = text.lastIndexOf(by)
        val title = text.substring(0, at).trim(); val artist = text.substring(at + by.length).trim()
        return if (title.isEmpty() || artist.isEmpty()) null else Track(title, artist, "", null, null, true, Source.NEARBY)
    }
}
