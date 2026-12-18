package dev.vibribbonee.backpackart.ble

/**
 * When to try a direct connection and when to let Android wait in the background. No Android in it.
 *
 * Seen on a Pixel: the link drops now and then with HCI reason 8 (the radio lost the other side for a few
 * seconds), and the first direct attempt right after often fails while the display is still settling. A few quick
 * direct attempts bring it back in seconds. After that Android's background wait costs next to no battery, but on
 * some phones it never fires, so it gets a time limit and a direct attempt in between.
 */
internal class Reconnect {
    private var failures = 0

    /** True when the next attempt should be a background wait rather than a direct connection. */
    val background get() = failures >= QUICK_TRIES && (failures - QUICK_TRIES) % 2 == 0

    /** How long to pause before the next attempt. */
    val pauseMs get() = if (failures in 1 until QUICK_TRIES) 1500L else 3000L

    fun connected() { failures = 0 }
    fun failed() { failures++ }
    /** Bluetooth was off: start over with quick attempts once it is back. */
    fun reset() { failures = 0 }

    companion object {
        const val QUICK_TRIES = 3
        /** A background wait gives up after this long, so a phone that forgets it still tries again. */
        const val BACKGROUND_MS = 90_000L
    }
}
