package app.tirgumlive

import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.tirgumlive.adb.Adb
import app.tirgumlive.adb.PhoneSettings
import app.tirgumlive.shell.ShellLink
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What this phone lets the guide to the call sound see and do. Changes nothing: Wireless debugging is «switched on» only where it is on. */
@RunWith(AndroidJUnit4::class)
class PhoneSettingsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun whatTheGuideReads() {
        val r = context.contentResolver
        val port = Adb.discover(context, Adb.CONNECT, 8_000)?.second
        val put = if (port == null) "not tried: Wireless debugging is off" else
            runCatching { Settings.Global.putInt(r, "adb_wifi_enabled", 1) }.fold({ "accepted: $it" }, { "$it" })
        val out = linkedMapOf(
            "wifi" to PhoneSettings.wifi(context), "developer" to PhoneSettings.developer(context),
            "developer_raw" to runCatching { Settings.Global.getString(r, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) }.toString(),
            "adb_wifi_raw" to runCatching { Settings.Global.getString(r, "adb_wifi_enabled") }.toString(), "wireless_seen" to ShellLink.wirelessOn(context),
            "port_found" to (port != null), "may_write" to (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED),
            "switch_on" to put, "names" to PhoneSettings.names(context), "brand" to PhoneSettings.brand(),
            "pages" to PhoneSettings.wirelessPages(context).map { i -> "${i.action} → ${i.resolveActivity(context.packageManager)?.shortClassName}" },
        )
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("facts", out.entries.joinToString("\n") { "${it.key}: ${it.value}" }) })
        assertTrue(PhoneSettings.wirelessPages(context).any { it.resolveActivity(context.packageManager) != null })
    }
}
