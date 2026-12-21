package app.tirgumlive

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** What the user downloads as one: «Стандартный» is the translator of «Быстрый», «Полный» adds the model of «Точный». */
enum class Pack(val sets: List<LangPack>) {
    STANDARD(LangPacks.LIVE), FULL(LangPacks.LIVE + LangPacks.EXACT);

    val size: Long get() = sets.sumOf { it.size }
}

/** Why a download stopped; the screen has words for each. What is downloaded stays, and the next press goes on from there. */
sealed class PackProblem(message: String) : Exception(message) {
    /** There is a network, but it is metered (mobile data), and the user did not allow that. */
    class NoWifi : PackProblem("no unmetered network")
    class NoNetwork(why: String = "no network") : PackProblem(why)
    class NoSpace(val need: Long, val free: Long) : PackProblem("needs $need bytes, free $free")
    class Server(val code: Int) : PackProblem("HTTP $code")
    /** The file does not match its SHA-256 and was deleted. */
    class Damaged : PackProblem("SHA-256 mismatch")
    class Stopped : PackProblem("stopped")
}

/** A network the download may use: connections go through it alone, so Wi-Fi going away never moves them to mobile data. */
fun interface Net { fun open(url: URL): HttpURLConnection }

/** Finds the network for a download: an unmetered one (Wi-Fi), or any when mobile data is allowed. */
class Nets(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    fun unmetered(): Net? = find { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) }
    fun any(): Net? = find { true }

    private fun find(ok: (NetworkCapabilities) -> Boolean): Net? {
        val n: Network = manager?.activeNetwork ?: return null
        val c = manager.getNetworkCapabilities(n) ?: return null
        if (!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) || !ok(c)) return null
        return Net { n.openConnection(it) as HttpURLConnection }
    }
}

/**
 * Downloads a [Pack]: checks the network and the free space first, goes on after a break by itself a few times, and leaves
 * what it has for the next press. Blocks its thread; throws a [PackProblem].
 */
class PackDownload(
    private val store: ModelStore,
    private val unmetered: () -> Net?,
    private val any: () -> Net?,
    private val free: () -> Long,
    private val stopped: () -> Boolean,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {
    /** Bytes of the pack still to come. */
    fun left(pack: Pack): Long = pack.sets.filter { !store.isReady(it) }.sumOf { (it.size - store.downloadedBytes(it)).coerceAtLeast(0) }

    fun run(pack: Pack, mobile: Boolean, checking: () -> Unit = {}, progress: (Long, Long) -> Unit) {
        var breaks = 0
        var most = 0L
        while (true) {
            if (stopped()) throw PackProblem.Stopped()
            try {
                val net = (if (mobile) any() else unmetered())
                    ?: throw if (any() != null) PackProblem.NoWifi() else PackProblem.NoNetwork()
                room(pack)
                var before = 0L
                for (set in pack.sets) {
                    if (!store.isReady(set)) store.download(set, net, stopped, checking) { done, _ ->
                        if (before + done > most) { most = before + done; breaks = 0 }
                        progress(before + done, pack.size)
                    }
                    before += set.size
                }
                progress(pack.size, pack.size)
                return
            } catch (e: PackProblem) {
                // before anything came the answer is at once; in the middle the Wi-Fi may be back in a moment
                val network = e is PackProblem.NoWifi || e is PackProblem.NoNetwork
                if (!network || most == 0L || breaks++ >= RETRIES) throw e
            } catch (e: IOException) {
                if (stopped()) throw PackProblem.Stopped()
                room(pack)          // «no space left» is an IOException too
                if (breaks++ >= RETRIES) throw PackProblem.NoNetwork(e.message ?: e.javaClass.simpleName)
            }
            sleep(2_000L shl (breaks - 1))
        }
    }

    private fun room(pack: Pack) {
        val need = left(pack) + RESERVE
        val have = free()
        if (left(pack) > 0 && have < need) throw PackProblem.NoSpace(need, have)
    }

    companion object {
        const val RETRIES = 4
        /** Android itself needs some room left. */
        const val RESERVE = 300_000_000L
    }
}
