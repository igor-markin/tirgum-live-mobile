package app.tirgumlive.shell

import android.app.Application
import android.os.Binder
import android.provider.Settings
import app.tirgumlive.BuildConfig
import app.tirgumlive.ICallAudio
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The shell process ends when the user says so and stays ended; what the app switched on, it switches off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ShellStopTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private var ended = 0

    private inner class Process : ICallAudio.Default() {
        private val binder = Binder().also { it.attachInterface(this, "app.tirgumlive.ICallAudio") }
        override fun asBinder() = binder
        override fun destroy() { ended++ }
    }
    private fun offers() = ShellLink.accept(app, Process().asBinder(), ShellLink.token(app), BuildConfig.VERSION_CODE)

    @After fun end() { ShellLink.stop(app); ShellLink.wanted(app) }

    @Test fun stoppedByTheUserItStaysStopped() {
        assertTrue(offers())
        assertEquals(ShellLink.State.READY, ShellLink.state(app))
        ShellLink.stop(app)
        assertEquals(1, ended)
        assertNull(ShellLink.service)
        ShellLink.kick(app, force = true)
        assertTrue("the app's own tries do not count as the user's wish", ShellLink.stopped(app))
        assertFalse("nobody is asked to bring it back", ShellLink.needsUser(app))
        assertFalse("a process that did not hear it", offers())
        assertEquals("is told again", 2, ended)
        ShellLink.kick(app, force = true, asked = true)
        assertFalse(ShellLink.stopped(app))
        assertTrue(offers())
    }

    private fun wireless() = Settings.Global.getInt(app.contentResolver, "adb_wifi_enabled", 0)
    private fun left(on: Boolean) = app.getSharedPreferences("shell", 0).edit().putBoolean("wireless_switched", on).commit()

    @Test fun wirelessDebuggingLeftOnIsSwitchedOff() {
        Settings.Global.putInt(app.contentResolver, "adb_wifi_enabled", 1)
        left(true)
        ShellLink.tidy(app)
        assertEquals(0, wireless())
        // from now on it is the user's own
        Settings.Global.putInt(app.contentResolver, "adb_wifi_enabled", 1)
        ShellLink.tidy(app)
        assertEquals("the user switched it on", 1, wireless())
    }

    @Test fun anAppStoppedInTheSettingsIsNotStartedUntilOpened() {
        val answers = ArrayDeque(listOf(true, true, true, false))
        var pauses = 0
        ShellMain.waitWhileStopped({ answers.removeFirst() }) { pauses++ }
        assertEquals("waits for as long as it is stopped", 3, pauses)
        ShellMain.waitWhileStopped({ null }) { pauses++ }
        assertEquals("not known: the hand-over goes on as before", 3, pauses)
    }

    @Test fun threeQuickDeathsAreEnough() {
        val d = ShellMain.QuickDeaths()
        assertEquals(listOf(false, false, true), List(3) { d.died(800) })
        val other = ShellMain.QuickDeaths()
        assertFalse(other.died(800)); assertFalse(other.died(800))
        assertFalse("it lived in between", other.died(60_000))
        assertFalse(other.died(800)); assertFalse(other.died(800))
        assertTrue(other.died(800))
    }
}
