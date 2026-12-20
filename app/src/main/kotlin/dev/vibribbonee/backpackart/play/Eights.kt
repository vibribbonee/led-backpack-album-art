package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/** A card: colour 0 to 3 times ten, plus its number, 0 to 9. 0, 2, 5 and 8 do something: see [CardAction]. */
internal fun cardColour(c: Int) = c / 10
internal fun cardNumber(c: Int) = c % 10

/** What a card does, with the sign on its face. The same signs on the phone, the browser page and the backpack. */
enum class CardAction(val number: Int, val sign: String) {
    TURN_BACK(0, "⇄"), DRAW_TWO(2, "+2"), SKIP(5, "⊘"), WILD(8, "8");
    companion object { fun of(c: Int) = entries.firstOrNull { it.number == cardNumber(c) } }
}

/** The sign on a card's face: its number, or what it does. */
fun cardSign(c: Int) = CardAction.of(c)?.sign ?: "${cardNumber(c)}"

/**
 * Our own shedding card game, in the family of Crazy Eights: four colours of 0 to 9, twice over. Play a card of the
 * same colour or number as the top one. An 8 goes on anything and you pick the colour; a 2 makes the next player draw
 * two and miss their go; a 5 skips the next player; a 0 turns the order round (with two, it skips). No card to
 * play: draw one. First with an empty hand wins.
 *
 * Players [humans] first, then [bots] the phone plays. [passAround]: everyone shares one phone, so a hand shows only
 * after its player taps.
 */
class Eights(random: Random, humans: Int, bots: Int, val passAround: Boolean) : LiveGame(random) {
    val players = (humans + bots).coerceIn(2, 4)
    private val humans = humans.coerceIn(1, players)
    private val deck = ArrayDeque((0 until 4).flatMap { c -> (0..9).flatMap { n -> listOf(c * 10 + n, c * 10 + n) } }.shuffled(random))
    /** 1 round the table, -1 the other way after a 0. */
    private var way = 1
    private val pile = mutableListOf<Int>()
    val hands = List(players) { mutableListOf<Int>() }
    var turn = 0; private set
    /** The colour to match: the top card's, or the one picked for an 8. */
    var colour = 0; private set
    private var choosing = false
    private var drewThisTurn = false
    private var winner: Int? = null
    private var botAt = 0L
    private var now = 0L
    /** For a shared phone: the hand is hidden until its player says they have it. */
    private var revealed = !passAround
    private var said = ""; private var saidUntil = 0L

    init {
        repeat(START) { for (h in hands) h += draw() }
        var first = draw()
        while (CardAction.of(first) != null) { deck.addLast(first); first = draw() } // a plain number to start on
        pile += first; colour = cardColour(first)
        hands.forEach { it.sort() }
    }

    private fun draw(): Int {
        if (deck.isEmpty()) { val top = pile.removeLast(); deck.addAll(pile.shuffled(random)); pile.clear(); pile += top }
        return deck.removeFirstOrNull() ?: (random.nextInt(4) * 10 + random.nextInt(1, 10))
    }

    val top get() = pile.last()
    fun canPlay(c: Int) = cardNumber(c) == 8 || cardColour(c) == colour || cardNumber(c) == cardNumber(top)
    private fun isBot(p: Int) = p >= humans

    override fun result() = winner

    override fun hand(player: Int): Hand? {
        if (player >= humans) return null
        val mine = turn == player && winner == null
        // On a shared phone the one hand shown is the player's whose go it is.
        if (passAround) {
            if (player != 0) return null
            val h = hands[turn]
            return if (isBot(turn) || winner != null) Hand(emptyList(), emptyList(), false, false, turn, true)
            else if (!revealed) Hand(emptyList(), emptyList(), false, false, turn, false)
            else Hand(h.toList(), h.map(::canPlay), true, choosing, turn, true, top, colour)
        }
        val h = hands[player]
        return Hand(h.toList(), h.map { mine && canPlay(it) }, mine, mine && choosing, turn, true, top, colour)
    }

