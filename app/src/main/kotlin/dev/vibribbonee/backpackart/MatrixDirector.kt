package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.ble.BackpackException
import dev.vibribbonee.backpackart.image.PanelPicture
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What [MatrixDirector] needs from an LED panel. */
interface Matrix {
    /** Not stored. Only stays clear of the stored picture after [drawing]. */
    suspend fun live(rgb: IntArray)
    suspend fun store(gif: ByteArray, progress: (Float) -> Unit)
    suspend fun drawing(on: Boolean)
    suspend fun power(on: Boolean)
    suspend fun ownProgram()
}

/**
 * Decides what an LED panel shows, next to or instead of a backpack. Much simpler than [Director]: a panel shows
 * stills without storing them, has one place for animations, and can really be off.
 */
class MatrixDirector(
    private val panel: Matrix,
    private val covers: Covers,
    private val status: MutableStateFlow<Status>,
    private val log: (String) -> Unit = {},
) {
    private val turn = Mutex()
    private var lastSize: Pair<Int, Int>? = null
    /** Null when unknown, as after connecting. */
    private var lit: Boolean? = null
    private var drawing = false
    /** Null when unknown or dark. */
    private var onPanel: PanelPicture? = null
    private val refused = HashSet<Int>()

    suspend fun update(w: Wanted) {
        if (w.size != lastSize) { forget(); refused.clear(); lastSize = w.size }
        val (width, height) = w.size ?: return status.update { it.copy(showing = Showing.NOTHING, picture = null, progress = null) }
        val pinned = (w.pinned as? Pin.Picture)?.picture // the other kinds run on the backpack itself
        delay(when {
            pinned != null -> Director.PIN_GRACE_MS
            w.song != null || w.dark || onPanel == null || status.value.showing == Showing.CLOCK -> Director.SKIP_GRACE_MS
            else -> Director.PAUSE_GRACE_MS
        })
        when {
            pinned != null -> show(w, pinned.resized(width, height), Showing.PICTURE)
            w.dark -> goDark()
            w.song == null -> showIdle(w)
            else -> showCover(w)
        }
    }

    /** Call when a transfer failed half way. */
    fun forget() { onPanel = null; lit = null; drawing = false }

    /** Before hanging up. */
    suspend fun letGo(dark: Boolean) = if (dark) goDark() else showOwn()

    private suspend fun showCover(w: Wanted) {
        covers.own(w)?.let { return show(w, it, Showing.COVER) }
        val local = covers.local(w)
        if (local != null) show(w, local, Showing.COVER)
        val moving = covers.animated(w)
        if (moving != null) return show(w, moving, Showing.COVER)
        if (local != null) return
        covers.missing(w)?.let { return show(w, it, Showing.COVER) }
        delay(Director.ART_GRACE_MS) // players often name the song first and add its cover a moment later
        showIdle(w)
    }

    private suspend fun showIdle(w: Wanted) = when {
        w.clock != null -> show(w, w.clock, Showing.CLOCK)
        w.blankWhenIdle -> goDark()
        else -> showOwn()
    }

    private suspend fun show(w: Wanted, p: PanelPicture, what: Showing) = turn.withLock {
        val ready = p.turned(w.turns).darkened(w.gamma)
        if (onPanel?.sameAs(ready) != true) {
            onPanel = null
            if (!ready.animated || !store(ready)) live(ready)
            onPanel = ready
        }
        status.update { it.copy(showing = what, picture = p, progress = null, message = null) }
    }

    private suspend fun live(p: PanelPicture) {
        suspend fun send() {
            if (!drawing) { panel.drawing(true); drawing = true }
            panel.live(p.frames[0].rgb)
        }
        send()
        // A panel that was dark loses a live picture, so it gets it again. Sent first too, or the old one would light up.
        if (light()) send()
    }

    /** False when the panel would not take it. */
    private suspend fun store(p: PanelPicture): Boolean {
        val gif = p.gif(); val id = gif.contentHashCode()
        if (id in refused) return false
        val started = System.nanoTime()
        if (drawing) { panel.drawing(false); drawing = false }
        try {
            panel.store(gif) { f -> status.update { it.copy(progress = f) } }
        } catch (e: BackpackException) {
            if (e.code == null) throw e // the connection, not the picture
            log("The panel refused an animation of ${gif.size} bytes: ${e.code}")
            refused += id
            return false
        }
        log("Sent ${gif.size} bytes, ${p.frames.size} frames, in ${(System.nanoTime() - started) / 1_000_000} ms")
        light()
        return true
    }

    /** True when it had to be switched on. */
    private suspend fun light(): Boolean {
        if (lit == true) return false
        panel.power(true)
        lit = true; drawing = false // it may start its own program when it lights up
        return true
    }

    private suspend fun goDark() = turn.withLock {
        if (lit != false) { forget(); panel.power(false); lit = false }
        status.update { it.copy(showing = Showing.BLANK, picture = null, progress = null, message = null) }
    }

    private suspend fun showOwn() = turn.withLock {
        onPanel = null; drawing = false
        light()
        panel.ownProgram()
        status.update { it.copy(showing = Showing.NORMAL, picture = null, progress = null, message = null) }
    }
}
