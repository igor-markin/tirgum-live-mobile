package app.tirgumlive

import android.Manifest
import android.app.NotificationManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** What a session leaves on the disk and on the screens around it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU", application = App::class)
class SessionKeptTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val core get() = App.core
    private val talks get() = File(app.filesDir, "history").list().orEmpty().toList()
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun until(ok: () -> Boolean): Boolean { val end = System.currentTimeMillis() + 10_000; while (!ok() && System.currentTimeMillis() < end) { Thread.sleep(20); idle() }; return ok() }
    private fun begin() {
        ListenInput.replay = { object : AudioInput {
            override val label = "fake"; override val silenced = false
            override fun read(out: ShortArray): Int { Thread.sleep(20); return out.size }
            override fun close() {}
        } }
        core.state.micAllowed = true
        core.startMic(); idle()
    }
    @After fun end() { core.stopSession(); idle(); ListenInput.replay = null; core.setPref("keep_talks", "false"); core.state.note = null; core.state.lastCall = null }

    private fun secondsPassed(n: Long) {
        val s = Core::class.java.getDeclaredField("session").apply { isAccessible = true }.get(core) as History.Session
        s.lines += History.Line(1, "mic", 1.0, "שלום", "Здравствуйте", true)
        History.Session::class.java.getDeclaredField("startMs").apply { isAccessible = true }.setLong(s, System.currentTimeMillis() - n * 1000)
        Core::class.java.getDeclaredMethod("everySecond").apply { isAccessible = true }.invoke(core)
    }

    /** The phone may stop the app in the second hour: a kept talk is on the disk every half a minute, without a recording too. */
    @Test fun aKeptTalkIsOnTheDiskBeforeItsEnd() {
        core.setPref("keep_talks", "true")
        begin()
        secondsPassed(30)
        assertTrue(until { talks.isNotEmpty() })
    }

    @Test fun aTalkThatIsNotKeptIsNotWritten() {
        begin()
        val before = talks
        secondsPassed(30)
        Thread.sleep(300)
        assertEquals(before, talks)
    }

    /** After a call without words the next talk was hidden behind the call's end; its note stayed too. */
    @Test fun aNewSessionForgetsTheLastCall() {
        core.state.lastCall = "20261229-100000"; core.state.note = "old"
        begin()
        assertNull(core.state.lastCall)
        assertNull(core.state.note)
    }

    /** «Слушать» touched twice: the second touch meets «Пауза» in the same place. */
    @Test fun aSecondTouchOfTheStartIsNoPause() {
        fun pass(ms: Long) = org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(ms))
        begin()
        pass(1_500)
        core.togglePause(); idle()
        assertEquals(false, core.state.session?.paused)
        assertEquals(false, MacLink.paused)
        pass(500)
        core.togglePause(); idle()
        assertEquals(true, core.state.session?.paused)
        // going on is never too early
        core.togglePause(); idle()
        assertEquals(false, core.state.session?.paused)
    }

    /** The second window closed: the first still sends letters and files. */
    @Test fun twoWindows() {
        val a = Robolectric.buildActivity(MainActivity::class.java).create()
        val b = Robolectric.buildActivity(MainActivity::class.java).create()
        a.destroy()
        assertNotNull("the one that is open", core.mail)
        assertNotNull(core.shareText); assertNotNull(core.shareFile); assertNotNull(core.sendToBack)
        b.destroy()
        assertNull(core.mail)
    }

    /** A download that ended: the notification of the stopped service does not come back. */
    @Test fun noNotificationAfterTheService() {
        val nm = shadowOf(app.getSystemService(NotificationManager::class.java))
        val c = Robolectric.buildService(CallService::class.java).create().startCommand(0, 1)
        idle()
        val refresh = CallService::class.java.getDeclaredMethod("refresh").apply { isAccessible = true }
        c.destroy(); idle()
        app.getSystemService(NotificationManager::class.java).cancelAll()
        refresh.invoke(c.get())
        assertEquals(0, nm.size())
    }

    private fun actions(a: MainActivity) = MainActivity::class.java.getDeclaredField("actions").apply { isAccessible = true }.get(a) as app.tirgumlive.ui.AppActions

    /** Denied twice: Android answers at once with no window, and the app opens its page in Settings. */
    @Test fun aPermissionDeniedForGood() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = c.get()
        actions(a).requestMic(); idle()
        val asked = shadowOf(a).lastRequestedPermission
        assertEquals(Manifest.permission.RECORD_AUDIO, asked.requestedPermissions.single())
        while (shadowOf(a).nextStartedActivity != null) Unit
        a.onRequestPermissionsResult(asked.requestCode, asked.requestedPermissions, intArrayOf(android.content.pm.PackageManager.PERMISSION_DENIED)); idle()
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(a).nextStartedActivity?.action)
        // the user read the window and said no
        actions(a).requestMic(); idle()
        val again = shadowOf(a).lastRequestedPermission
        while (shadowOf(a).nextStartedActivity != null) Unit
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3))
        a.onRequestPermissionsResult(again.requestCode, again.requestedPermissions, intArrayOf(android.content.pm.PackageManager.PERMISSION_DENIED)); idle()
        assertNull(shadowOf(a).nextStartedActivity)
        c.destroy()
    }

    /** The report tells how the call's sound was opened, and nothing that was said. */
    @Test fun theReportTellsOfTheCallSound() {
        Trace.event("shell_link", "event" to "start", "ok" to false, "grant" to "Security exception", "result" to "refused")
        Trace.event("call_open", "source" to "downlink", "ok" to false, "error" to "источник 3 IllegalStateException")
        Trace.event("mt", "he" to "secret words")
        val log = Trace.log(50).joinToString("\n")
        for (s in listOf("event=start", "grant=Security exception", "result=refused", "source=downlink", "IllegalStateException")) assertTrue("$s\n$log", s in log)
        assertTrue(log, "secret" !in log)
    }
}
