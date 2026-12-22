package dev.vibribbonee.backpackart

import dev.vibribbonee.backpackart.ble.BackpackException
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Scaling
import dev.vibribbonee.backpackart.protocol.GameKey
import dev.vibribbonee.backpackart.protocol.Packets
import dev.vibribbonee.backpackart.protocol.Playback
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/** What [Director] needs from the backpack. */
interface Panel {
    suspend fun playback(): Playback?
    suspend fun play(p: Playback)
    suspend fun send(commands: List<Packets.Command>, progress: (Float) -> Unit)
    suspend fun request(command: Packets.Command)
    /** Used program numbers and the 20-byte keys they were saved with. */
    suspend fun storedKeys(): Map<Int, ByteArray>
}

/** Where covers come from. Each returns null when it has none. */
interface Covers {
    /** The user's own picture for this song or album. */
    suspend fun own(w: Wanted): PanelPicture?
    /** What the music app hands out. */
    suspend fun local(w: Wanted): PanelPicture?
    suspend fun animated(w: Wanted): PanelPicture?
    suspend fun missing(w: Wanted): PanelPicture?
}

/** Everything that decides what should be on the panel. A change in any of it means looking again. */
data class Wanted(
    /** Panel width and height, or null while there is no connection. */
    val size: Pair<Int, Int>?,
    val song: Song?,
    val own: OwnCover? = null,
    val crop: Boolean = true,
    val scaling: Scaling = Scaling.SHARP,
    val gamma: Float = 1.6f,
    val findMissing: Boolean = false,
    val findAnimated: Boolean = false,
    val lastFmKey: String = "",
    val blankWhenIdle: Boolean = false,
    val autoContrast: Boolean = false,
    val smoothCovers: Boolean = false,
    /** Something the user chose to show now. The clock arrives here as a picture. */
    val pinned: Pin? = null,
    /** The daily brightness is at its lowest: nothing but [pinned] shows. */
    val dark: Boolean = false,
    /** Goes instead of the normal picture when nothing is playing. */
    val clock: PanelPicture? = null,
    val redraw: Int = 0,
    /** Quarter turns clockwise, for an LED panel. The backpack turns pictures itself. */
    val turns: Int = 0,
)

/**
 * Decides what the backpack shows and when. Has no Android in it, so DirectorTest can run it against a pretend backpack.
 * [update] may be cancelled at any point, for example by the next song.
 */
