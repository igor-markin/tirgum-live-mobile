package app.tirgumlive.shell

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.security.MessageDigest

/**
 * The Wi-Fi networks where the call sound was started before. Only there may the app switch Wireless debugging on by itself:
 * anywhere else Android asks the user «Allow wireless debugging on this network?» each time.
 *
 * A network is told by its router, name servers and domain, since its name needs the location permission. Two networks with the
 * same factory settings look alike; there Android asks once, and [refuse] keeps the app quiet until the phone joins another.
 */
object KnownWifi {
    private const val KEY = "known_wifi"
    private const val MOST = 12
    /** The connection on which Android did not let an automatic switch stand. */
    @Volatile private var refused: Network? = null

    private fun prefs(context: Context) = context.getSharedPreferences("shell", Context.MODE_PRIVATE)

    /** The Wi-Fi the phone is on (not a VPN over it) and its mark; null without one. */
    private fun here(context: Context): Pair<Network, String>? = runCatching {
        val m = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val n = m.allNetworks.firstOrNull {
            val c = m.getNetworkCapabilities(it)
            c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } ?: return null
        val l = m.getLinkProperties(n) ?: return null
        // the IPv6 addresses change with the provider's prefix
        val router = l.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway as? Inet4Address }.map { it.hostAddress.orEmpty() }
        mark(router, l.dhcpServerAddress?.hostAddress, l.dnsServers.filterIsInstance<Inet4Address>().map { it.hostAddress.orEmpty() }, l.domains)?.let { n to it }
    }.getOrNull()

    /** A network's mark: a hash, so that nothing about it is kept in words; null when there is nothing to tell it by. */
    fun mark(router: List<String>, dhcp: String?, dns: List<String>, domains: String?): String? {
        if (router.isEmpty() && dhcp == null) return null
        val text = listOf(router.sorted().joinToString(","), dhcp.orEmpty(), dns.sorted().joinToString(","), domains.orEmpty()).joinToString("|")
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    }

    /** The app may switch Wireless debugging on here without being asked. */
    fun trusted(context: Context): Boolean {
        val (network, mark) = here(context) ?: return false
        return network != refused && mark in known(context)
    }

    /** The call sound was started on this network. */
    fun remember(context: Context) {
        val (_, mark) = here(context) ?: return
        refused = null
        keep(context, mark)
    }

    /** Android asked the user, or switched Wireless debugging off again: no more by itself on this connection. */
    fun refuse(context: Context) { refused = here(context)?.first }

    /** The newest last. */
    fun known(context: Context): List<String> = prefs(context).getString(KEY, null)?.split(' ')?.filter { it.isNotEmpty() } ?: emptyList()

    fun keep(context: Context, mark: String) =
        prefs(context).edit().putString(KEY, (known(context) - mark + mark).takeLast(MOST).joinToString(" ")).apply()
}
