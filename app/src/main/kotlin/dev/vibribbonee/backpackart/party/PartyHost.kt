package dev.vibribbonee.backpackart.party

import dev.vibribbonee.backpackart.play.Input

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import dev.vibribbonee.backpackart.BackpackService
import dev.vibribbonee.backpackart.Pin
import dev.vibribbonee.backpackart.party.PartyWire.News2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket

/**
 * The phone with the backpack: lets up to three other phones join on the same Wi-Fi or hotspot. It announces itself
 * on the network, each phone that connects becomes the next player (1 to 3; this phone is 0), and what they send goes
 * into the game as their input. It tells each of them how the game goes, a few times a second.
 */
object PartyHost {
    const val MAX_GUESTS = 3
    private const val TAG = "PartyHost"

    private class Guest(val player: Int, val socket: Socket, val out: PrintWriter) {
        /** They have a backpack connected too. */ @Volatile var backpack = false
        /** The [Together] round they were sent, so its pictures go once. */ @Volatile var round = 0L
    }
    /** A friend playing in a browser: known by a token, gone after a while without asking for news. */
    private class WebGuest(val player: Int, val token: String) { @Volatile var seen = System.currentTimeMillis(); var frameHash = 0; var phoneHash = 0 }

    private val guests = arrayOfNulls<Guest>(MAX_GUESTS)
    private val web = arrayOfNulls<WebGuest>(MAX_GUESTS)
    private var page: ByteArray = ByteArray(0)
    private var webServer: ServerSocket? = null
    private val _link = MutableStateFlow<String?>(null)
    /** What friends open in a browser to join, also shown as a QR code. */
    val link: StateFlow<String?> = _link
    private var scope: CoroutineScope? = null
    private var server: ServerSocket? = null
    private var nsd: NsdManager? = null
    private var announced: NsdManager.RegistrationListener? = null

    private val _open = MutableStateFlow(false)
    /** Whether others can join now. */
    val open: StateFlow<Boolean> = _open
    private val _joined = MutableStateFlow(emptyList<Int>())
    /** Players who joined, by number. */
    val joined: StateFlow<List<Int>> = _joined
    private val _address = MutableStateFlow<String?>(null)
    /** Where to join by hand: this phone's address on the local network and the port. */
    val address: StateFlow<String?> = _address
    /** Players in all, this phone included. */
    val players get() = 1 + (_joined.value.maxOrNull() ?: 0)

    /** Joined phones with a backpack of their own, for playing a group on every backpack. */
    val backpacks get() = synchronized(this) { guests.count { it?.backpack == true } }

    /** "Now this picture" to every phone in [r], at once. */
    fun together(r: Together.Round, index: Int) {
        val line = Together.step(r, index)
        for (g in synchronized(this) { guests.filterNotNull() }) if (g.round == r.id) runCatching { synchronized(g.out) { g.out.println(line); g.out.flush() } }
    }

    /** Whether player 1 has a backpack of their own for the other half of a game across two. */
    val secondBackpack get() = synchronized(this) { guests.any { it?.player == 1 && it.backpack } }