class Director(
    private val panel: Panel,
    private val covers: Covers,
    private val memory: Memory,
    private val status: MutableStateFlow<Status>,
    /** Gets a copy of every picture that is saved on the backpack, with its key. */
    private val keep: (String, PanelPicture) -> Unit = { _, _ -> },
    private val clock: () -> Long = System::currentTimeMillis,
    /** Seconds a picture stays without the phone; [Packets.LONGEST] keeps it up for hours. */
    private val hold: () -> Int = { Packets.LONGEST },
    private val log: (String) -> Unit = {},
) {
    /** The file on the panel right now, so an unchanged cover is not sent twice. Null when unknown. */
    @Volatile private var onPanel: ByteArray? = null
    private var lastPin: Pin? = null
    /** Covers and the user's own actions run side by side. Without this, both could pick the same free program. */
    private val turn = Mutex()
    private var lastSize: Pair<Int, Int>? = null
    /** Asking takes a second, so this is kept until the connection drops. */
    private var keys: MutableMap<Int, ByteArray>? = null
    /** Animations the backpack would not take, by digest. Trying again with every song would not help. */
    private val refused = HashSet<String>()
    private val unwanted = ConcurrentHashMap.newKeySet<String>()

    suspend fun update(w: Wanted) {
        if (w.size != lastSize) { forget(); keys = null; refused.clear(); lastSize = w.size }
        if (w.size == null) return status.update { it.copy(showing = Showing.NOTHING, picture = null, progress = null) }
        val wait = when {
            w.pinned != null -> PIN_GRACE_MS
            w.dark || status.value.showing == Showing.CLOCK && w.song == null -> SKIP_GRACE_MS
            w.song != null -> SKIP_GRACE_MS // skipping through songs should not send every cover
            // After a reconnect the saved program is already showing, so there is nothing to keep up.
            w.blankWhenIdle && onPanel == null -> SKIP_GRACE_MS
            else -> PAUSE_GRACE_MS // a pause between songs should not flash the normal picture
        }
        coroutineScope {
            launch { rememberNormal() }
            delay(wait)
        }
        // A picture pinned again, like a second coin flip that lands the same way, plays again from the start.
        if (w.pinned is Pin.Picture && w.pinned !== lastPin) forget()
        lastPin = w.pinned
        when {
            w.pinned is Pin.Picture -> showPinned(w.pinned.picture, w.gamma)
            w.pinned is Pin.Program -> showProgram(w.pinned.number)
            w.pinned is Pin.Countdown -> run(w.pinned, Packets.countdown(((w.pinned.end - clock() + 500) / 1000).toInt().coerceAtLeast(0)))
            w.pinned is Pin.Stopwatch -> run(w.pinned, Packets.stopwatch())
            w.pinned is Pin.Game -> run(w.pinned, Packets.game(w.pinned.game.id), Packets.gameKey(GameKey.START))
            w.pinned is Pin.Live -> run(w.pinned) // the service draws it; this only keeps covers away
            w.dark -> show(PanelPicture.black(w.size.first, w.size.second), w.gamma, Showing.BLANK)
            w.song == null -> showIdle(w)
            else -> showCover(w)
        }
        dropUnwanted()
    }

    /**
     * With a short [hold], what this phone put up is shown again for another [hold] before it runs out, so it stays
     * while the phone is here and the backpack goes back to its own soon after the phone is gone. Nothing otherwise.
     */
    suspend fun keepUp() = turn.withLock {
        val h = hold()
        // Switched off: the picture on show still has its minute, so it gets the long time once.
        val wasShort = keptFor < Packets.LONGEST
        keptFor = h
        if (h >= Packets.LONGEST && !wasShort || onPanel == null || status.value.showing !in KEPT) return@withLock
        panel.request(Packets.keepShowing(memory.now.slotOnShow, h))
    }
    @Volatile private var keptFor = Packets.LONGEST

    /** Call when something else changed the panel, or a transfer failed half way. */
    fun forget() { onPanel = null }

    /** Back to what the backpack shows by itself. */
    suspend fun showNormal() = turn.withLock {
        val own = memory.now.defaultSlot?.let { Playback(1, 0, listOf(it)) }
        log("Back to the normal picture")
        (own ?: Playback.parse(memory.now.normalPlayback))?.let { panel.play(it) }
        forget()
        status.update { it.copy(showing = Showing.NORMAL, picture = null, progress = null, message = null) }
    }

    suspend fun show(p: PanelPicture, gamma: Float, what: Showing = Showing.COVER) = turn.withLock { send(p, gamma, what) }

    private suspend fun send(p: PanelPicture, gamma: Float, what: Showing) {
        try { sendOnce(p, gamma, what) } catch (e: BackpackException) {
            if (e.code != NO_ROOM || p.encode(gamma).size <= Packets.CHUNK) throw e
            // The picture on show takes memory too. A tiny black one in its place makes room for the next.
            log("No room beside the picture on show, so that one goes first")
            sendOnce(PanelPicture.black(p.width, p.height), gamma, what)
            sendOnce(p, gamma, what)
        }
    }

    private suspend fun sendOnce(p: PanelPicture, gamma: Float, what: Showing) {
        val file = p.encode(gamma)
        if (!file.contentEquals(onPanel)) {
            if (file.size > Packets.MAX_PREVIEW) throw BackpackException("This picture is too large to show without saving it")
            forget()
            val started = System.nanoTime()
            // Sending starts by clearing the slot. Clearing the one on show would let the saved program through.
            val slot = if (memory.now.slotOnShow == Packets.OTHER_PREVIEW_ID) Packets.PREVIEW_ID else Packets.OTHER_PREVIEW_ID
            panel.send(Packets.preview(p.width, p.height, file, slot, hold())) { f -> status.update { it.copy(progress = f) } }
            log("Sent ${file.size} bytes to slot $slot, ${p.frames.size} frame(s), in ${(System.nanoTime() - started) / 1_000_000} ms")
            onPanel = file
            memory.update { it.copy(slotOnShow = slot) }
        }
        status.update { it.copy(showing = what, picture = p, progress = null, message = null) }
    }

    private suspend fun showProgram(number: Int) = turn.withLock {
        val mark = byteArrayOf(number.toByte()) // we do not have its file, only its number
        if (!mark.contentEquals(onPanel)) {
            forget()
            panel.request(Packets.showStored(number, hold()))
            onPanel = mark
            memory.update { it.copy(slotOnShow = number - 1) }
        }
        status.update { it.copy(showing = Showing.PICTURE, picture = null, progress = null, message = null) }
    }

    /** A countdown, stopwatch or game, which the backpack does by itself. */
    private suspend fun run(pin: Pin, vararg start: Packets.Command) = turn.withLock {
        val mark = pin.toString().toByteArray()
        if (!mark.contentEquals(onPanel)) { forget(); start.forEach { panel.request(it) }; onPanel = mark }
        status.update { it.copy(showing = Showing.PICTURE, picture = null, progress = null, message = null) }
    }

    private suspend fun showPinned(p: PanelPicture, gamma: Float) {
        if (!p.animated) return show(p, gamma, Showing.PICTURE)
        if (p.encode(gamma).size > Packets.MAX_PREVIEW) show(p.first(), gamma, Showing.PICTURE) // something to see while the rest is sent
        if (showAnimation(p, gamma, PINNED)) status.update { it.copy(showing = Showing.PICTURE) }
        else status.update { it.copy(message = "The backpack did not take the animation, so this is its first frame") }
    }

    private suspend fun showCover(w: Wanted) {
        val own = covers.own(w)
        if (own != null && !own.animated) return show(own, w.gamma)
        // Animations take a while to send. The still cover fills that time.
        val local = covers.local(w)
        if (local != null) show(local, w.gamma)
        val moving = own ?: covers.animated(w)
        if (moving != null) {
            val name = w.own?.key ?: "found:${OwnCover.songKey(w.song!!.track)}"
            if (showAnimation(moving, w.gamma, name)) return
            if (local == null) return show(moving.first(), w.gamma)
        }
        if (local != null) return
        covers.missing(w)?.let { return show(it, w.gamma) }
        delay(ART_GRACE_MS) // players often name the song first and add its cover a moment later
        showIdle(w)
    }

    /**
     * Short animations are sent like a cover. Longer ones do not fit in the backpack's memory, so they are saved in
     * a free program, which also makes them start at once the next time. False when the backpack would not take it.
     */
    suspend fun showAnimation(p: PanelPicture, gamma: Float, name: String): Boolean = turn.withLock { sendAnimation(p, gamma, name) }

    private suspend fun sendAnimation(p: PanelPicture, gamma: Float, name: String): Boolean {
        val file = p.encode(gamma)
        if (file.contentEquals(onPanel)) return true
        val digest = md5(file).copyOf(8)
        val id = digest.joinToString("") { "%02x".format(it) }
        if (id in refused) return false
        try {
            if (file.size <= Packets.MAX_PREVIEW) { send(p, gamma, Showing.COVER); return true }
            val keys = storedKeys()
            // Sparing the storage: play what is already saved, else only as much as fits in a preview.
            if (memory.now.spareStorage && keys.values.none { it.startsWith(keyStart(COVER, name)) && it.copyOfRange(it.size - 8, it.size).contentEquals(digest) }) {
                send(shortened(p, gamma), gamma, Showing.COVER); return true
            }
            val about = keyStart(COVER, name)
            // The same animation may already be saved for another song: Apple's moving covers belong to the album.
            // Playing that one spares the backpack's storage a write and the user ten seconds of sending.
            val saved = keys.entries.firstOrNull { it.value.contentEquals(about + digest) }?.key
                ?: keys.entries.firstOrNull { (_, k) -> k.startsWith(MARK + COVER.toByte()) && k.copyOfRange(k.size - 8, k.size).contentEquals(digest) }?.key
            val slot = saved ?: slotFor(about, keys) ?: return false
            // Replacing the program that is on show would let the saved one through.
            if (saved == null && slot - 1 == memory.now.slotOnShow) send(p.first(), gamma, status.value.showing)
            forget()
            if (saved != null) { panel.request(Packets.showStored(saved)); keep((about + digest).hex(), p) } else store(slot, p, file, about + digest, stay = true)
            onPanel = file
            memory.update { it.copy(slotOnShow = slot - 1, coverSlots = it.coverSlots - slot + slot) }
            log(if (saved != null) "Showing saved program $slot" else "Saved ${file.size} bytes as program $slot")
            status.update { it.copy(showing = Showing.COVER, picture = p, progress = null, message = null) }
            return true
        } catch (e: BackpackException) {
            if (e.code == null) throw e // the connection, not the picture
            log("The backpack refused an animation of ${file.size} bytes: code ${e.code}")
            refused += id; forget()
            status.update { it.copy(progress = null) }
            return false
        }
    }

    /** The one used for an older version, a free one, or the cover that was shown longest ago. Never a program of the user's. */
    private suspend fun slotFor(about: ByteArray, keys: MutableMap<Int, ByteArray>): Int? {
        val ours = keys.filterValues { it.startsWith(MARK + COVER.toByte()) }.keys
        keys.entries.firstOrNull { it.value.startsWith(about) }?.let { return it.key }
        val free = (Packets.PROGRAMS downTo 1).firstOrNull { it !in keys }
        if (free != null && ours.size < MAX_SAVED_COVERS) return free
        val oldest = ours.minByOrNull { memory.now.coverSlots.indexOf(it) } ?: return null
        delete(oldest)
        return oldest
    }

    /** Frees the program of a cover that is no longer wanted, at the end of the next [update]. */
    fun dropSaved(name: String) { unwanted += name }

    private suspend fun dropUnwanted() = turn.withLock {
        for (name in unwanted.toList()) {
            val slots = storedKeys().filterValues { it.startsWith(keyStart(COVER, name)) }.keys.toList()
            // Deleting what is on show would let the saved program through.
            if (onPanel != null && slots.any { it - 1 == memory.now.slotOnShow }) continue
            slots.forEach { delete(it) }
            unwanted -= name
        }
    }

    /** Saves the picture for when nothing is playing. */
    suspend fun saveDefault(p: PanelPicture, gamma: Float) = turn.withLock {
        val file = p.encode(gamma)
        val keys = storedKeys()
        // Reuse our own program, otherwise take the highest free one: the vendor app fills them from 1.
        val about = keyStart(DEFAULT, "")
        val slot = memory.now.defaultSlot?.takeIf { keys[it]?.startsWith(about) == true }
            ?: (Packets.PROGRAMS downTo 1).firstOrNull { it !in keys }
            ?: throw BackpackException("The backpack has no free program left")
        forget()
        store(slot, p, file, about + md5(file).copyOf(8), stay = false)
        memory.update { it.copy(defaultSlot = slot, slotOnShow = slot - 1) }
    }

    /** A picture saved with this app, not a cover or a normal one: what may go to LOY when the user wants. */
    fun savedByHand(key: String) = key.startsWith((MARK + SAVED.toByte()).hex())

    suspend fun programs(): List<Program> = turn.withLock {
        storedKeys().toSortedMap().map { (number, key) ->
            Program(number, key = key.hex(), kind = when {
                number == memory.now.defaultSlot -> Program.Kind.NORMAL
                key.startsWith(MARK + COVER.toByte()) -> Program.Kind.COVER
                key.startsWith(MARK) -> Program.Kind.SAVED
                else -> Program.Kind.OTHER_APP
            })
        }
    }

    /** Saves a picture as a program of its own, without showing it for longer than the backpack insists on. */
    suspend fun saveProgram(p: PanelPicture, gamma: Float, seconds: Int = 0): Int = turn.withLock {
        val file = p.encode(gamma)
        val slot = (Packets.PROGRAMS downTo 1).firstOrNull { it !in storedKeys() } ?: throw BackpackException("The backpack has no free program left")
        forget()
        store(slot, p, file, MARK + SAVED.toByte() + md5(file), stay = false, seconds = seconds)
        memory.update { it.copy(slotOnShow = slot - 1) }
        slot
    }

    /** [p] as a saved program: the one already holding exactly it, else a new one. Its number. */
    suspend fun findOrSave(p: PanelPicture, gamma: Float, seconds: Int = 0): Int = turn.withLock {
        val file = p.encode(gamma)
        val key = MARK + SAVED.toByte() + md5(file)
        storedKeys().entries.firstOrNull { it.value.contentEquals(key) }?.let { return@withLock it.key }
        val slot = (Packets.PROGRAMS downTo 1).firstOrNull { it !in storedKeys() } ?: throw BackpackException("The backpack has no free program left")
        forget()
        store(slot, p, file, key, stay = false, seconds = seconds)
        memory.update { it.copy(slotOnShow = slot - 1) }
        slot
    }

    /** Saves [p] as program [slot], whatever was there: for the fixed programs such as [Packets.SIGNALS]. */
    suspend fun saveProgramAt(p: PanelPicture, gamma: Float, slot: Int, seconds: Int = 0) = turn.withLock {
        val file = p.encode(gamma)
        forget()
        store(slot, p, file, MARK + SAVED.toByte() + md5(file), stay = false, seconds = seconds)
        memory.update { it.copy(slotOnShow = slot - 1) }
    }

    suspend fun deleteProgram(number: Int) = turn.withLock {
        if (memory.now.slotOnShow == number - 1) forget()
        delete(number)
        if (memory.now.defaultSlot == number) memory.update { it.copy(defaultSlot = null) }
    }

    /** Plays [numbers] in turn when there is nothing else to show. */
    suspend fun loop(numbers: List<Int>) = turn.withLock {
        val ids = numbers.filter { it in storedKeys() }
        if (ids.isEmpty()) throw BackpackException("Those programs are no longer on the backpack")
        val p = Playback(0, 0, ids)
        panel.play(p) // now, or the old list would be read back as the normal one
        forget()
        memory.update { it.copy(normalPlayback = p.text(), defaultSlot = null) }
    }

    suspend fun useProgram(number: Int) = turn.withLock {
        if (number !in storedKeys()) throw BackpackException("That program is no longer on the backpack")
        memory.update { it.copy(defaultSlot = number) }
    }

    suspend fun removeDefault() = turn.withLock {
        val slot = memory.now.defaultSlot ?: return@withLock
        // Someone may have put another picture there in the vendor app.
        if (storedKeys()[slot]?.startsWith(keyStart(DEFAULT, "")) == true) delete(slot)
        memory.update { it.copy(defaultSlot = null) }
    }

    /** The longest start of [p] that fits in a preview, which the backpack does not keep in storage. */
    internal fun shortened(p: PanelPicture, gamma: Float): PanelPicture {
        var lo = 1; var hi = p.frames.size
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (PanelPicture(p.width, p.height, p.frames.take(mid)).encode(gamma).size <= Packets.MAX_PREVIEW) lo = mid else hi = mid - 1
        }
        return PanelPicture(p.width, p.height, p.frames.take(lo))
    }

    private suspend fun store(slot: Int, p: PanelPicture, file: ByteArray, key: ByteArray, stay: Boolean, seconds: Int = 0) {
        panel.send(Packets.store(slot, p.width, p.height, file, key, stay, seconds, hold())) { f -> status.update { it.copy(progress = f) } }
        memory.update { it.copy(storageWrites = it.storageWrites + 1) }
        keys?.put(slot, key)
        keep(key.hex(), p)
    }

    private suspend fun delete(slot: Int) {
        panel.request(Packets.deleteStored(slot))
        keys?.remove(slot)
        memory.update { it.copy(coverSlots = it.coverSlots - slot) }
    }

    private suspend fun storedKeys() = keys ?: panel.storedKeys().toMutableMap().also { keys = it }

    private suspend fun showIdle(w: Wanted) {
        val (width, height) = w.size ?: return
        if (w.clock != null) show(w.clock, w.gamma, Showing.CLOCK)
        else if (w.blankWhenIdle) show(PanelPicture.black(width, height), w.gamma, Showing.BLANK) else showNormal()
    }

    /** Notes what the backpack plays by itself. Only worth asking while it is doing that. */
    private suspend fun rememberNormal() {
        if (onPanel != null) return
        val p = panel.playback() ?: return
        if (p.ids.isEmpty() || p.ids.any { it > Packets.PROGRAMS } || p.ids == listOf(memory.now.defaultSlot)) return
        log("The backpack's own picture is ${p.index + 1} of ${p.ids.size}")
        memory.update { it.copy(normalPlayback = p.text()) }
    }

    companion object {
        /** What [keepUp] keeps showing: pictures this phone sent, not the backpack's own, timers or games. */
        private val KEPT = setOf(Showing.COVER, Showing.PICTURE, Showing.BLANK, Showing.CLOCK)
        /** With the safety net on: a minute after the phone is gone, the backpack shows its own again. */
        const val SAFETY_HOLD_S = 60
        /** Three tries before it runs out, so one lost packet does not let it go. */
        const val KEEP_UP_MS = SAFETY_HOLD_S * 1000L / 3
        /** Enough to send a score or drawing once instead of at every tap. */
        const val PIN_GRACE_MS = 150L
        const val SKIP_GRACE_MS = 600L
        const val PAUSE_GRACE_MS = 4000L
        const val ART_GRACE_MS = 1500L
        /** Leaves room for the programs people save in the vendor app. */
        const val MAX_SAVED_COVERS = 8

        /** The name under which a long animation the user shows is saved. */
        const val PINNED = "pinned"

        // Our keys: a mark, what it is, whose it is (8 bytes), which version (8 bytes).
        private val MARK = byteArrayOf('B'.code.toByte(), 'P'.code.toByte(), 'A'.code.toByte())
        private const val NO_ROOM = 10
        private const val DEFAULT = 1
        private const val COVER = 2
        private const val SAVED = 3
        private fun keyStart(kind: Int, name: String) = MARK + kind.toByte() + md5(name.toByteArray()).copyOf(8)
        private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
        private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b)
        private fun ByteArray.startsWith(o: ByteArray) = size >= o.size && copyOf(o.size).contentEquals(o)
    }
}
