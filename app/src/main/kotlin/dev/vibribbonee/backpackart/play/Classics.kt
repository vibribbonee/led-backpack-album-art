package dev.vibribbonee.backpackart.play

import kotlin.random.Random

private const val WHITE_STONE = 0xE8E8E8

/** Who won on top, and the count under it. */
private fun Screen.result(text: String, colour: Int, count: String? = null) {
    val h = if (count == null) 16 else 23
    fill(4, 22, 56, h, Colours.BLACK); frame(4, 22, 56, h, colour); centred(text, 27, colour)
    if (count != null) centred(count, 35, Colours.WHITE)
}

/** Reversi on 8×8: place to flip the other's discs between yours. Red starts. Your possible moves show as dots. */
class Reversi(random: Random, private val vsPhone: Boolean) : LiveGame(random) {
    override fun result(): Int? {
        if (!over) return null
        val red = board.sumOf { row -> row.count { it == 0 } }; val blue = board.sumOf { row -> row.count { it == 1 } }
        return if (red > blue) 0 else if (blue > red) 1 else -1
    }
    val board = Array(8) { IntArray(8) { -1 } }
    var turn = 0; private set
    private var over = false
    private var phoneAt = 0L

    init { reset() }
    private fun reset() { board.forEach { it.fill(-1) }; board[3][3] = 1; board[4][4] = 1; board[3][4] = 0; board[4][3] = 0; turn = 0; over = false }

    fun flips(r: Int, c: Int, p: Int): List<Pair<Int, Int>> {
        if (board[r][c] >= 0) return emptyList()
        val all = mutableListOf<Pair<Int, Int>>()
        for (dr in -1..1) for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val line = mutableListOf<Pair<Int, Int>>()
            var rr = r + dr; var cc = c + dc
            while (rr in 0..7 && cc in 0..7 && board[rr][cc] == 1 - p) { line += rr to cc; rr += dr; cc += dc }
            if (line.isNotEmpty() && rr in 0..7 && cc in 0..7 && board[rr][cc] == p) all += line
        }
        return all
    }

    private fun moves(p: Int) = (0 until 64).filter { flips(it / 8, it % 8, p).isNotEmpty() }

    fun place(r: Int, c: Int): Boolean {
        val f = flips(r, c, turn)
        if (over || f.isEmpty()) return false
        board[r][c] = turn; f.forEach { (a, b) -> board[a][b] = turn }
        turn = 1 - turn
        if (moves(turn).isEmpty()) { turn = 1 - turn; if (moves(turn).isEmpty()) over = true }
        return true
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch) return
        if (over) return reset()
        if (vsPhone && turn == 1) return
        if (place(e.y / 8, e.x / 8)) phoneAt = now + 700
    }

    override fun tick(now: Long) {
        if (!vsPhone || turn != 1 || over || now < phoneAt) return
        val m = moves(1).maxBy { val r = it / 8; val c = it % 8; WEIGHT[r][c] * 10 + flips(r, c, 1).size + random.nextDouble() }
        place(m / 8, m % 8)
        if (turn == 1) phoneAt = now + 700 // the other had to pass
    }

    override fun draw(s: Screen) {
        s.clear(0x003010)
        for (k in 0..8) { s.fill(k * 8 - (if (k == 8) 1 else 0), 0, 1, 64, 0x001A08); s.fill(0, k * 8 - (if (k == 8) 1 else 0), 64, 1, 0x001A08) }
        for (r in 0..7) for (c in 0..7) when (board[r][c]) {
            0 -> s.disc(c * 8 + 4, r * 8 + 4, 3, Colours.RED)
            1 -> s.disc(c * 8 + 4, r * 8 + 4, 3, Colours.BLUE)
        }
        if (!over) for (m in moves(turn)) s.fill(m % 8 * 8 + 3, m / 8 * 8 + 3, 2, 2, if (turn == 0) 0x601010 else 0x102060)
        if (over) {
            val red = board.sumOf { row -> row.count { it == 0 } }; val blue = board.sumOf { row -> row.count { it == 1 } }
            s.result(if (red > blue) "RED WINS" else if (blue > red) "BLUE WINS" else "DRAW", if (red > blue) Colours.RED else if (blue > red) Colours.BLUE else Colours.WHITE, "$red - $blue")
        }
    }

    companion object {
        private val WEIGHT = arrayOf(
            intArrayOf(9, -3, 2, 2, 2, 2, -3, 9), intArrayOf(-3, -4, 0, 0, 0, 0, -4, -3), intArrayOf(2, 0, 1, 1, 1, 1, 0, 2), intArrayOf(2, 0, 1, 0, 0, 1, 0, 2),
            intArrayOf(2, 0, 1, 0, 0, 1, 0, 2), intArrayOf(2, 0, 1, 1, 1, 1, 0, 2), intArrayOf(-3, -4, 0, 0, 0, 0, -4, -3), intArrayOf(9, -3, 2, 2, 2, 2, -3, 9),
        )
    }
}

