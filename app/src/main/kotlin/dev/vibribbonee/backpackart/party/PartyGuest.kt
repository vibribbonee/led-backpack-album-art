package dev.vibribbonee.backpackart.party

import dev.vibribbonee.backpackart.play.MirrorSource

import dev.vibribbonee.backpackart.BackpackService
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import dev.vibribbonee.backpackart.party.PartyWire.News2
import dev.vibribbonee.backpackart.play.Feedback
import dev.vibribbonee.backpackart.play.Input
import dev.vibribbonee.backpackart.play.Stage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/** A phone that joins someone else's party as a controller. It needs no backpack of its own. */
object PartyGuest {
    /** A phone with a backpack nearby that can be joined. */
    data class Host(val name: String, val address: java.net.InetAddress, val port: Int)

    enum class State { LOOKING, JOINING, JOINED, FULL, LOST }

    private val _hosts = MutableStateFlow(emptyList<Host>())
    val hosts: StateFlow<List<Host>> = _hosts
    private val _state = MutableStateFlow(State.LOOKING)
    val state: StateFlow<State> = _state
    private val _player = MutableStateFlow(-1)
    val player: StateFlow<Int> = _player
    private val _game = MutableStateFlow<String?>(null)
    /** The game on the backpack, by its name in `LiveGames`; null between games. */
    val game: StateFlow<String?> = _game
    private val _stage = MutableStateFlow(Stage(Stage.Step.INTRO))
    val stage: StateFlow<Stage> = _stage
    private val _feedback = MutableStateFlow<Feedback?>(null)
    val feedback: StateFlow<Feedback?> = _feedback
    private val _frame = MutableStateFlow<IntArray?>(null)
    val frame: StateFlow<IntArray?> = _frame
    private val _phone = MutableStateFlow<BackpackService.Companion.PhoneFrame?>(null)
    /** This player's own phone picture, in games where everyone has one. */
    val phone: StateFlow<BackpackService.Companion.PhoneFrame?> = _phone
    private val _own = MutableStateFlow<IntArray?>(null)
    /** What this player's own backpack should show, when it is not the main picture. */
    val own: StateFlow<IntArray?> = _own
    private val _hand = MutableStateFlow<dev.vibribbonee.backpackart.play.Hand?>(null)
    /** This player's cards, in card games. */
    val hand: StateFlow<dev.vibribbonee.backpackart.play.Hand?> = _hand
    private val _players = MutableStateFlow(1)
    val players: StateFlow<Int> = _players