    @Synchronized
    fun start(context: Context) {
        if (scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.w("BackpackArt", "Background work failed", e) }); scope = s
        val socket = ServerSocket(0).also { server = it }
        s.launch { accept(socket) }
        page = runCatching { context.assets.open("party.html").use { it.readBytes() } }.getOrDefault(ByteArray(0))
        val www = runCatching { ServerSocket(WEB_PORT) }.getOrElse { ServerSocket(0) }.also { webServer = it }
        s.launch { serveWeb(www) }
        s.launch { tell() }
        // A game across backpacks talks to player 1's phone at once, not with the next update.
        dev.vibribbonee.backpackart.play.CourtLink.toFriend = { line ->
            synchronized(this) { guests.firstOrNull { it?.player == 1 } }?.let { g -> runCatching { synchronized(g.out) { g.out.println(line); g.out.flush() } } }
        }
        val info = NsdServiceInfo().apply { serviceName = "Backpack Art ${Build.MODEL}"; serviceType = PartyWire.SERVICE; port = socket.localPort }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) { Log.i(TAG, "announced as ${i.serviceName}") }
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) { Log.w(TAG, "could not announce: $code") }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        nsd = (context.getSystemService(Context.NSD_SERVICE) as NsdManager).also { it.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        announced = listener
        val here = localAddress()
        _address.value = here?.let { "$it:${socket.localPort}" }
        _link.value = here?.let { "http://$it:${www.localPort}/" }
        _open.value = true
    }

    @Synchronized
    fun stop() {
        runCatching { announced?.let { nsd?.unregisterService(it) } }; announced = null
        runCatching { server?.close() }; server = null
        runCatching { webServer?.close() }; webServer = null
        for (i in guests.indices) { guests[i]?.let { runCatching { it.socket.close() } }; guests[i] = null; web[i] = null }
        scope?.cancel(); scope = null
        dev.vibribbonee.backpackart.play.CourtLink.toFriend = null
        _joined.value = emptyList(); _open.value = false; _address.value = null; _link.value = null
    }

    /** The first private IPv4 address, which is the Wi-Fi or hotspot one. */
    private fun localAddress() = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun CoroutineScope.accept(socket: ServerSocket) {
        while (isActive) {
            val c = runCatching { socket.accept() }.getOrNull() ?: break
            val slot = synchronized(this@PartyHost) { freeSlot() }
            if (slot < 0) { runCatching { c.getOutputStream().write("FULL\n".toByteArray()); c.close() }; continue }
            c.tcpNoDelay = true
            val g = Guest(slot + 1, c, PrintWriter(c.getOutputStream().bufferedWriter(), false))
            synchronized(this@PartyHost) { guests[slot] = g; changed() }
            launch { listen(g, slot) }
        }
    }

    private fun listen(g: Guest, slot: Int) {
        try {
            val lines = g.socket.getInputStream().bufferedReader()
            if (lines.readLine()?.trim() != PartyWire.HELLO) return
            send(g, News2.You(g.player))
            while (true) {
                val line = lines.readLine() ?: break
                if (line.startsWith("V ")) { g.backpack = line == "V 1"; continue }
                PartyWire.input(line, g.player)?.takeIf { it !is Input.Court || g.player == 1 }?.let { BackpackService.play(fit(it, g.player)) }
            }
        } catch (_: Exception) {
        } finally {
            // A phone that leaves does not stop the game: its player just stands still.
            runCatching { g.socket.close() }
            synchronized(this) { if (guests[slot] === g) { guests[slot] = null; changed() } }
        }
    }

    private fun freeSlot() = guests.indices.firstOrNull { guests[it] == null && web[it] == null } ?: -1
    private fun changed() { _joined.value = (guests.filterNotNull().map { it.player } + web.filterNotNull().map { it.player }).sorted() }

    private fun CoroutineScope.serveWeb(socket: ServerSocket) {
        while (isActive) {
            val c = runCatching { socket.accept() }.getOrNull() ?: break
            launch { runCatching { c.use { answer(it) } } }
        }
    }

    private fun answer(c: Socket) {
        c.soTimeout = 5000
        val r = WebJoin.read(c.getInputStream()) ?: return
        val out = c.getOutputStream()
        fun text(s: String, status: Int = 200) = WebJoin.respond(out, status, "text/plain; charset=utf-8", s.toByteArray())
        val me = r.query["p"]?.toIntOrNull()?.let { p -> synchronized(this) { web.firstOrNull { it?.player == p && it.token == r.query["t"] } } }
        when (r.path) {
            "/" -> WebJoin.respond(out, 200, "text/html; charset=utf-8", page)
            "/join" -> {
                val g = synchronized(this) {
                    val slot = freeSlot()
                    if (slot < 0) null else WebGuest(slot + 1, WebJoin.token()).also { web[slot] = it; changed() }
                }
                if (g == null) text("FULL", 409) else text("${g.player} ${g.token}")
            }
            "/in" -> {
                if (me == null) return text("WHO", 409)
                me.seen = System.currentTimeMillis()
                r.body.lineSequence().take(64).forEach { line -> PartyWire.input(line, me.player)?.takeIf { it !is Input.Court }?.let { BackpackService.play(fit(it, me.player)) } }
                text("OK")
            }
            "/news" -> {
                if (me == null) return text("WHO", 409)
                me.seen = System.currentTimeMillis()
                text(news(me))
            }
            else -> text("", 404)
        }
    }

    /**
     * The phone picture [player] plays on: their own (Sea battle gives each side one), or, in a game whose only picture
     * is the main phone's (Lookout, Pixel guess, Memory…), that one, shared as if the phone went round.
     */
    private fun pictureFor(player: Int): BackpackService.Companion.PhoneFrame? {
        val all = BackpackService.livePhones.value
        all.getOrNull(player)?.let { return it }
        val crowd = (BackpackService.pinned.value as? Pin.Live)?.game?.controls == dev.vibribbonee.backpackart.play.Controls.CROWD
        return if (crowd && all.drop(1).all { it == null }) all.getOrNull(0) else null
    }

    /** A tap lands on what that player sees, and on the shared picture it is the main phone's tap. Else the backpack's 64 × 64. */
    internal fun fit(e: Input, player: Int): Input {
        if (e !is Input.Touch) return e
        val own = BackpackService.livePhones.value.getOrNull(player)
        val seen = own ?: pictureFor(player)
        return e.copy(x = e.x.coerceIn(0, (seen?.width ?: 64) - 1), y = e.y.coerceIn(0, (seen?.height ?: 64) - 1), player = if (own == null && seen != null) 0 else e.player)
    }

    /** The same news a joined phone gets, plus what buttons to show, and the picture when it changed. */
    private fun news(g: WebGuest): String {
        val live = BackpackService.pinned.value as? Pin.Live
        val game = live?.game
        val lines = mutableListOf(
            PartyWire.encode(News2.You(g.player)), PartyWire.encode(News2.Players(players)), PartyWire.encode(News2.Game(game?.name)),
            PartyWire.encode(News2.At(BackpackService.liveStage.value)), PartyWire.encode(News2.Doing(BackpackService.liveFeedback.value.getOrNull(g.player))),
        )
        if (game != null) {
            val grid = game.grid
            lines += "W ${game.controls.name} ${grid?.cols ?: 0} ${grid?.rows ?: 0} ${grid?.cellW ?: 0} ${grid?.cellH ?: 0} ${if (game.canPass) 1 else 0}"
            BackpackService.liveHands.value.getOrNull(g.player)?.let { lines += PartyWire.encode(News2.Cards(it)) }
            BackpackService.liveKeys.value?.let { k -> lines += "L " + k.joinToString(",") { Integer.toHexString(it) } }
            val frame = BackpackService.liveFrame.value
            if (frame != null && game.controls.name in setOf("TOUCH", "DRAW", "SAND")) {
                val h = frame.contentHashCode()
                if (h != g.frameHash) { g.frameHash = h; lines += PartyWire.encode(News2.Frame(frame)) }
            }
            // Games played on a picture of the phone's own (Lookout, Pixel guess, Memory…): that player's picture, when it changed.
            if (game.controls == dev.vibribbonee.backpackart.play.Controls.CROWD) pictureFor(g.player)?.let { p ->
                val h = p.rgb.contentHashCode() * 31 + p.width
                if (h != g.phoneHash) { g.phoneHash = h; lines += PartyWire.encode(News2.Phone(p.width, p.height, p.rgb)) }
            }
        }
        return lines.joinToString("\n")
    }

    /** Browsers that stopped asking have left. */
    private fun forgetQuietWeb() = synchronized(this) {
        val now = System.currentTimeMillis()
        var gone = false
        for (i in web.indices) if (web[i]?.let { now - it.seen > WEB_QUIET_MS } == true) { web[i] = null; gone = true }
        if (gone) changed()
    }

    private fun send(g: Guest, vararg n: News2) {
        synchronized(g.out) { for (x in n) g.out.println(PartyWire.encode(x)); g.out.flush() }
    }

    /** What every joined phone should show: the game and how its player is doing. */
    private suspend fun CoroutineScope.tell() {
        var lastFrame: IntArray? = null
        var frameAt = 0L
        // What each player's own phone and backpack were last sent, so only changes go out.
        val sentPhone = HashMap<Int, Int>(); val sentOwn = HashMap<Int, Int>()
        var sentFor: Any? = null
        while (isActive) {
            val live = BackpackService.pinned.value as? Pin.Live
            if (live !== sentFor) { sentFor = live; sentPhone.clear(); sentOwn.clear() } // a new game: send all again
            // The picture too, when it changed, up to seven times a second: for drawing, boards, and guests
            // showing the game on a backpack of their own.
            val frame = BackpackService.liveFrame.value
            val sendFrame = frame != null && frame !== lastFrame && System.currentTimeMillis() - frameAt >= 140
            if (sendFrame) { lastFrame = frame; frameAt = System.currentTimeMillis() }
            val stage = BackpackService.liveStage.value
            val feedback = BackpackService.liveFeedback.value
            val count = players
            val group = Together.hosting.value
            for (g in synchronized(this@PartyHost) { guests.filterNotNull() }) {
                runCatching {
                    // A group playing on every backpack: its pictures once to each phone with a backpack.
                    if (group != null && g.backpack && g.round != group.id) {
                        synchronized(g.out) { for (l in Together.lines(group)) g.out.println(l); g.out.flush() }
                        g.round = group.id
                    } else if (group == null && g.round != 0L) { synchronized(g.out) { g.out.println(Together.STOP); g.out.flush() }; g.round = 0L }
                    send(g, News2.Players(count), News2.Game(live?.game?.name), News2.At(stage), News2.Doing(feedback.getOrNull(g.player)))
                    BackpackService.liveHands.value.getOrNull(g.player)?.let { send(g, News2.Cards(it)) }
                    if (sendFrame) send(g, News2.Frame(frame!!))
                    // Pictures of the player's own, for games where each has their own phone or backpack.
                    pictureFor(g.player)?.let { p ->
                        val h = p.rgb.contentHashCode()
                        if (sentPhone[g.player] != h) { sentPhone[g.player] = h; send(g, News2.Phone(p.width, p.height, p.rgb)) }
                    }
                    BackpackService.liveOwn.value.getOrNull(g.player)?.let {
                        val h = it.contentHashCode()
                        if (sentOwn[g.player] != h) { sentOwn[g.player] = h; send(g, News2.Own(it)) }
                    }
                }
            }
            forgetQuietWeb()
            delay(150)
        }
    }

    const val WEB_PORT = 8080
    private const val WEB_QUIET_MS = 15_000L

    /** Ends the scope's job: for tests and the service's own cleanup. */
    internal val job: Job? get() = scope?.coroutineContext?.get(Job)
}