/**
 * Checkers on 8×8: tap a piece, then where it goes. Jumping is a must, and a piece that jumped keeps going if it can.
 * Reaching the far side makes a king. Red moves up and starts.
 */
class Checkers(random: Random, private val vsPhone: Boolean) : LiveGame(random) {
    override fun result() = winner.takeIf { it >= 0 }
    /** -1 empty, 0 red, 1 white; kings are 2 and 3. */
    val board = Array(8) { IntArray(8) { -1 } }
    var turn = 0; private set
    private var picked: Pair<Int, Int>? = null
    private var chaining = false
    private var winner = -1
    private var phoneAt = 0L

    data class Move(val r: Int, val c: Int, val r2: Int, val c2: Int, val jump: Boolean)

    init { reset() }
    private fun reset() {
        board.forEach { it.fill(-1) }
        for (r in 0..7) for (c in 0..7) if ((r + c) % 2 == 1) { if (r < 3) board[r][c] = 1; if (r > 4) board[r][c] = 0 }
        turn = 0; picked = null; chaining = false; winner = -1
    }

    private fun owner(v: Int) = if (v < 0) -1 else v % 2
    private fun king(v: Int) = v >= 2

    private fun movesFrom(r: Int, c: Int): List<Move> {
        val v = board[r][c]; val p = owner(v)
        val dirs = if (king(v)) listOf(-1, 1) else listOf(if (p == 0) -1 else 1)
        val out = mutableListOf<Move>()
        for (dr in dirs) for (dc in listOf(-1, 1)) {
            val r1 = r + dr; val c1 = c + dc
            if (r1 !in 0..7 || c1 !in 0..7) continue
            if (board[r1][c1] < 0) out += Move(r, c, r1, c1, false)
            else if (owner(board[r1][c1]) == 1 - p) { val r2 = r1 + dr; val c2 = c1 + dc; if (r2 in 0..7 && c2 in 0..7 && board[r2][c2] < 0) out += Move(r, c, r2, c2, true) }
        }
        return out
    }

    fun legal(): List<Move> {
        val from = if (chaining) listOf(picked!!) else (0 until 64).map { it / 8 to it % 8 }.filter { (r, c) -> owner(board[r][c]) == turn }
        val all = from.flatMap { (r, c) -> movesFrom(r, c) }
        val jumps = all.filter { it.jump }
        return if (jumps.isNotEmpty() || chaining) jumps else all
    }

