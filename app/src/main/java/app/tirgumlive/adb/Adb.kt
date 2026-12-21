package app.tirgumlive.adb

import app.tirgumlive.R
import app.tirgumlive.tr
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLException

/**
 * Wireless debugging on this phone, with no other app and no computer. Pairing and the adb client itself are
 * Shizuku-Next's ([AdbPairingClient], [AdbClient], [AdbKey]).
 *
 * Pairing (once): the six digits from «Подключить устройство с кодом» ([PairingService]). After that the phone trusts this
 * app's key, and [shell] finds the TLS port through mDNS and runs a command as the shell user (uid 2000):
 * [app.tirgumlive.shell.ShellLink] starts the call-audio process with it.
 *
 * Android 17 shows apps `adb_enabled` = 0 (a redacted setting), so nothing here reads it: the only test of «is it on» is
 * whether mDNS finds the port and the connection opens.
 */
object Adb {
    private const val TAG = "TirgumAdb"
    const val PAIRING = "_adb-tls-pairing._tcp"
    const val CONNECT = "_adb-tls-connect._tcp"

    private val io = Executors.newCachedThreadPool { r -> Thread(r, "adb-io").apply { isDaemon = true } }
    @Volatile private var key: AdbKey? = null

    private fun key(context: Context): AdbKey = key ?: synchronized(this) {
        key ?: AdbKey(File(context.filesDir, "adb/key.pk8"), "Tirgum").also { key = it }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("adb", Context.MODE_PRIVATE)
    fun isPaired(context: Context): Boolean = prefs(context).getBoolean("paired", false)
    private fun setPaired(context: Context, on: Boolean) = prefs(context).edit().putBoolean("paired", on).apply()

    /** Pairs with the code shown in Wireless debugging; [host] and [port] come from mDNS. Throws on failure. */
    fun pair(context: Context, host: String, port: Int, code: String) {
        var last: Throwable? = null
        for (h in listOf(host, "127.0.0.1").distinct()) {
            try {
                AdbPairingClient(h, port, code, key(context)).use { if (!it.start()) throw AdbException("pairing refused") }
                setPaired(context, true)
                return
            } catch (e: Throwable) {
                last = e
                Log.w(TAG, "pair at $h:$port", e)
                if (wrongCode(e)) break          // wrong on every address
            }
        }
        throw last ?: AdbException("pairing failed")
    }

    fun wrongCode(e: Throwable): Boolean = e is AdbInvalidPairingCodeException

    /** Wireless debugging as found: runs one command after another. */
    class Session internal constructor(private val hosts: List<String>, private val port: Int, private val key: AdbKey) {
        private var host: String? = null

        /** What [command] printed (stdout and stderr), until it ends or [timeoutMs]. */
        fun shell(command: String, timeoutMs: Long): String {
            var last: Throwable? = null
            for (h in host?.let { listOf(it) } ?: hosts) {
                val client = AdbClient(h, port, key)
                try {
                    client.connect()
                } catch (e: Throwable) {
                    last = e
                    Log.w(TAG, "connect $h:$port", e)
                    continue
                }
                host = h
                val out = ByteArrayOutputStream()
                val run = io.submit { client.command("shell:$command") { synchronized(out) { out.write(it) } } }
                try {
                    run.get(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (_: TimeoutException) {
                } catch (e: java.util.concurrent.ExecutionException) {
                    if (synchronized(out) { out.size() } == 0) throw e.cause ?: e
                } finally {
                    client.close()
                }
                return synchronized(out) { out.toString(Charsets.UTF_8.name()) }.trim()
            }
            throw last ?: AdbException("not connected")
        }
    }

    /** This phone's Wireless debugging, tried with a first command; an exception says why not (off: no port found). */
    fun open(context: Context, discoverMs: Long = 6_000): Session {
        val (address, port) = discover(context, CONNECT, discoverMs) ?: throw AdbException(tr(R.string.adb_off))
        val s = Session(listOf("127.0.0.1", address.hostAddress ?: "127.0.0.1").distinct(), port, key(context))
        try {
            s.shell("true", 6_000)
        } catch (e: SSLException) {
            // adbd does not know this key (any more): Android forgets a pairing that was not used for a week
            if (e.message?.contains("CERTIFICATE", true) != true) throw e
            setPaired(context, false)
            throw AdbException(tr(R.string.adb_forgot), e)
        }
        setPaired(context, true)
        return s
    }

    /** The first address and port that mDNS resolves for [type] within [timeoutMs], or null. */
    fun discover(context: Context, type: String, timeoutMs: Long): Pair<InetAddress, Int>? {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return null
        val result = AtomicReference<Pair<InetAddress, Int>?>(null)
        val done = CountDownLatch(1)
        val watcher = Watcher(nsd, type) { host, port ->
            if (result.compareAndSet(null, host to port)) done.countDown()
        }
        watcher.start()
        try {
            done.await(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            watcher.stop()
        }
        return result.get()
    }

    /**
     * mDNS watch for one service type: calls [onFound] with each resolved address and port. Only services of this
     * phone count (adbd advertises with the phone's own addresses); on a shared Wi-Fi another phone's Wireless
     * debugging can show up too, so a service is taken only if its address is one of ours.
     */
    class Watcher(private val nsd: NsdManager, private val type: String, private val onLost: () -> Unit = {}, private val onFound: (InetAddress, Int) -> Unit) {
        @Volatile private var running = false
        /** The name of this phone's service, once found: only its end counts. */
        @Volatile private var mine: String? = null
        private val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { Log.w(TAG, "discovery $type failed: $errorCode") }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(info: NsdServiceInfo) { if (running && info.serviceName == mine) { mine = null; onLost() } }
            override fun onServiceFound(info: NsdServiceInfo) {
                if (running) resolve(info)
            }
        }

        fun start() {
            if (running) return
            running = true
            runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
                .onFailure { Log.w(TAG, "discoverServices $type", it) }
        }

        fun stop() {
            if (!running) return
            running = false
            runCatching { nsd.stopServiceDiscovery(listener) }
        }

        @Suppress("DEPRECATION")
        private fun resolve(info: NsdServiceInfo) {
            if (Build.VERSION.SDK_INT >= 34) {
                val cb = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {}
                    override fun onServiceUpdated(s: NsdServiceInfo) {
                        runCatching { nsd.unregisterServiceInfoCallback(this) }
                        report(s.serviceName, s.hostAddresses, s.port)
                    }
                    override fun onServiceLost() {}
                    override fun onServiceInfoCallbackUnregistered() {}
                }
                runCatching { nsd.registerServiceInfoCallback(info, io, cb) }.onFailure { Log.w(TAG, "resolve", it) }
            } else {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(s: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(s: NsdServiceInfo) = report(s.serviceName, listOfNotNull(s.host), s.port)
                })
            }
        }

        private fun report(name: String?, addresses: List<InetAddress>, port: Int) {
            if (!running || port <= 0) return
            val own = ownAddresses()
            val host = addresses.firstOrNull { it in own } ?: addresses.firstOrNull { it.isLoopbackAddress }
            if (host == null) {
                Log.i(TAG, "$type at $addresses:$port is not this phone")
                return
            }
            mine = name
            onFound(host, port)
        }

        private fun ownAddresses(): Set<InetAddress> = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.toSet()
        }.getOrDefault(emptySet())
    }
}
