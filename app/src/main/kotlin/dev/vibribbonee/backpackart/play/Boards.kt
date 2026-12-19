package dev.vibribbonee.backpackart.play

import kotlin.random.Random

/** Noughts and crosses. Tap a square on the phone. Against the phone, it plays O and does not lose. */
class TicTacToe(random: Random, private val vsPhone: Boolean) : LiveGame(random) {
    override fun result() = if (!over) null else line?.let { board[it[0]] } ?: -1
    val board = IntArray(9) { -1 }
    var turn = 0; private set
    private var line: IntArray? = null
    private var over = false
    private var phoneAt = 0L

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch) return
        if (over) { board.fill(-1); line = null; over = false; turn = 0; return }
        if (vsPhone && turn == 1) return
        val c = (e.x / 21).coerceIn(0, 2) + 3 * (e.y / 21).coerceIn(0, 2)
        if (play(c)) phoneAt = now + 500
    }

    override fun tick(now: Long) {
        if (vsPhone && turn == 1 && !over && now >= phoneAt) play(best())
    }

    fun play(c: Int): Boolean {
        if (over || board[c] >= 0) return false
        board[c] = turn
        line = LINES.firstOrNull { l -> l.all { board[it] == turn } }
        over = line != null || board.all { it >= 0 }
        turn = 1 - turn
        return true
    }

    private fun best(): Int {
        val free = board.indices.filter { board[it] < 0 }
        val scored = free.map { c -> board[c] = 1; val v = minimax(0); board[c] = -1; c to v }
        val top = scored.maxOf { it.second }
        return scored.filter { it.second == top }.map { it.first }.random(random)
    }

    /** From O's side: 1 a win, 0 a draw, -1 a loss. */
    private fun minimax(next: Int): Int {
        LINES.firstOrNull { l -> board[l[0]] >= 0 && l.all { board[it] == board[l[0]] } }?.let { return if (board[it[0]] == 1) 1 else -1 }
        val free = board.indices.filter { board[it] < 0 }
        if (free.isEmpty()) return 0
        val vals = free.map { c -> board[c] = next; val v = minimax(1 - next); board[c] = -1; v }
        return if (next == 1) vals.max() else vals.min()
    }

    override fun draw(s: Screen) {
        s.clear()
        for (k in 1..2) { s.fill(k * 21 - 1, 0, 2, 64, Colours.GREY); s.fill(0, k * 21 - 1, 64, 2, Colours.GREY) }
        for (c in 0 until 9) {
            val x = c % 3 * 21 + 10; val y = c / 3 * 21 + 10
            val win = line?.contains(c) == true
            when (board[c]) {
                0 -> { val k = if (win) Colours.WHITE else Colours.RED
                    for (d in -6..6) { s.fill(x + d, y + d, 2, 2, k); s.fill(x + d, y - d, 2, 2, k) } }
                1 -> { val k = if (win) Colours.WHITE else Colours.BLUE; s.disc(x, y, 7, k); s.disc(x, y, 4, Colours.BLACK) }
            }
        }
    }

    companion object {
        private val LINES = arrayOf(
            intArrayOf(0, 1, 2), intArrayOf(3, 4, 5), intArrayOf(6, 7, 8), intArrayOf(0, 3, 6),
            intArrayOf(1, 4, 7), intArrayOf(2, 5, 8), intArrayOf(0, 4, 8), intArrayOf(2, 4, 6),
        )
    }
}

/** Drop discs into seven columns; four in a row wins. Tap a column on the phone. */
class FourInARow(random: Random, private val vsPhone: Boolean) : LiveGame(random) {
    override fun result() = if (!over) null else winning?.first()?.let { (r, c) -> grid[r][c] } ?: -1
    val grid = Array(ROWS) { IntArray(COLS) { -1 } }
    var turn = 0; private set
    private var winning: List<Pair<Int, Int>>? = null
    private var over = false
    private var phoneAt = 0L

    override fun input(e: Input, now: Long) {
        if (e !is Input.Touch) return
        if (over) { grid.forEach { it.fill(-1) }; winning = null; over = false; turn = 0; return }
        if (vsPhone && turn == 1) return
        if (drop((e.x / 9).coerceIn(0, COLS - 1))) phoneAt = now + 600
    }

    override fun tick(now: Long) { if (vsPhone && turn == 1 && !over && now >= phoneAt) drop(choose()) }

    fun drop(col: Int): Boolean {
        if (over) return false
        val row = (ROWS - 1 downTo 0).firstOrNull { grid[it][col] < 0 } ?: return false
        grid[row][col] = turn
        winning = fours(row, col)
        over = winning != null || grid[0].all { it >= 0 }
        turn = 1 - turn
        return true
    }