    fun move(m: Move) {
        var v = board[m.r][m.c]
        board[m.r][m.c] = -1
        if (m.jump) board[(m.r + m.r2) / 2][(m.c + m.c2) / 2] = -1
        if (!king(v) && (m.r2 == 0 && v == 0 || m.r2 == 7 && v == 1)) v += 2
        board[m.r2][m.c2] = v
        picked = m.r2 to m.c2
        chaining = m.jump && movesFrom(m.r2, m.c2).any { it.jump }
        if (!chaining) { turn = 1 - turn; picked = null; if (legal().isEmpty()) winner = 1 - turn }
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch) return
        if (winner >= 0) return reset()
        if (vsPhone && turn == 1) return
        val r = e.y / 8; val c = e.x / 8
        val moves = legal()
        val p = picked
        if (p != null) moves.firstOrNull { it.r == p.first && it.c == p.second && it.r2 == r && it.c2 == c }?.let { move(it); phoneAt = now + 700; return }
        if (!chaining && moves.any { it.r == r && it.c == c }) picked = r to c
    }

    override fun tick(now: Long) {
        if (!vsPhone || turn != 1 || winner >= 0 || now < phoneAt) return
        val moves = legal()
        // Kings first, then moves that are not straight away jumped
        move(moves.maxBy { m -> (if (m.r2 == 7) 3.0 else 0.0) + (if (safe(m)) 2.0 else 0.0) + random.nextDouble() })
        if (turn == 1) phoneAt = now + 450 // keeps jumping
    }

    private fun safe(m: Move): Boolean {
        for (dr in listOf(-1, 1)) for (dc in listOf(-1, 1)) {
            val ar = m.r2 + dr; val ac = m.c2 + dc; val br = m.r2 - dr; val bc = m.c2 - dc
            if (ar !in 0..7 || ac !in 0..7 || br !in 0..7 || bc !in 0..7) continue
            val a = board[ar][ac]
            if (owner(a) == 0 && (king(a) || dr == 1) && (board[br][bc] < 0 || br == m.r && bc == m.c)) return false
        }
        return true
    }

    override fun draw(s: Screen) {
        s.clear()
        for (r in 0..7) for (c in 0..7) if ((r + c) % 2 == 1) s.fill(c * 8, r * 8, 8, 8, 0x2A1A0A)
        val moves = if (winner < 0) legal() else emptyList()
        picked?.let { (r, c) -> s.frame(c * 8, r * 8, 8, 8, Colours.YELLOW); moves.filter { it.r == r && it.c == c }.forEach { s.fill(it.c2 * 8 + 3, it.r2 * 8 + 3, 2, 2, Colours.YELLOW) } }
        for (r in 0..7) for (c in 0..7) {
            val v = board[r][c]; if (v < 0) continue
            s.disc(c * 8 + 4, r * 8 + 4, 3, if (owner(v) == 0) Colours.RED else WHITE_STONE)
            if (king(v)) s.fill(c * 8 + 3, r * 8 + 3, 2, 2, Colours.YELLOW)
        }
        if (winner >= 0) s.result(if (winner == 0) "RED WINS" else "WHITE WINS", if (winner == 0) Colours.RED else WHITE_STONE)
    }
}

/**
 * Go on a 9×9 board. Surround to capture; a stone may not take its own last liberty, and a capture may not be undone
 * at once (ko). Two passes in a row end it, and it is counted by area with 6.5 for white. Blue plays first.
 */
class Go(random: Random, private val vsPhone: Boolean) : LiveGame(random) {
    override fun result(): Int? = if (!over) null else score().let { (b, w) -> if (b > w) 0 else 1 }
    val board = IntArray(N * N) { -1 }
    var turn = 0; private set
    private var previous: IntArray? = null
    private var passes = 0
    private var phoneAt = 0L
    private val captured = IntArray(2)

    private fun reset() { board.fill(-1); turn = 0; previous = null; passes = 0; captured.fill(0) }
    val over get() = passes >= 2

    private fun neighbours(i: Int) = buildList { val x = i % N; val y = i / N; if (x > 0) add(i - 1); if (x < N - 1) add(i + 1); if (y > 0) add(i - N); if (y < N - 1) add(i + N) }

    /** The group at [i] and whether it has a liberty. */
    private fun group(b: IntArray, i: Int): Pair<Set<Int>, Boolean> {
        val p = b[i]; val seen = mutableSetOf(i); val todo = ArrayDeque(listOf(i)); var free = false
        while (todo.isNotEmpty()) for (n in neighbours(todo.removeFirst())) {
            if (b[n] < 0) free = true else if (b[n] == p && seen.add(n)) todo += n
        }
        return seen to free
    }

    /** The board after playing [i], or null when that is not allowed. */
    fun tryPlay(i: Int, p: Int): IntArray? {
        if (board[i] >= 0) return null
        val b = board.copyOf(); b[i] = p
        for (n in neighbours(i)) if (b[n] == 1 - p) { val (g, free) = group(b, n); if (!free) g.forEach { b[it] = -1 } }
        if (!group(b, i).second) return null
        if (previous?.contentEquals(b) == true) return null
        return b
    }

