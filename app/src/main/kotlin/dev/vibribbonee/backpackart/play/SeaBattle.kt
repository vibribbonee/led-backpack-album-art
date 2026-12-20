package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/**
 * Sea battle on one backpack: each fleet stays hidden on the phone, the backpack shows the sea being shot at, with
 * hits, misses and sunk ships for everyone around to see. Two players pass the phone between turns, or one plays
 * the phone. Ships of 5, 4, 3, 3 and 2 on 10 × 10, never touching; turns alternate.
 *
 * [apart]: a friend joined in party mode, so each has a phone of their own. No passing: both place at once, and
 * each backpack (the friend's too, with Mirror) shows its wearer's shots at the other's sea, never their own ships.
 *
 * The phone's picture ([phone], [PHONE_W] × [PHONE_H]) is tapped: while placing, the two buttons under the fleet;
 * while aiming, a square of the sea at the top; on the hand-over screen, anywhere.
 */
class SeaBattle(random: Random, private val vsPhone: Boolean, now: Long, private val apart: Boolean = false) : LiveGame(random) {
    enum class Phase { PLACING, PASS, AIM, RESULT, OVER }

    /** Per player: which ship (1 to 5) is on each square of their sea, 0 for water. */
    val fleet = Array(2) { IntArray(N * N) }
    /** Per player: shots at their sea, [MISS] or [HIT]. */
    val shots = Array(2) { IntArray(N * N) }
    var phase = Phase.PLACING; private set
    /** Whose go it is: placing, or shooting at the other's sea. */
    var turn = 0; private set
    private val ready = BooleanArray(2)
    private var last = -1
    private var lastAt = 0L
    private var until = 0L
    private var now = now
    private var winner: Int? = null

    init {
        place(0); place(1)
        if (vsPhone) ready[1] = true
    }

    override fun result() = winner.takeIf { phase == Phase.OVER }

    /** Puts [p]'s fleet somewhere new at random. */
    fun place(p: Int) {
        val sea = fleet[p]
        for (tries in 0 until 200) {
            sea.fill(0)
            if (SHIPS.withIndex().all { (i, len) -> fit(sea, i + 1, len, spaced = tries < 150) }) return
        }
    }

    private fun fit(sea: IntArray, id: Int, len: Int, spaced: Boolean): Boolean {
        repeat(300) {
            val across = random.nextBoolean()
            val x = random.nextInt(if (across) N - len + 1 else N); val y = random.nextInt(if (across) N else N - len + 1)
            val cells = (0 until len).map { k -> if (across) y * N + x + k else (y + k) * N + x }
            val clear = cells.all { c ->
                if (!spaced) sea[c] == 0
                else (-1..1).all { dy -> (-1..1).all { dx ->
                    val cx = c % N + dx; val cy = c / N + dy
                    cx !in 0 until N || cy !in 0 until N || sea[cy * N + cx] == 0
                } }
            }
            if (clear) { for (c in cells) sea[c] = id; return true }
        }
        return false
    }

    fun sunk(p: Int, id: Int) = (0 until N * N).all { fleet[p][it] != id || shots[p][it] == HIT }
    fun allSunk(p: Int) = (1..SHIPS.size).all { sunk(p, it) }

    /** The player whose picture the phone shows: on one's own against the phone, always the person. */
    private val viewer get() = if (vsPhone) 0 else turn

    override fun input(e: Input, now: Long) {
        this.now = now
        if (e !is Input.Touch) return
        if (apart) return inputApart(e)
        when (phase) {
            Phase.PLACING -> when {
                e.y in SHUFFLE_Y until SHUFFLE_Y + BUTTON_H -> place(turn)
                e.y in READY_Y until READY_Y + BUTTON_H -> {
                    ready[turn] = true
                    if (!ready[1 - turn]) { turn = 1 - turn; phase = Phase.PASS }
                    else { turn = 0; phase = if (vsPhone) Phase.AIM else Phase.PASS }
                }
            }
            Phase.PASS -> phase = if (ready[turn]) Phase.AIM else Phase.PLACING
            Phase.AIM -> if (!(vsPhone && turn == 1) && e.x in 0 until N * CELL && e.y in 0 until N * CELL) fire(e.y / CELL * N + e.x / CELL)
            else -> {}
        }
    }

