package dev.vibribbonee.backpackart.play

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** How close a photographed colour is to the one shown, 0 to 100. Hue counts most: photos come out darker than LEDs. */
internal fun closeness(shown: Int, photo: Int): Int {
    fun hsv(c: Int): FloatArray {
        val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        val h = when { d == 0f -> 0f; mx == r -> ((g - b) / d).mod(6f); mx == g -> (b - r) / d + 2; else -> (r - g) / d + 4 } * 60
        return floatArrayOf(h, if (mx == 0f) 0f else d / mx, mx)
    }
    val a = hsv(shown); val p = hsv(photo)
    val dh = abs(a[0] - p[0]).let { min(it, 360 - it) } / 180f // 0..1
    val weight = min(a[1], p[1]) // hue means little for greys
    val miss = dh * weight * 1.6f + abs(a[1] - p[1]) * 0.6f + abs(a[2] - p[2]) * 0.25f
    return (100 * (1 - miss)).toInt().coerceIn(0, 100)
}

/** Find something that colour and photograph it, before time runs out. Closest wins the most points; five rounds. */
class ColourHunt(random: Random, players: Int, now: Long) : LiveGame(random) {
    private val n = players.coerceIn(1, 4)
    private var round = 0
    private var colour = 0
    private var until = 0L
    private var showUntil = 0L
    private val photos = arrayOfNulls<Int>(4)
    private val got = IntArray(4)
    val total = IntArray(4)
    private var now = now
    private val over get() = round >= ROUNDS && now >= showUntil

    init { next(now) }

    private fun next(now: Long) {
        round++
        val h = random.nextFloat() * 360
        colour = hsvToRgb(h, random.nextDouble(0.7, 1.0).toFloat())
        photos.fill(null); got.fill(0)
        until = now + ROUND_MS; showUntil = 0
    }

    override fun result(): Int? {
        if (!over) return null
        if (n == 1) return -1
        val best = total.take(n).max()
        return total.take(n).indexOfFirst { it == best }.takeIf { total.take(n).count { it == best } == 1 } ?: -1
    }

    override fun feedback(player: Int) = if (player >= n) null else Feedback(total[player], when {
        over -> if (result() == player) News.WON else News.NONE
        showUntil > 0 -> if (got[player] == got.take(n).max() && got[player] > 0) News.POINT else News.NONE
        photos[player] != null -> News.READY
        else -> News.HOLD
    })

    override fun tick(now: Long) {
        this.now = now
        if (showUntil == 0L && (now >= until || (0 until n).all { photos[it] != null })) score(now)
        else if (showUntil > 0 && now >= showUntil && round < ROUNDS) next(now)
    }

    private fun score(now: Long) {
        for (p in 0 until n) got[p] = photos[p]?.let { closeness(colour, it) } ?: 0
        for (p in 0 until n) total[p] += got[p]
        showUntil = now + SHOW_MS
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Colour || e.player >= n || showUntil > 0) return
        photos[e.player] = e.rgb
    }

    override fun draw(s: Screen) {
        if (over) {
            s.centred("TOTAL", 2, Colours.GREY)
            for (p in 0 until n) s.centred("${total[p]}", 12 + p * 12, Colours.PLAYER[p], 2)
            return
        }
        if (showUntil == 0L) {
            s.fill(0, 0, 64, 50, colour)
            val left = ((until - now).coerceAtLeast(0) + 999) / 1000
            s.text("$round/$ROUNDS", 2, 55, Colours.GREY)
            s.text("$left", 64 - s.textWidth("$left") - 2, 55, if (left <= 5) Colours.RED else Colours.WHITE)
            for (p in 0 until n) s.fill(26 + p * 4, 56, 3, 3, if (photos[p] != null) Colours.PLAYER[p] else Colours.DIM)
            return
        }
        // Each player's photo under the colour, and how close it was.
        s.fill(0, 0, 64, 20, colour)
        val w = 64 / n
        for (p in 0 until n) {
            photos[p]?.let { s.fill(p * w + 2, 22, w - 4, 20, it) } ?: s.frame(p * w + 2, 22, w - 4, 20, Colours.GREY)
            val t = "${got[p]}"
            s.text(t, p * w + (w - s.textWidth(t)) / 2, 46, Colours.PLAYER[p])
        }
        s.centred("TOTAL ${total.take(n).joinToString(" ")}".take(16), 57, Colours.GREY)
    }

    private fun hsvToRgb(h: Float, s: Float): Int {
        val c = s; val x = c * (1 - abs((h / 60).mod(2f) - 1)); val m = 1 - c
        val (r, g, b) = when ((h / 60).toInt()) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
        return (((r + m) * 255).toInt() shl 16) or (((g + m) * 255).toInt() shl 8) or ((b + m) * 255).toInt()
    }

    companion object { const val ROUNDS = 5; const val ROUND_MS = 45_000L; const val SHOW_MS = 6_000L }
}