    fun play(i: Int): Boolean {
        val b = tryPlay(i, turn) ?: return false
        captured[turn] += board.indices.count { board[it] == 1 - turn && b[it] < 0 }
        previous = board.copyOf(); b.copyInto(board); passes = 0; turn = 1 - turn
        return true
    }

    fun pass() { passes++; previous = board.copyOf(); turn = 1 - turn }

    /** Stones plus empty areas only one side touches. */
    fun score(): Pair<Int, Double> {
        val area = IntArray(2) { p -> board.count { it == p } }
        val seen = BooleanArray(N * N)
        for (i in board.indices) if (board[i] < 0 && !seen[i]) {
            val region = mutableListOf(i); seen[i] = true; val todo = ArrayDeque(listOf(i)); val touches = mutableSetOf<Int>()
            while (todo.isNotEmpty()) for (n in neighbours(todo.removeFirst())) {
                if (board[n] >= 0) touches += board[n] else if (!seen[n]) { seen[n] = true; region += n; todo += n }
            }
            if (touches.size == 1) area[touches.first()] += region.size
        }
        return area[0] to area[1] + KOMI
    }

    override fun input(e: Input, now: Long) {
        when (e) {
            is Input.Touch -> {
                if (over) return reset()
                if (vsPhone && turn == 1) return
                if (play((e.y / 7).coerceIn(0, N - 1) * N + (e.x / 7).coerceIn(0, N - 1))) phoneAt = now + 700
            }
            is Input.Button -> if (!over && !(vsPhone && turn == 1)) { pass(); phoneAt = now + 700 }
            else -> {}
        }
    }

    override fun tick(now: Long) {
        if (!vsPhone || turn != 1 || over || now < phoneAt) return
        val options = board.indices.filter { i -> board[i] < 0 && !ownEye(i, 1) && tryPlay(i, 1) != null }
        if (options.isEmpty()) return pass()
        val best = options.maxBy { i ->
            val b = tryPlay(i, 1)!!
            val takes = board.indices.count { board[it] == 0 && b[it] < 0 }
            val saves = neighbours(i).count { board[it] == 1 && group(board, it).let { (g, _) -> g.sumOf { s -> neighbours(s).count { board[it] < 0 } } <= 1 } }
            val x = i % N; val y = i / N; val edge = if (x == 0 || y == 0 || x == N - 1 || y == N - 1) -1.0 else 0.0
            takes * 5 + saves * 3 + edge + random.nextDouble() * 2
        }
        play(best)
    }

    private fun ownEye(i: Int, p: Int) = neighbours(i).all { board[it] == p }

    override fun draw(s: Screen) {
        s.clear(0x4A2E08)
        for (k in 0 until N) { s.fill(3, k * 7 + 3, 57, 1, 0x1E1204); s.fill(k * 7 + 3, 3, 1, 57, 0x1E1204) }
        for ((x, y) in listOf(2 to 2, 6 to 2, 4 to 4, 2 to 6, 6 to 6)) s.fill(x * 7 + 2, y * 7 + 2, 3, 3, 0x1E1204)
        for (i in board.indices) if (board[i] >= 0) s.disc(i % N * 7 + 3, i / N * 7 + 3, 3, if (board[i] == 0) Colours.BLUE else WHITE_STONE)
        if (passes == 1) s.fill(0, 0, 64, 1, if (turn == 0) Colours.BLUE else WHITE_STONE)
        if (over) { val (b, w) = score(); s.result(if (b > w) "BLUE WINS" else "WHITE WINS", if (b > w) Colours.BLUE else WHITE_STONE, "$b - ${"%.1f".format(w).replace(',', '.')}") }
    }

    companion object { const val N = 9; const val KOMI = 6.5 }
}

/**
 * Dots and boxes on 6×6 dots. Tap near a line to draw it; whoever closes a box owns it and goes again. Most boxes
 * wins. The phone takes any box it can, and otherwise avoids handing one over.
 */