    override fun feedback(player: Int) = if (player >= players) null else Feedback(hands[player].size, when {
        winner == player -> News.WON
        winner != null -> News.LOST
        turn == player -> News.READY
        else -> News.NONE
    })

    override fun tick(now: Long) {
        this.now = now
        if (winner != null || !isBot(turn)) return
        if (botAt == 0L) { botAt = now + BOT_MS; return }
        if (now < botAt) return
        botAt = 0
        val h = hands[turn]
        // Keep the 8s for when nothing else goes; then the colour you have most of.
        val pick = h.filter(::canPlay).sortedBy { if (cardNumber(it) == 8) 1 else 0 }.firstOrNull()
        if (pick == null) { drawFor(turn); if (!h.any(::canPlay)) pass() ; return }
        play(turn, pick)
        if (choosing) choose(h.groupBy(::cardColour).maxByOrNull { it.value.size }?.key ?: random.nextInt(4))
    }

    override fun input(e: Input, now: Long) {
        if (winner != null) return
        if (e !is Input.Button) return
        val p = if (passAround) turn else e.player
        if (p != turn || isBot(p)) return
        if (passAround && !revealed) { if (e.button == SHOW) revealed = true; return }
        when {
            choosing -> if (e.button in CHOOSE until CHOOSE + 4) choose(e.button - CHOOSE)
            e.button == DRAW -> if (!drewThisTurn) { drawFor(p); if (!hands[p].any(::canPlay)) pass() } else pass()
            e.button in 0 until hands[p].size -> hands[p][e.button].let { if (canPlay(it)) play(p, it) }
        }
    }

    private fun drawFor(p: Int) { hands[p] += draw(); hands[p].sort(); drewThisTurn = true; say("${PLAYER_NAMES[p]} DRAWS") }

    private fun play(p: Int, c: Int) {
        hands[p].remove(c); pile += c; colour = cardColour(c)
        if (hands[p].isEmpty()) { winner = p; return }
        val next = (p + way).mod(players)
        when (CardAction.of(c)) {
            CardAction.WILD -> choosing = true
            CardAction.DRAW_TWO -> { repeat(2) { hands[next] += draw() }; hands[next].sort(); say("${PLAYER_NAMES[next]} +2"); advance(2) }
            CardAction.SKIP -> { say("SKIP ${PLAYER_NAMES[next]}"); advance(2) }
            CardAction.TURN_BACK -> if (players == 2) { say("SKIP ${PLAYER_NAMES[next]}"); advance(2) } else { way = -way; say("TURN BACK"); advance(1) }
            null -> advance(1)
        }
    }

    private fun choose(c: Int) { colour = c; choosing = false; advance(1) }
    private fun pass() = advance(1)

    private fun advance(by: Int) {
        turn = (turn + by * way).mod(players); drewThisTurn = false; botAt = 0
        revealed = !passAround
    }

    private fun say(s: String) { said = s; saidUntil = now + 1500 }

