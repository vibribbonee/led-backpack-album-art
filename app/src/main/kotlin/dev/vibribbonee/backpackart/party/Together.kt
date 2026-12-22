package dev.vibribbonee.backpackart.party

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A play group on several backpacks at once, in step. The host phone sends each joined phone the group's pictures
 * once; that phone keeps them on its own backpack (re-using ones it already has). Then the host phone says which
 * picture is on, and every backpack switches to its copy together: the phones keep time, not the backpacks.
 *
 * Wire, host to guest: `L round count stepMs`, then `J round index base64` for each picture file, then `K round index`
 * on every change. `L -` ends it.
 */
object Together {
    /** On the host: what plays, its host program [numbers] and picture [files], [stepMs] each. */
    class Round(val id: Long, val name: String, val numbers: List<Int>, val files: List<ByteArray>, val stepMs: Long)

    private val _hosting = MutableStateFlow<Round?>(null)
    val hosting: StateFlow<Round?> = _hosting
    fun host(r: Round?) { _hosting.value = r }

    /** On a joined phone: how far its backpack is. */
    sealed interface Follow {
        data class Copying(val done: Int, val of: Int) : Follow
        data object Playing : Follow
    }
    private val _following = MutableStateFlow<Follow?>(null)
    val following: StateFlow<Follow?> = _following

    const val STOP = "L -"
    fun lines(r: Round): List<String> =
        listOf("L ${r.id} ${r.files.size} ${r.stepMs}") + r.files.mapIndexed { i, f -> "J ${r.id} $i ${java.util.Base64.getEncoder().encodeToString(f)}" }
    fun step(r: Round, index: Int) = "K ${r.id} $index"

    // A joined phone's side.
    private var round = -1L
    private var files = arrayOfNulls<ByteArray>(0)
    @Volatile private var slots: List<Int>? = null
    private var pending = -1

    /**
     * A line from the host, if it is one of these: true when it was. [copy] is asked, once all the pictures are in,
     * to keep them on this backpack and answer with their program numbers; [show] puts one on.
     */
    @Synchronized
    fun heard(line: String, copy: (Long, List<ByteArray>) -> Unit, show: (Int?) -> Unit): Boolean {
        val w = line.split(' ', limit = 4)
        if (w[0] !in setOf("L", "J", "K") || w.size < 2) return false
        if (line == STOP) { round = -1; slots = null; files = arrayOfNulls(0); _following.value = null; show(null); return true }
        val id = w[1].toLongOrNull() ?: return true
        when (w[0]) {
            "L" -> {
                val count = w.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..MAX_PICTURES } ?: return true
                round = id; files = arrayOfNulls(count); slots = null; pending = -1
                _following.value = Follow.Copying(0, count)
            }
            "J" -> if (id == round) {
                val i = w.getOrNull(2)?.toIntOrNull()?.takeIf { it in files.indices } ?: return true
                files[i] = runCatching { java.util.Base64.getDecoder().decode(w.getOrNull(3).orEmpty()) }.getOrNull()?.takeIf { it.size <= MAX_FILE }
                if (files.all { it != null }) copy(id, files.map { it!! })
            }
            "K" -> if (id == round) {
                val i = w.getOrNull(2)?.toIntOrNull() ?: return true
                pending = i
                slots?.getOrNull(i)?.let(show)
            }
        }
        return true
    }

    /** How far copying got, for [round]. */
    fun copied(id: Long, done: Int, of: Int) { if (id == round) _following.value = Follow.Copying(done, of) }

    /** The pictures of [id] are on this backpack as [numbers]: it joins in at the picture on now. */
    @Synchronized
    fun ready(id: Long, numbers: List<Int>, show: (Int?) -> Unit) {
        if (id != round) return
        slots = numbers
        _following.value = Follow.Playing
        numbers.getOrNull(pending)?.let(show)
    }

    /** Left the party: nothing follows any more. */
    @Synchronized
    fun left(show: (Int?) -> Unit) { if (round >= 0) { round = -1; slots = null; _following.value = null; show(null) } }

    const val MAX_PICTURES = 20
    const val MAX_FILE = 4 * 1024 * 1024
}
