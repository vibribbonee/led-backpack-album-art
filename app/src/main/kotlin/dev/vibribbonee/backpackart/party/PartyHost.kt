package dev.vibribbonee.backpackart.party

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

    private class Guest(val player: Int, val socket: Socket, val out: PrintWriter)

    private val guests = arrayOfNulls<Guest>(MAX_GUESTS)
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

    @Synchronized
    fun start(context: Context) {
        if (scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO); scope = s
        val socket = ServerSocket(0).also { server = it }
        s.launch { accept(socket) }
        s.launch { tell() }
        val info = NsdServiceInfo().apply { serviceName = "Backpack Art ${Build.MODEL}"; serviceType = PartyWire.SERVICE; port = socket.localPort }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) { Log.i(TAG, "announced as ${i.serviceName}") }
            override fun onRegistrationFailed(i: NsdServiceInfo, code: Int) { Log.w(TAG, "could not announce: $code") }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, code: Int) {}
        }
        nsd = (context.getSystemService(Context.NSD_SERVICE) as NsdManager).also { it.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        announced = listener
        _address.value = localAddress()?.let { "$it:${socket.localPort}" }
        _open.value = true
    }

    @Synchronized
    fun stop() {
        runCatching { announced?.let { nsd?.unregisterService(it) } }; announced = null
        runCatching { server?.close() }; server = null
        for (i in guests.indices) { guests[i]?.let { runCatching { it.socket.close() } }; guests[i] = null }
        scope?.cancel(); scope = null
        _joined.value = emptyList(); _open.value = false; _address.value = null
    }

    /** The first private IPv4 address, which is the Wi-Fi or hotspot one. */
    private fun localAddress() = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    private fun CoroutineScope.accept(socket: ServerSocket) {
        while (isActive) {
            val c = runCatching { socket.accept() }.getOrNull() ?: break
            val slot = synchronized(this@PartyHost) { guests.indexOfFirst { it == null } }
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
                PartyWire.input(line, g.player)?.let(BackpackService::play)
            }
        } catch (_: Exception) {
        } finally {
            // A phone that leaves does not stop the game: its player just stands still.
            runCatching { g.socket.close() }
            synchronized(this) { if (guests[slot] === g) { guests[slot] = null; changed() } }
        }
    }

    private fun changed() { _joined.value = guests.filterNotNull().map { it.player }.sorted() }

    private fun send(g: Guest, vararg n: News2) {
        synchronized(g.out) { for (x in n) g.out.println(PartyWire.encode(x)); g.out.flush() }
    }

    /** What every joined phone should show: the game and how its player is doing. */
    private suspend fun CoroutineScope.tell() {
        var lastFrame: IntArray? = null
        var frameAt = 0L
        while (isActive) {
            val live = BackpackService.pinned.value as? Pin.Live
            // The picture too, when it changed, a few times a second: for drawing together and board games.
            val frame = BackpackService.liveFrame.value
            val sendFrame = frame != null && frame !== lastFrame && System.currentTimeMillis() - frameAt > 300
            if (sendFrame) { lastFrame = frame; frameAt = System.currentTimeMillis() }
            val stage = BackpackService.liveStage.value
            val feedback = BackpackService.liveFeedback.value
            val count = players
            for (g in synchronized(this@PartyHost) { guests.filterNotNull() }) {
                runCatching {
                    send(g, News2.Players(count), News2.Game(live?.game?.name), News2.At(stage), News2.Doing(feedback.getOrNull(g.player)))
                    if (sendFrame) send(g, News2.Frame(frame!!))
                }
            }
            delay(150)
        }
    }

    /** Ends the scope's job: for tests and the service's own cleanup. */
    internal val job: Job? get() = scope?.coroutineContext?.get(Job)
}