    override fun draw(s: Screen) {
        winner?.let { return s.wins(it) }
        // The pile in the middle, the colour to match round it, the deck beside it.
        val c = top
        s.frame(19, 13, 26, 36, CARD_COLOURS[colour])
        card(s, 21, 15, c, 22, 32)
        if (CardAction.of(c) == CardAction.WILD) s.fill(21, 15, 22, 4, CARD_COLOURS[colour])
        s.fill(50, 22, 10, 16, 0x303050); s.frame(50, 22, 10, 16, 0x6060A0)
        // Which way round it goes, with three or more.
        if (players > 2) { // a small arrow under the deck
            s.fill(52, 43, 7, 1, Colours.GREY)
            val tip = if (way > 0) 58 else 52; val back = if (way > 0) -1 else 1
            s.set(tip + back, 42, Colours.GREY); s.set(tip + back, 44, Colours.GREY); s.set(tip + 2 * back, 41, Colours.GREY); s.set(tip + 2 * back, 45, Colours.GREY)
        }
        // Each player's card count at their side; the one whose go it is, lit.
        val spots = listOf(32 to 56, 4 to 30, 32 to 2, 58 to 30)
        for (p in 0 until players) {
            val (x, y) = spots[(p - 0 + 4) % 4].let { if (players == 2 && p == 1) spots[2] else it }
            val t = "${hands[p].size}"
            val lit = p == turn
            if (lit) s.fill(x - 4, y - 1, 9 + s.textWidth(t) - 1, 7, Colours.PLAYER[p])
            s.text(t, x - s.textWidth(t) / 2, y, if (lit) Colours.BLACK else Colours.PLAYER[p])
        }
        if (now < saidUntil) { s.fill(0, 26, 64, 9, Colours.BLACK); s.centred(said, 28, Colours.WHITE) }
        else if (choosing) { s.fill(0, 26, 64, 9, Colours.BLACK); s.centred("PICK A COLOUR", 28, Colours.WHITE) }
    }

    /** A card's face: its colour (a wild 8 in all four), and its number or its sign drawn in LEDs. */
    private fun card(s: Screen, x: Int, y: Int, c: Int, w: Int, h: Int) {
        val col = CARD_COLOURS[cardColour(c)]
        s.fill(x, y, w, h, Colours.WHITE); s.fill(x + 2, y + 2, w - 4, h - 4, col)
        val cx = x + w / 2; val cy = y + h / 2
        when (CardAction.of(c)) {
            CardAction.WILD -> {
                val iw = (w - 4) / 2; val ih = (h - 4) / 2
                for (k in 0..3) s.fill(x + 2 + (k % 2) * iw, y + 2 + (k / 2) * ih, iw, ih, CARD_COLOURS[k])
                s.fill(cx - 6, cy - 9, 12, 18, Colours.BLACK); s.text("8", cx - 4, cy - 7, Colours.WHITE, 3)
            }
            CardAction.DRAW_TWO -> s.text("+2", cx - 7, cy - 5, Colours.WHITE, 2)
            CardAction.SKIP -> { // a ring with a bar through it
                for (k in 0 until 40) { val a = k * Math.PI / 20; s.set((cx + Math.cos(a) * 6.5).toInt(), (cy + Math.sin(a) * 6.5).toInt(), Colours.WHITE); s.set((cx + Math.cos(a) * 5.5).toInt(), (cy + Math.sin(a) * 5.5).toInt(), Colours.WHITE) }
                s.line(cx - 4, cy + 4, cx + 4, cy - 4, Colours.WHITE); s.line(cx - 4, cy + 3, cx + 3, cy - 4, Colours.WHITE)
            }
            CardAction.TURN_BACK -> { // two arrows, one each way
                s.fill(cx - 6, cy - 4, 11, 2, Colours.WHITE); s.line(cx + 2, cy - 7, cx + 5, cy - 4, Colours.WHITE); s.line(cx + 2, cy - 1, cx + 5, cy - 4, Colours.WHITE)
                s.fill(cx - 5, cy + 3, 11, 2, Colours.WHITE); s.line(cx - 2, cy, cx - 5, cy + 3, Colours.WHITE); s.line(cx - 2, cy + 6, cx - 5, cy + 3, Colours.WHITE)
            }
            null -> s.text("${cardNumber(c)}", cx - 4, cy - 7, Colours.WHITE, 3)
        }
    }

    companion object {
        const val START = 7
        const val DRAW = 20; const val CHOOSE = 21; const val SHOW = 25
        const val BOT_MS = 1100L
        val CARD_COLOURS = intArrayOf(0xE02828, 0x2860E8, 0x20B048, 0xE8B800)
    }
}