    private fun inputApart(e: Input.Touch) {
        val p = e.player
        if (p !in 0..1) return
        when (phase) {
            Phase.PLACING -> if (!ready[p]) when {
                e.y in SHUFFLE_Y until SHUFFLE_Y + BUTTON_H -> place(p)
                e.y in READY_Y until READY_Y + BUTTON_H -> { ready[p] = true; if (ready[1 - p]) { turn = 0; phase = Phase.AIM } }
            }
            Phase.AIM -> if (p == turn && e.x in 0 until N * CELL && e.y in 0 until N * CELL) fire(e.y / CELL * N + e.x / CELL)
            else -> {}
        }
    }

    /** The player whose go it is shoots at square [at] of the other's sea. False if it was shot at before. */
    fun fire(at: Int): Boolean {
        val target = 1 - turn
        if (phase != Phase.AIM || shots[target][at] != 0) return false
        shots[target][at] = if (fleet[target][at] != 0) HIT else MISS
        last = at; lastAt = now
        phase = Phase.RESULT; until = now + SHOW_MS
        if (allSunk(target)) winner = turn
        return true
    }

    override fun tick(now: Long) {
        this.now = now
        when {
            phase == Phase.RESULT && now >= until -> when {
                winner != null -> phase = Phase.OVER
                else -> {
                    turn = 1 - turn
                    phase = if (vsPhone || apart) Phase.AIM else Phase.PASS
                    if (vsPhone && turn == 1) until = now + THINK_MS
                }
            }
            phase == Phase.AIM && vsPhone && turn == 1 && now >= until -> fire(aim())
        }
    }

    /** The phone's shot: finish off a ship it has hit, else search squares a ship could be on. */
    internal fun aim(): Int {
        val sea = shots[0]
        fun open(c: Int) = sea[c] == 0
        val wounded = (0 until N * N).filter { sea[it] == HIT && !sunk(0, fleet[0][it]) }
        if (wounded.isNotEmpty()) {
            // Two hits in a row: keep going along that line, either end.
            for (c in wounded) for ((dx, dy) in listOf(1 to 0, 0 to 1)) {
                val x = c % N; val y = c / N
                if (x + dx < N && y + dy < N && (y + dy) * N + x + dx in wounded) {
                    var a = c; while (a % N - dx >= 0 && a / N - dy >= 0 && a - dy * N - dx in wounded) a -= dy * N + dx
                    var b = c; while (b % N + dx < N && b / N + dy < N && b + dy * N + dx in wounded) b += dy * N + dx
                    val ends = listOfNotNull(
                        (a - dy * N - dx).takeIf { a % N - dx >= 0 && a / N - dy >= 0 && open(it) },
                        (b + dy * N + dx).takeIf { b % N + dx < N && b / N + dy < N && open(it) },
                    )
                    if (ends.isNotEmpty()) return ends.random(random)
                }
            }
            val next = wounded.flatMap { c -> neighbours(c) }.filter(::open)
            if (next.isNotEmpty()) return next.random(random)
        }
        val open = (0 until N * N).filter(::open)
        return open.filter { (it % N + it / N) % 2 == 0 }.ifEmpty { open }.random(random)
    }

    private fun neighbours(c: Int): List<Int> {
        val x = c % N; val y = c / N
        return listOfNotNull(if (x > 0) c - 1 else null, if (x < N - 1) c + 1 else null, if (y > 0) c - N else null, if (y < N - 1) c + N else null)
    }

    override fun draw(s: Screen) = board(s, if (apart) 0 else turn)

    override fun backpack(player: Int) = if (apart && player == 1) Screen().also { board(it, 1) } else null

    /** The sea [shooter] fires at, framed in their colour: what the backpack shows. */
    private fun board(s: Screen, shooter: Int) {
        winner?.takeIf { phase == Phase.OVER }?.let { w ->
            return s.wins(w)
        }
        s.clear()
        if (!ready[0] || !ready[1]) {
            s.centred("SEA", 8, Colours.BLUE, 2); s.centred("BATTLE", 22, Colours.BLUE, 2)
            if (apart) { s.centred("PLACING", 42, Colours.WHITE); s.centred("SHIPS", 50, Colours.WHITE); return }
            s.centred(PLAYER_NAMES[turn], 42, Colours.PLAYER[turn]); s.centred("PLACES SHIPS", 50, Colours.WHITE)
            return
        }
        val target = 1 - shooter
        // Brighter while it is this shooter's go.
        s.frame(0, 0, 64, 64, if (shooter == turn || !apart) Colours.PLAYER[shooter] else (Colours.PLAYER[shooter] shr 2) and 0x3F3F3F)
        sea(s, 2, 2, BIG, target, showShips = false)
        if (phase == Phase.RESULT && last >= 0 && shooter == turn) {
            val t = (now - lastAt).toInt()
            val cx = 2 + last % N * BIG + BIG / 2 - 1; val cy = 2 + last / N * BIG + BIG / 2 - 1
            val r = t / 120
            if (r in 1..5) {
                val c = if (shots[target][last] == HIT) (if (r % 2 == 0) Colours.YELLOW else Colours.WHITE) else 0x80C0FF
                for (k in 0 until 16) { val a = k * Math.PI / 8; s.set(cx + (r * 2 * Math.cos(a)).toInt(), cy + (r * 2 * Math.sin(a)).toInt(), c) }
            }
        }
    }