/**
 * A few duels in a row on one phone, with a running score: each minigame is introduced, played, and its winner gets
 * a star. First to [STARS] stars wins the evening.
 */
class Evening(random: Random, private val setup: Setup, now: Long, private val kinds: List<LiveGames> = listOf(LiveGames.REACTION, LiveGames.QUICK_DRAW, LiveGames.TUG_OF_WAR)) : LiveGame(random) {
    private val order = kinds.shuffled(random).toMutableList()
    private val seats = setup.seats.coerceIn(2, 4)
    val stars = IntArray(4)
    var kind = order.first(); private set
    private var game: LiveGame? = null
    private var cardUntil = 0L
    private var tallyUntil = 0L
    private var now = now
    private var number = 0

    init { start(now) }

    private fun start(now: Long) {
        if (order.isEmpty()) order += kinds.shuffled(random)
        kind = order.removeAt(0); number++
        cardUntil = now + CARD_MS; tallyUntil = 0
        game = kind.make(random, setup.copy(seats = seats), cardUntil)
    }

    override fun result(): Int? = (0 until seats).firstOrNull { stars[it] >= STARS }

    override fun feedback(player: Int): Feedback? {
        if (player >= seats) return null
        val g = game
        return if (g != null && now >= cardUntil && tallyUntil == 0L) g.feedback(player) else Feedback(stars[player], if (result() == player) News.WON else News.NONE)
    }

    override fun tick(now: Long) {
        this.now = now
        if (result() != null) return
        val g = game ?: return
        if (now < cardUntil) return
        if (tallyUntil == 0L) {
            g.tick(now)
            val r = g.result() ?: return
            // Tug of war with more than two is played in teams: everyone on the winning side gets a star.
            if (r in 0 until seats) for (p in 0 until seats) if (p == r || (kind == LiveGames.TUG_OF_WAR && seats > 2 && p % 2 == r)) stars[p]++
            tallyUntil = now + TALLY_MS
        } else if (now >= tallyUntil) start(now)
    }

    override fun input(e: Input, now: Long) {
        if (now < cardUntil || tallyUntil != 0L) return
        game?.input(e, now)
    }

    override fun draw(s: Screen) {
        val g = game ?: return
        when {
            result() != null || tallyUntil != 0L -> tally(s)
            now < cardUntil -> {
                s.centred("GAME $number", 4, Colours.GREY)
                s.centred(kind.name16, 14, Colours.YELLOW)
                kind.intro.forEachIndexed { i, line -> s.centred(line, 26 + i * 9, Colours.WHITE) }
                s.fill(0, 62, ((cardUntil - now) * 64 / CARD_MS).toInt(), 2, Colours.YELLOW)
            }
            else -> g.draw(s)
        }
    }

    private fun tally(s: Screen) {
        s.centred(if (result() != null) "${PLAYER_NAMES[result()!!]} WINS" else "STARS", 3, Colours.WHITE)
        for (p in 0 until seats) {
            val y = 14 + p * 12
            s.text(PLAYER_NAMES[p].take(1), 4, y + 1, Colours.PLAYER[p])
            for (k in 0 until STARS) star(s, 16 + k * 14, y + 3, if (k < stars[p]) Colours.YELLOW else Colours.DIM)
        }
    }

    private fun star(s: Screen, cx: Int, cy: Int, c: Int) {
        s.fill(cx - 1, cy - 3, 3, 7, c); s.fill(cx - 3, cy - 1, 7, 3, c); s.set(cx - 2, cy - 2, c); s.set(cx + 2, cy - 2, c); s.set(cx - 2, cy + 2, c); s.set(cx + 2, cy + 2, c)
    }

    companion object { const val STARS = 3; const val CARD_MS = 5_000L; const val TALLY_MS = 4_000L }
}
