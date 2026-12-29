package app.tirgumlive.adb

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings
import app.tirgumlive.R
import app.tirgumlive.tr

/** The pages of the phone's Settings that lead to Wireless debugging, their names there, and what is on already. */
object PhoneSettings {
    private const val PACKAGE = "com.android.settings"

    /** Wi‑Fi is connected (Android shows Wireless debugging only then). A VPN over it does not count against it. */
    fun wifi(context: Context): Boolean {
        val m = context.getSystemService(ConnectivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return m.allNetworks.any { m.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
    }

    /** Android 17 tells apps «off» whatever it is: there [developer] false means nothing, and the user is asked. */
    fun developerHidden(context: Context): Boolean = android.os.Build.VERSION.SDK_INT >= 37 && !developer(context)

    fun developer(context: Context): Boolean =
        runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0 }.getOrDefault(false)

    /** What the guide tells the user to look for. */
    data class Names(val wireless: String, val pairCode: String, val build: String, val usb: String)

    /**
     * The names as this phone writes them, read from its own Settings app in the phone's language: Tirgum is in Russian on a
     * phone in English or Hebrew too. Another language than the app's gets the app's words in brackets.
     */
    fun names(context: Context): Names {
        val settings: Resources? = runCatching {
            val system = Configuration(Resources.getSystem().configuration)
            context.createPackageContext(PACKAGE, 0).createConfigurationContext(system).resources
        }.getOrNull()
        @Suppress("DiscouragedApi")
        fun name(id: String, ours: Int): String {
            val own = tr(ours)
            val theirs = settings?.runCatching { getString(getIdentifier(id, "string", PACKAGE)) }?.getOrNull()?.trim().orEmpty()
            return if (theirs.isEmpty() || plain(theirs) == plain(own)) "«$own»" else "«$theirs» ($own)"
        }
        return Names(name("adb_wireless_settings", R.string.set_wireless), name("adb_pair_method_code_title", R.string.set_pair_code),
            name("build_number", R.string.set_build), name("enable_adb", R.string.set_usb))
    }

    private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Pages to try in this order: Wireless debugging itself (what a long press on its quick-settings tile opens), then the developer options at its row. */
    fun wirelessPages(context: Context): List<Intent> {
        val tiles = listOf("AdbWirelessDebuggingDevelopmentTile", "DevelopmentTiles\$WirelessDebugging")
            .map { ComponentName(PACKAGE, "$PACKAGE.development.qstile.$it") }
            .filter { runCatching { context.packageManager.getServiceInfo(it, android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS) }.isSuccess }
        return tiles.map {
            Intent(android.service.quicksettings.TileService.ACTION_QS_TILE_PREFERENCES).setPackage(PACKAGE)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } + Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
            putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", "toggle_adb_wireless") })
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
    }

    enum class Brand { SAMSUNG, XIAOMI, OTHER }

    fun brand(maker: String = android.os.Build.MANUFACTURER): Brand = when (maker.lowercase()) {
        "samsung" -> Brand.SAMSUNG
        "xiaomi", "redmi", "poco" -> Brand.XIAOMI
        else -> Brand.OTHER
    }
}
