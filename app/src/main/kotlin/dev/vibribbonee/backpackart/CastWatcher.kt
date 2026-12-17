package dev.vibribbonee.backpackart

import android.annotation.SuppressLint
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume

/** Finds the Cast devices on the same Wi-Fi and follows them for as long as [run] does. Never controls them. */
object CastWatcher {
    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track
    private val playing = ConcurrentHashMap<String, Track>()

    suspend fun run(context: Context) = try {
        coroutineScope {
            val nsd = context.getSystemService(NsdManager::class.java)
            val events = Channel<Pair<Boolean, NsdServiceInfo>>(Channel.UNLIMITED)
            val listener = object : NsdManager.DiscoveryListener {
                override fun onServiceFound(i: NsdServiceInfo) { events.trySend(true to i) }
                override fun onServiceLost(i: NsdServiceInfo) { events.trySend(false to i) }
                override fun onDiscoveryStarted(type: String) = Unit
                override fun onDiscoveryStopped(type: String) = Unit
                override fun onStartDiscoveryFailed(type: String, code: Int) { Log.w(TAG, "Cannot look for Cast devices ($code)") }
                override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
            }
            nsd.discoverServices("_googlecast._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
            val devices = HashMap<String, Job>()
            try {
                for ((found, info) in events) {
                    devices.remove(info.serviceName)?.cancel()
                    if (!found) continue
                    val (host, port) = resolve(nsd, info) ?: continue
                    Log.i(TAG, "Following a Cast device")
                    devices[info.serviceName] = launch { while (true) { follow(info.serviceName, host, port); delay(15_000) } }
                }
            } finally { runCatching { nsd.stopServiceDiscovery(listener) } }
        }
    } finally { playing.clear(); _track.value = null }

    @Suppress("DEPRECATION") // its replacement needs Android 14
    private suspend fun resolve(nsd: NsdManager, info: NsdServiceInfo): Pair<InetAddress, Int>? = suspendCancellableCoroutine { c ->
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onServiceResolved(i: NsdServiceInfo) { if (c.isActive) c.resume(i.host?.let { it to i.port }) }
            override fun onResolveFailed(i: NsdServiceInfo, code: Int) { if (c.isActive) c.resume(null) }
        })
    }

    private suspend fun follow(name: String, host: InetAddress, port: Int) = withContext(Dispatchers.IO) {
        val socket = tls.socketFactory.createSocket()
        val helper = launch { try { awaitCancellation() } finally { runCatching { socket.close() } } }
        try {
            socket.soTimeout = 20_000
            socket.connect(InetSocketAddress(host, port), 5000)
            val session = CastSession(socket.getInputStream(), socket.getOutputStream()) { update(name, it) }
            val pings = launch { while (true) { delay(5000); runCatching { session.ping() } } }
            try { session.run() } finally { pings.cancel() }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Log.i(TAG, "A Cast device stopped answering: ${e.javaClass.simpleName}")
        } finally { helper.cancel(); update(name, null) }
    }

    @Synchronized
    private fun update(name: String, t: Track?) {
        if (t == null) playing.remove(name) else playing[name] = t
        // Stay with the one on show while it plays.
        _track.value = playing.values.firstOrNull { it.playing && it.sameSong(_track.value) } ?: playing.values.firstOrNull { it.playing }
    }

    /**
     * Cast devices make their own certificates, so there is nothing to check them against. Nothing private is sent, and
     * all that comes back is a title and a picture.
     */
    private val tls: SSLContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(@SuppressLint("CustomX509TrustManager") object : X509TrustManager {
            @SuppressLint("TrustAllX509TrustManager") override fun checkClientTrusted(c: Array<X509Certificate>, type: String) = Unit
            @SuppressLint("TrustAllX509TrustManager") override fun checkServerTrusted(c: Array<X509Certificate>, type: String) = Unit
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
        }), SecureRandom())
    }
    private const val TAG = "CastWatcher"
}