    private fun fours(r: Int, c: Int): List<Pair<Int, Int>>? {
        val p = grid[r][c]
        for ((dr, dc) in listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)) {
            val run = mutableListOf(r to c)
            for (sign in listOf(1, -1)) {
                var k = 1
                while (true) {
                    val rr = r + dr * k * sign; val cc = c + dc * k * sign
                    if (rr !in 0 until ROWS || cc !in 0 until COLS || grid[rr][cc] != p) break
                    run += rr to cc; k++
                }
            }
            if (run.size >= 4) return run
        }
        return null
    }

    private fun wins(col: Int, p: Int): Boolean {
        val row = (ROWS - 1 downTo 0).firstOrNull { grid[it][col] < 0 } ?: return false
        grid[row][col] = p; val w = fours(row, col) != null; grid[row][col] = -1
        return w
    }

    /** Wins if it can, blocks if it must, avoids setting up the other's win, likes the middle. */
    private fun choose(): Int {
        val open = (0 until COLS).filter { grid[0][it] < 0 }
        open.firstOrNull { wins(it, 1) }?.let { return it }
        open.firstOrNull { wins(it, 0) }?.let { return it }
        val safe = open.filter { c ->
            val row = (ROWS - 1 downTo 0).first { grid[it][c] < 0 }
            row == 0 || run { grid[row][c] = 1; val bad = wins(c, 0); grid[row][c] = -1; !bad }
        }.ifEmpty { open }
        return safe.maxBy { 4 - kotlin.math.abs(it - 3) + random.nextDouble() * 2.5 }
    }

    override fun draw(s: Screen) {
        s.clear()
        s.fill(0, TOP - 1, 64, ROWS * 9 + 1, 0x102060)
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val p = grid[r][c]
            val k = when { winning?.contains(r to c) == true -> Colours.WHITE; p == 0 -> Colours.RED; p == 1 -> Colours.YELLOW; else -> Colours.BLACK }
            s.disc(c * 9 + 4, TOP + r * 9 + 4, 3, k)
        }
        if (!over) s.fill(0, 0, 64, 3, if (turn == 0) Colours.RED else Colours.YELLOW)
    }

    companion object { const val ROWS = 6; const val COLS = 7; private const val TOP = 9 }
}

/** Two trails; turn left or right, and do not hit a wall or a trail. First to three rounds. */
class LightCycles(random: Random, private val vsPhone: Boolean, now: Long) : LiveGame(random) {
    override fun result() = score.indexOfFirst { it >= 3 }.takeIf { it >= 0 }
    private val trail = Array(N) { IntArray(N) { -1 } }
    private val x = IntArray(2); private val y = IntArray(2); private val dir = IntArray(2)
    private val turnWanted = IntArray(2)
    val score = IntArray(2)
    private var next = now + 1500
    private var crashed = -2 // -2 playing, -1 both, else who crashed
    private var restart = 0L

    init { reset() }

    private fun reset() {
        trail.forEach { it.fill(-1) }
        x[0] = 8; y[0] = N / 2; dir[0] = 0; x[1] = N - 9; y[1] = N / 2; dir[1] = 2
        turnWanted.fill(0); crashed = -2
        for (p in 0..1) trail[y[p]][x[p]] = p
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Button || (vsPhone && e.player == 1)) return
        turnWanted[e.player] = if (e.button == 0) -1 else 1
    }

    private fun free(px: Int, py: Int) = px in 0 until N && py in 0 until N && trail[py][px] < 0

    private fun think() {
        val ahead = { d: Int -> x[1] + DX[d] to y[1] + DY[d] }
        val (fx, fy) = ahead(dir[1])
        if (free(fx, fy) && random.nextInt(14) != 0) return
        val options = listOf(-1, 1).filter { t -> val (ax, ay) = ahead((dir[1] + t).mod(4)); free(ax, ay) }
        if (options.isNotEmpty()) turnWanted[1] = options.random(random)
    }

    override fun tick(now: Long) {
        if (score.any { it >= 3 }) return
        if (crashed != -2) { if (now >= restart) { reset(); next = now + 1000 }; return }
        if (now < next) return
        next = now + STEP_MS
        if (vsPhone) think()
        for (p in 0..1) { dir[p] = (dir[p] + turnWanted[p]).mod(4); turnWanted[p] = 0; x[p] += DX[dir[p]]; y[p] += DY[dir[p]] }
        val hit = (0..1).map { !free(x[it], y[it]) || (x[0] == x[1] && y[0] == y[1]) }
        if (hit[0] || hit[1]) {
            crashed = if (hit[0] && hit[1]) -1 else if (hit[0]) 0 else 1
            if (crashed >= 0) score[1 - crashed]++
            restart = now + 2000
            return
        }
        for (p in 0..1) trail[y[p]][x[p]] = p
    }

    override fun draw(s: Screen) {
        s.clear()
        val w = score.indexOfFirst { it >= 3 }
        if (w >= 0) { s.clear(Colours.PLAYER[w]); s.centred(if (w == 0) "RED" else "BLUE", 20, Colours.WHITE, 2); s.centred("WINS", 36, Colours.WHITE, 2); return }
        s.frame(0, 0, 64, 64, Colours.DIM)
        for (j in 0 until N) for (i in 0 until N) if (trail[j][i] >= 0) s.fill(i * 2, j * 2, 2, 2, if (trail[j][i] == 0) 0x901010 else 0x103090)
        for (p in 0..1) if (x[p] in 0 until N && y[p] in 0 until N) s.fill(x[p] * 2, y[p] * 2, 2, 2, Colours.PLAYER[p])
        if (crashed != -2) s.centred("${score[0]}-${score[1]}", 28, Colours.WHITE, 2)
    }

    companion object {
        const val N = 32
        const val STEP_MS = 110L
        private val DX = intArrayOf(1, 0, -1, 0)
        private val DY = intArrayOf(0, 1, 0, -1)
    }
}
