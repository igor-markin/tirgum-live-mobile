package app.tirgumlive

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import app.tirgumlive.shell.KnownWifi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Wireless debugging is switched on by the app itself only on a network where the call sound was started before. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class KnownWifiTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val home = KnownWifi.mark(listOf("192.168.1.1"), "192.168.1.1", listOf("192.168.1.1"), "home")

    @Test fun aNetworkIsToldByItsRouterServersAndDomain() {
        assertEquals(home, KnownWifi.mark(listOf("192.168.1.1"), "192.168.1.1", listOf("192.168.1.1"), "home"))
        assertNotEquals(home, KnownWifi.mark(listOf("10.0.0.1"), "10.0.0.1", listOf("10.0.0.1"), "home"))
        assertNotEquals(home, KnownWifi.mark(listOf("192.168.1.1"), "192.168.1.1", listOf("8.8.8.8"), "home"))
        assertNotEquals(home, KnownWifi.mark(listOf("192.168.1.1"), "192.168.1.1", listOf("192.168.1.1"), "cafe"))
        assertEquals(KnownWifi.mark(listOf("1.1.1.1"), null, listOf("a", "b"), null), KnownWifi.mark(listOf("1.1.1.1"), null, listOf("b", "a"), null))
        assertNull(KnownWifi.mark(emptyList(), null, listOf("8.8.8.8"), null))
    }
    @Test fun nothingAboutTheNetworkIsKeptInWords() = assertFalse("192" in home!! || "home" in home)

    @Test fun theOldestIsForgotten() {
        for (i in 1..14) KnownWifi.keep(context, "n$i")
        KnownWifi.keep(context, "n5")
        assertEquals((3..14).filter { it != 5 }.map { "n$it" } + "n5", KnownWifi.known(context))
    }
    @Test fun withoutWifiOrOnANewOneTheAppDoesNotSwitch() {
        assertFalse(KnownWifi.trusted(context))
        assertEquals(0, Settings.Global.getInt(context.contentResolver, "adb_wifi_enabled", 0))
    }
}