    /** One sea at ([x], [y]) in squares of [cell]: water, misses, hits, and sunk ships; ships too if [showShips]. */
    private fun sea(s: Screen, x: Int, y: Int, cell: Int, p: Int, showShips: Boolean) {
        for (c in 0 until N * N) {
            val px = x + c % N * cell; val py = y + c / N * cell
            val ship = fleet[p][c]
            val colour = when {
                shots[p][c] == HIT -> if (sunk(p, ship)) SUNK else Colours.RED
                shots[p][c] == MISS -> WATER
                showShips && ship != 0 -> SHIP
                else -> WATER
            }
            s.fill(px, py, cell - 1, cell - 1, colour)
            if (shots[p][c] == MISS) s.set(px + (cell - 1) / 2, py + (cell - 1) / 2, Colours.WHITE)
        }
    }

    override fun phone(): Screen = phone(0)!!

    override fun phone(player: Int): Screen? {
        if (!apart && player != 0 || player > 1) return null
        val s = Screen(PHONE_W, PHONE_H)
        val p = if (apart) player else viewer
        if (apart && phase == Phase.PLACING) {
            if (!ready[p]) {
                sea(s, 0, 0, CELL, p, showShips = true)
                button(s, SHUFFLE_Y, "SHUFFLE", 0x404050)
                button(s, READY_Y, "READY", Colours.PLAYER[p])
            } else {
                sea(s, 0, 0, CELL, p, showShips = true)
                s.centred("WAITING FOR", 70, Colours.WHITE); s.centred(PLAYER_NAMES[1 - p], 80, Colours.PLAYER[1 - p])
            }
            return s
        }
        when (phase) {
            Phase.PASS -> {
                s.clear(0x101018)
                s.centred("PASS TO", 30, Colours.WHITE); s.centred(PLAYER_NAMES[turn], 40, Colours.PLAYER[turn], 2)
                s.centred("TAP WHEN", 66, Colours.WHITE); s.centred("ONLY " + PLAYER_NAMES[turn], 74, Colours.WHITE); s.centred("CAN SEE", 82, Colours.WHITE)
            }
            Phase.PLACING -> {
                sea(s, 0, 0, CELL, turn, showShips = true)
                button(s, SHUFFLE_Y, "SHUFFLE", 0x404050)
                button(s, READY_Y, "READY", Colours.PLAYER[turn])
            }
            else -> {
                // Aiming at the other's sea on top; one's own, with their shots, underneath.
                sea(s, 0, 0, CELL, 1 - p, showShips = phase == Phase.OVER)
                s.text(if (phase == Phase.OVER) "" else if (vsPhone && turn == 1) "PHONE" else if (turn == p) "FIRE" else if (apart) "WAIT" else "", 1, 64, Colours.PLAYER[turn])
                sea(s, 20, 63, OWN, p, showShips = true)
            }
        }
        return s
    }

    private fun button(s: Screen, y: Int, label: String, colour: Int) {
        s.fill(2, y, PHONE_W - 4, BUTTON_H, colour); s.centred(label, y + (BUTTON_H - 5) / 2, Colours.WHITE)
    }

    companion object {
        const val N = 10
        val SHIPS = intArrayOf(5, 4, 3, 3, 2)
        const val MISS = 1
        const val HIT = 2
        /** Squares on the phone and on the backpack, and of one's own sea under the phone's. */
        const val CELL = 6
        const val BIG = 6
        const val OWN = 4
        const val PHONE_W = N * CELL
        const val PHONE_H = 104
        const val SHUFFLE_Y = 66
        const val READY_Y = 86
        const val BUTTON_H = 15
        const val SHOW_MS = 1500L
        const val THINK_MS = 900L
        private const val WATER = 0x002058
        private const val SHIP = 0x8090A0
        private const val SUNK = 0x601010
    }
}
