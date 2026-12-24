package app.tirgumlive

import android.content.pm.ServiceInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The service has the microphone type exactly while a microphone session runs, whoever asked it to look again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU", application = App::class)
class CallServiceTypeTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val special = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
    private val mic = special or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private var running: org.robolectric.android.controller.ServiceController<CallService>? = null

    @After fun end() { App.core.stopSession(); ListenInput.replay = null; running?.destroy() }

    @Test fun theTypeFollowsTheSession() {
        ListenInput.replay = { object : AudioInput {
            override val label = "fake"; override val silenced = false
            override fun read(out: ShortArray): Int { Thread.sleep(20); return out.size }
            override fun close() {}
        } }
        val core = App.core
        core.state.micAllowed = true
        while (shadowOf(app).nextStartedService != null) Unit
        core.startMic()
        assertNotNull("started for the session", shadowOf(app).nextStartedService)
        val c = Robolectric.buildService(CallService::class.java).create().startCommand(0, 1).also { running = it }
        idle()
        assertEquals(mic, c.get().foregroundServiceType)
        while (shadowOf(app).nextStartedService != null) Unit
        // the call sound came, a pack was downloaded, the app came to the front: none of them is a new start
        CallService.update(app); idle()
        assertNull(shadowOf(app).nextStartedService)
        assertEquals(mic, c.get().foregroundServiceType)
    }
}
