package dev.vibribbonee.backpackart.party

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The link a friend taps to join this phone's party straight from the app. The host's web join page offers it as
 * "Open in the app"; tapping it opens Backpack Art and connects to that host, no searching. Without the app the page
 * stays open in the browser and they play there instead, so one link works for everyone.
 */
object PartyLink {
    const val SCHEME = "backpackart"
    const val HOST = "join"

    /** An address and port waiting to be joined, set from a tapped link; cleared once the guest screen takes it. */
    val pending = MutableStateFlow<Pair<String, Int>?>(null)

    /** The app link for a host reachable at [address]:[port]. */
    fun forHost(address: String, port: Int) = "$SCHEME://$HOST?h=$address&p=$port"

    /** Pulls the address and port out of a tapped `backpackart://join?h=..&p=..`, or null if it is not one. */
    fun parse(uri: Uri?): Pair<String, Int>? {
        if (uri == null) return null
        return parse(uri.scheme, uri.host, uri.getQueryParameter("h"), uri.getQueryParameter("p"))
    }

    /** The pure core, so it can be tested without Android's Uri. */
    fun parse(scheme: String?, host: String?, h: String?, p: String?): Pair<String, Int>? {
        if (scheme != SCHEME || host != HOST) return null
        val address = h?.takeIf { it.isNotBlank() } ?: return null
        val port = p?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        return address to port
    }
}