    private var scope: CoroutineScope? = null
    private var socket: Socket? = null
    private val outbox = Channel<String>(64, kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    private var nsd: NsdManager? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private val resolver = Executors.newSingleThreadExecutor()

    fun look(context: Context) {
        stopLooking()
        _hosts.value = emptyList()
        val m = context.getSystemService(Context.NSD_SERVICE) as NsdManager; nsd = m
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, code: Int) {}
            override fun onStopDiscoveryFailed(t: String, code: Int) {}
            override fun onServiceFound(i: NsdServiceInfo) { resolve(m, i) }
            override fun onServiceLost(i: NsdServiceInfo) { _hosts.value = _hosts.value.filter { it.name != i.serviceName } }
        }
        discovery = l
        m.discoverServices(PartyWire.SERVICE, NsdManager.PROTOCOL_DNS_SD, l)
    }

    @Suppress("DEPRECATION")
    private fun resolve(m: NsdManager, i: NsdServiceInfo) {
        val add = { r: NsdServiceInfo ->
            val a = if (Build.VERSION.SDK_INT >= 34) r.hostAddresses.firstOrNull() else r.host
            if (a != null) _hosts.value = _hosts.value.filter { it.name != r.serviceName } + Host(r.serviceName, a, r.port)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            m.registerServiceInfoCallback(i, resolver, object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(code: Int) {}
                override fun onServiceUpdated(r: NsdServiceInfo) { add(r); runCatching { m.unregisterServiceInfoCallback(this) } }
                override fun onServiceLost() {}
                override fun onServiceInfoCallbackUnregistered() {}
            })
        } else m.resolveService(i, object : NsdManager.ResolveListener {
            override fun onResolveFailed(r: NsdServiceInfo, code: Int) {}
            override fun onServiceResolved(r: NsdServiceInfo) { add(r) }
        })
    }

    fun stopLooking() { runCatching { discovery?.let { nsd?.stopServiceDiscovery(it) } }; discovery = null }

    fun join(host: Host) { join(host.address.hostAddress ?: return, host.port) }

    /** Also by address, for phones on a network that hides announcements. */
    fun join(address: String, port: Int) {
        leave()
        stopLooking()
        _state.value = State.JOINING
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.w("BackpackArt", "Background work failed", e) }); scope = s
        s.launch {
            try {
                val c = Socket().apply { tcpNoDelay = true; connect(InetSocketAddress(address, port), 4000) }
                socket = c
                val out = PrintWriter(c.getOutputStream().bufferedWriter(), false)
                out.println(PartyWire.HELLO); out.flush()
                launch { for (line in outbox) { out.println(line); out.flush(); if (out.checkError()) break } }
                val lines = c.getInputStream().bufferedReader()
                while (true) {
                    val line = lines.readLine() ?: break
                    if (line == "FULL") { _state.value = State.FULL; return@launch }
                    // The ball or the score, for this phone's half of a game across backpacks.
                    if ((line.startsWith("Q ") || line.startsWith("Z ")) && line.length <= 64) { court(line); continue }
                    // A play group on every backpack: copy its pictures, then show each when the host says.
                    if (Together.heard(line, { id, files -> BackpackService.perform(dev.vibribbonee.backpackart.Action.Follow(id, files)) }, ::showTogether)) continue
                    when (val n = PartyWire.decode(line)) {
                        is News2.You -> { _player.value = n.player; _state.value = State.JOINED }
                        is News2.Game -> { if (n.name != _game.value) { _phone.value = null; _own.value = null; if (n.name != dev.vibribbonee.backpackart.play.LiveGames.RALLY.name) noHalf() }; _game.value = n.name }
                        is News2.Phone -> _phone.value = BackpackService.Companion.PhoneFrame(n.width, n.height, n.rgb)
                        is News2.Own -> if (n.rgb.size == 64 * 64) _own.value = n.rgb
                        is News2.At -> _stage.value = n.stage
                        is News2.Doing -> _feedback.value = n.feedback
                        is News2.Players -> _players.value = n.count
                        is News2.Cards -> _hand.value = n.hand
                        is News2.Frame -> if (n.rgb.size == 64 * 64) _frame.value = n.rgb
                        null -> {}
                    }
                }
                _state.value = State.LOST
            } catch (_: Exception) {
                _state.value = State.LOST
            } finally { runCatching { socket?.close() } }
        }
    }

    /**
     * Games across backpacks run this phone's half here: Rally's right half, with this phone's bat and the ball
     * while it is on this side. Ticked here, so the ball comes back even with no backpack showing it.
     */
    private fun court(line: String) {
        if (line == "Z -") return noHalf() // it's all on the host's backpack
        (MirrorSource.local as? dev.vibribbonee.backpackart.play.Rally)?.let { g -> return synchronized(g) { g.heard(line) } }
        if (!line.startsWith("Z ") || _player.value != 1) return
        val half = dev.vibribbonee.backpackart.play.Rally(kotlin.random.Random.Default, System.currentTimeMillis(), apart = true, court = 1)
        half.heard(line)
        dev.vibribbonee.backpackart.play.CourtLink.toHost = ::say
        MirrorSource.local = half
        scope?.launch {
            while (MirrorSource.local === half) { synchronized(half) { half.tick(System.currentTimeMillis()) }; kotlinx.coroutines.delay(16) }
        }
    }

    private fun showTogether(number: Int?) = BackpackService.pin(number?.let { dev.vibribbonee.backpackart.Pin.Program(it) })

    private fun noHalf() { MirrorSource.local = null; dev.vibribbonee.backpackart.play.CourtLink.toHost = null }

    fun send(e: Input) {
        PartyWire.input(e)?.let { outbox.trySend(it) }
        // This phone's own half, if it runs one, gets the stick at once.
        MirrorSource.local?.let { g -> synchronized(g) { g.input(e, System.currentTimeMillis()) } }
    }

    /** A line for the host from this phone's half of a game. */
    fun say(line: String) { outbox.trySend(line) }

    fun leave() {
        runCatching { socket?.close() }; socket = null
        scope?.cancel(); scope = null
        while (outbox.tryReceive().isSuccess) Unit
        _state.value = State.LOOKING; _player.value = -1; _game.value = null; _feedback.value = null
        noHalf()
        Together.left(::showTogether)
    }
}
