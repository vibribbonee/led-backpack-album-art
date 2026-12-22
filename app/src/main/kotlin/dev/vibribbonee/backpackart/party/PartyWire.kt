package dev.vibribbonee.backpackart.party

import dev.vibribbonee.backpackart.play.Feedback
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.News
import dev.vibribbonee.backpackart.play.Stage
import java.util.Locale

/**
 * What phones in a party say to each other: one line of text per message. A joined phone sends its player's input;
 * the host answers with the player number, the game on show, where it is, and how that player is doing.
 */
object PartyWire {
    const val SERVICE = "_backpackart._tcp."
    const val HELLO = "HELLO 1"

    /** A joined phone's input, without the player: the host knows who sent it. */
    fun input(e: Input): String? = when (e) {
        is Input.Down -> "D"
        is Input.Up -> "U"
        is Input.Button -> "B ${e.button}"
        is Input.Touch -> "P ${e.x} ${e.y}"
        is Input.Aim -> "A ${f(e.dx)} ${f(e.dy)}"
        is Input.Tilt -> "T ${f(e.x)} ${f(e.y)}"
        is Input.Shake -> "K ${f(e.amount)}"
        is Input.Colour -> "H ${e.rgb and 0xFFFFFF}"
        Input.Start -> "S"
        is Input.Court -> e.line
        is Input.Near -> null // measured on the phone with the backpack, never sent
    }

    /** Back into input for [player]; null for anything else, so an odd line cannot break the game. */
    fun input(line: String, player: Int): Input? {
        val w = line.trim().split(' ')
        fun n(i: Int) = w.getOrNull(i)?.toFloatOrNull()?.takeIf { it.isFinite() }
        return when (w[0]) {
            "D" -> Input.Down(player)
            "U" -> Input.Up(player)
            "B" -> n(1)?.let { Input.Button(player, it.toInt().coerceIn(0, 31)) }
            "H" -> n(1)?.let { Input.Colour(player, it.toInt() and 0xFFFFFF) }
            // Up to a phone picture's size (Phone allows 128 × 256); the host fits it to what that player sees.
            "P" -> { val x = n(1); val y = n(2); if (x == null || y == null) null else Input.Touch(x.toInt().coerceIn(0, 255), y.toInt().coerceIn(0, 255), player) }
            "A" -> { val x = n(1); val y = n(2); if (x == null || y == null) null else Input.Aim(x.coerceIn(-1f, 1f), y.coerceIn(-1f, 1f), player) }
            "T" -> { val x = n(1); val y = n(2); if (x == null || y == null) null else Input.Tilt(x.coerceIn(-20f, 20f), y.coerceIn(-20f, 20f), player) }
            "K" -> n(1)?.let { Input.Shake(player, it.coerceIn(0f, 100f)) }
            "S" -> Input.Start
            // The ball handed back over the net, or missed: only short lines of numbers.
            "Q", "M" -> if (line.length <= 64) Input.Court(line.trim()) else null
            else -> null
        }
    }

    /** What the host tells a joined phone. */
    sealed interface News2 {
        data class You(val player: Int) : News2
        data class Game(val name: String?) : News2
        data class At(val stage: Stage) : News2
        data class Doing(val feedback: Feedback?) : News2
        data class Players(val count: Int) : News2
        /** The player's own cards. */
        data class Cards(val hand: dev.vibribbonee.backpackart.play.Hand?) : News2
        /** What the backpack shows, so a joined phone can draw on it. */
        class Frame(val rgb: IntArray) : News2
        /** The player's own phone picture. */
        class Phone(val width: Int, val height: Int, val rgb: IntArray) : News2
        /** What the player's own backpack shows, if it has one. */
        class Own(val rgb: IntArray) : News2
    }

    private fun pack(rgb: IntArray) = java.util.Base64.getEncoder().encodeToString(ByteArray(rgb.size * 3) { i -> (rgb[i / 3] shr (16 - 8 * (i % 3))).toByte() })
    private fun unpack(s: String) = java.util.Base64.getDecoder().decode(s).let { b -> IntArray(b.size / 3) { i -> (b[i * 3].toInt() and 255 shl 16) or (b[i * 3 + 1].toInt() and 255 shl 8) or (b[i * 3 + 2].toInt() and 255) } }

    fun encode(n: News2): String = when (n) {
        is News2.You -> "Y ${n.player}"
        is News2.Game -> "G ${n.name ?: "-"}"
        is News2.At -> "S ${n.stage.step.name} ${n.stage.count} ${n.stage.result ?: "-"} ${b(n.stage.lost)}"
        is News2.Doing -> n.feedback?.let { "F ${it.score} ${it.news.name}" } ?: "F -"
        is News2.Players -> "N ${n.count}"
        is News2.Cards -> n.hand?.let { h -> "R ${h.turn} ${b(h.shown)} ${b(h.myTurn)} ${b(h.choosing)} " + (h.cards.zip(h.playable).joinToString(",") { (c, p) -> "$c:${b(p)}" }.ifEmpty { "-" }) + " ${h.top} ${h.colour}" } ?: "R -"
        is News2.Frame -> "C " + pack(n.rgb)
        is News2.Phone -> "P ${n.width} ${n.height} " + pack(n.rgb)
        is News2.Own -> "O " + pack(n.rgb)
    }

    fun decode(line: String): News2? {
        val w = line.trim().split(' ')
        return runCatching {
            when (w[0]) {
                "Y" -> News2.You(w[1].toInt())
                "G" -> News2.Game(w[1].takeIf { it != "-" })
                "S" -> News2.At(Stage(Stage.Step.valueOf(w[1]), w[2].toInt(), w[3].takeIf { it != "-" }?.toInt(), w.getOrNull(4) == "1"))
                "F" -> News2.Doing(if (w[1] == "-") null else Feedback(w[1].toInt(), News.valueOf(w[2])))
                "N" -> News2.Players(w[1].toInt())
                "R" -> News2.Cards(if (w[1] == "-") null else dev.vibribbonee.backpackart.play.Hand(
                    if (w[5] == "-") emptyList() else w[5].split(',').map { it.substringBefore(':').toInt() },
                    if (w[5] == "-") emptyList() else w[5].split(',').map { it.substringAfter(':') == "1" },
                    w[3] == "1", w[4] == "1", w[1].toInt(), w[2] == "1", w.getOrNull(6)?.toIntOrNull() ?: -1, w.getOrNull(7)?.toIntOrNull() ?: -1))
                "C" -> News2.Frame(unpack(w[1]))
                "P" -> { val pw = w[1].toInt(); val ph = w[2].toInt(); require(pw in 1..128 && ph in 1..256); unpack(w[3]).let { require(it.size == pw * ph); News2.Phone(pw, ph, it) } }
                "O" -> News2.Own(unpack(w[1]))
                else -> null
            }
        }.getOrNull()
    }

    private fun b(v: Boolean) = if (v) "1" else "0"
    private fun f(v: Float) = String.format(Locale.ROOT, "%.4f", v)
}
