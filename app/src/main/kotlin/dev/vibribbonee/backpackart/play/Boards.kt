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

/**
 * Light cycles for two to four riders: each leaves a wall behind and turns the way its player points; hit a wall,
 * the edge or a trail and you are out. The last one riding takes the round, first to [WIN] rounds wins.
 * Directions are [Input.Button] 0 right, 1 down, 2 left, 3 up, from the backpack's point of view. Riders after
 * the first [humans] are the phone's.
 */
class LightCycles(random: Random, riders: Int, private val humans: Int, now: Long) : LiveGame(random) {
    val riders = riders.coerceIn(2, Staged.MAX_PLAYERS)
    override fun result() = score.indexOfFirst { it >= WIN }.takeIf { it >= 0 }
    private val trail = Array(N) { IntArray(N) { -1 } }
    private val x = IntArray(this.riders); private val y = IntArray(this.riders); private val dir = IntArray(this.riders)
    private val alive = BooleanArray(this.riders)
    /** Turns asked for and not taken yet, two at most, so a quick double turn is not lost. */
    private val wanted = List(this.riders) { ArrayDeque<Int>() }
    val score = IntArray(this.riders)
    private var next = now + 1500
    private var roundOver = false
    private var restart = 0L
    private var lastWinner = -1

    init { reset() }

    private fun reset() {
        trail.forEach { it.fill(-1) }
        for (p in 0 until riders) {
            val (sx, sy, d) = STARTS[p]
            x[p] = sx; y[p] = sy; dir[p] = d; alive[p] = true; wanted[p].clear(); trail[sy][sx] = p
        }
        roundOver = false
    }

    override fun input(e: Input, now: Long) {
        if (e !is Input.Button || e.player !in 0 until minOf(humans, riders) || e.button !in 0..3) return
        val q = wanted[e.player]
        val last = q.lastOrNull() ?: dir[e.player]
        // Straight back into your own wall is not a turn; neither is the way you already go.
        if (e.button == last || e.button == (last + 2) % 4) return
        if (q.size < 2) q.addLast(e.button)
    }

    private fun free(px: Int, py: Int) = px in 0 until N && py in 0 until N && trail[py][px] < 0

    /** How much room there is from a cell, counted up to a limit: the phone's riders go where there is more. */
    private fun room(sx: Int, sy: Int, limit: Int = 60): Int {
        if (!free(sx, sy)) return 0
        val seen = HashSet<Int>(); val todo = ArrayDeque<Int>(); todo += sy * N + sx; seen += sy * N + sx
        while (todo.isNotEmpty() && seen.size < limit) {
            val c = todo.removeFirst()
            for (d in 0..3) { val nx = c % N + DX[d]; val ny = c / N + DY[d]; if (free(nx, ny) && seen.add(ny * N + nx)) todo += ny * N + nx }
        }
        return seen.size
    }

    private fun think(p: Int) {
        val ahead = room(x[p] + DX[dir[p]], y[p] + DY[dir[p]])
        if (ahead >= 30 && random.nextInt(16) != 0) return
        val best = listOf(dir[p], (dir[p] + 1) % 4, (dir[p] + 3) % 4).maxBy { d -> room(x[p] + DX[d], y[p] + DY[d]) * 4 + random.nextInt(4) }
        if (best != dir[p]) { wanted[p].clear(); wanted[p].addLast(best) }
    }

    override fun tick(now: Long) {
        if (result() != null) return
        if (roundOver) { if (now >= restart) { reset(); next = now + 1000 }; return }
        if (now < next) return
        next = now + STEP_MS
        for (p in humans until riders) if (alive[p]) think(p)
        for (p in 0 until riders) if (alive[p]) { wanted[p].removeFirstOrNull()?.let { dir[p] = it }; x[p] += DX[dir[p]]; y[p] += DY[dir[p]] }
        val out = (0 until riders).filter { p -> alive[p] && (!free(x[p], y[p]) || (0 until riders).any { o -> o != p && alive[o] && x[o] == x[p] && y[o] == y[p] }) }
        for (p in out) alive[p] = false
        for (p in 0 until riders) if (alive[p]) trail[y[p]][x[p]] = p
        val left = (0 until riders).filter { alive[it] }
        if (left.size <= 1) {
            lastWinner = left.firstOrNull() ?: -1
            if (lastWinner >= 0) score[lastWinner]++
            roundOver = true; restart = now + 2000
        }
    }

    override fun feedback(player: Int) = if (player < riders) Feedback(score[player], when {
        result() != null -> if (score[player] >= WIN) News.WON else News.LOST
        roundOver -> if (lastWinner == player) News.POINT else News.MISSED
        else -> News.NONE
    }) else null

    override fun draw(s: Screen) {
        result()?.let { return s.wins(it) }
        // The wall, two LEDs thick, then the arena inside it.
        s.frame(0, 0, 64, 64, WALL); s.frame(1, 1, 62, 62, WALL_INNER)
        for (j in 0 until N) for (i in 0 until N) { val t = trail[j][i]; if (t >= 0) s.fill(EDGE + i * 2, EDGE + j * 2, 2, 2, TRAILS[t]) }
        for (p in 0 until riders) if (x[p] in 0 until N && y[p] in 0 until N) s.fill(EDGE + x[p] * 2, EDGE + y[p] * 2, 2, 2, if (alive[p]) Colours.PLAYER[p] else Colours.WHITE)
        if (roundOver) {
            // The scores, each in its rider's colour, the round's winner's on top.
            s.fill(12, 22, 40, 20, Colours.BLACK); s.frame(12, 22, 40, 20, if (lastWinner >= 0) Colours.PLAYER[lastWinner] else Colours.GREY)
            val w = riders * 8 - 2; val x0 = 32 - w / 2
            for (p in 0 until riders) s.text("${score[p]}", x0 + p * 8, 30, Colours.PLAYER[p])
        }
    }

    companion object {
        const val N = 30
        const val WIN = 3
        const val STEP_MS = 110L
        private const val EDGE = 2
        private const val WALL = 0x5060A0
        private const val WALL_INNER = 0x202840
        private val TRAILS = intArrayOf(0x901010, 0x103090, 0x107020, 0x806000)
        private val DX = intArrayOf(1, 0, -1, 0)
        private val DY = intArrayOf(0, 1, 0, -1)
        /** Left going right, right going left, top going down, bottom going up. */
        private val STARTS = listOf(Triple(4, N / 2, 0), Triple(N - 5, N / 2 - 1, 2), Triple(N / 2 - 1, 4, 1), Triple(N / 2, N - 5, 3))
    }
}