class DotsAndBoxes(random: Random, private val vsPhone: Boolean) : LiveGame(random) {
    val edges = IntArray(EDGES) { -1 } // who drew it
    val boxes = IntArray(N * N) { -1 }
    var turn = 0; private set
    private var last = -1
    private var phoneAt = 0L
    private val over get() = edges.all { it >= 0 }

    override fun result() = if (!over) null else boxes.count { it == 0 }.let { red -> val blue = N * N - red; if (red > blue) 0 else if (blue > red) 1 else -1 }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch || over || vsPhone && turn == 1) return
        if (play(nearest(e.x, e.y))) phoneAt = now + 600
    }

    override fun tick(now: Long) {
        if (vsPhone && turn == 1 && !over && now >= phoneAt) { play(choose()); phoneAt = now + 400 }
    }

    /** The line whose middle is closest to the point. */
    fun nearest(x: Int, y: Int) = (0 until EDGES).minBy { val (mx, my) = middle(it); (mx - x) * (mx - x) + (my - y) * (my - y) }

    private fun middle(e: Int) = if (e < H) Pair(1 + STEP * (e % N) + STEP / 2 + 1, 1 + STEP * (e / N) + 1) else (e - H).let { Pair(1 + STEP * (it % (N + 1)) + 1, 1 + STEP * (it / (N + 1)) + STEP / 2 + 1) }

    private fun sides(b: Int): IntArray { val r = b / N; val c = b % N; return intArrayOf(r * N + c, (r + 1) * N + c, H + r * (N + 1) + c, H + r * (N + 1) + c + 1) }
    private fun boxesOf(e: Int) = (0 until N * N).filter { e in sides(it) }
    private fun drawn(b: Int) = sides(b).count { edges[it] >= 0 }

    fun play(e: Int): Boolean {
        if (e !in 0 until EDGES || edges[e] >= 0) return false
        edges[e] = turn; last = e
        var scored = false
        for (b in boxesOf(e)) if (drawn(b) == 4) { boxes[b] = turn; scored = true }
        if (!scored) turn = 1 - turn
        return true
    }

    private fun choose(): Int {
        val free = (0 until EDGES).filter { edges[it] < 0 }
        free.filter { e -> boxesOf(e).any { drawn(it) == 3 } }.randomOrNull(random)?.let { return it }
        // A line that leaves no box with three sides; failing that, the one that gives the fewest away.
        val cost = free.associateWith { e -> boxesOf(e).count { drawn(it) == 2 } }
        val least = cost.values.min()
        return cost.filterValues { it == least }.keys.random(random)
    }

    override fun draw(s: Screen) {
        s.clear()
        val colour = intArrayOf(Colours.RED, Colours.BLUE)
        for (b in 0 until N * N) if (boxes[b] >= 0) s.fill(1 + STEP * (b % N) + 3, 1 + STEP * (b / N) + 3, STEP - 4, STEP - 4, if (boxes[b] == 0) 0x601010 else 0x102060)
        for (e in 0 until EDGES) {
            val k = when { e == last -> Colours.WHITE; edges[e] >= 0 -> colour[edges[e]]; else -> 0x202020 }
            if (e < H) s.fill(1 + STEP * (e % N) + 2, 1 + STEP * (e / N), STEP - 2, 2, k)
            else (e - H).let { s.fill(1 + STEP * (it % (N + 1)), 1 + STEP * (it / (N + 1)) + 2, 2, STEP - 2, k) }
        }
        for (r in 0..N) for (c in 0..N) s.fill(1 + STEP * c, 1 + STEP * r, 2, 2, Colours.WHITE)
        result()?.let { w ->
            val red = boxes.count { it == 0 }
            s.result(if (w == 0) "RED WINS" else if (w == 1) "BLUE WINS" else "DRAW", if (w == 0) Colours.RED else if (w == 1) Colours.BLUE else Colours.WHITE, "$red - ${N * N - red}")
        }
    }

    companion object { const val N = 5; const val STEP = 12; private const val H = (N + 1) * N; const val EDGES = 2 * (N + 1) * N }
}
