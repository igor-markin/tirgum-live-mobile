package app.tirgumlive

import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The history of a session waits for [MacLink.stop]'s `done`: it has to come however the session went. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MacLinkStopTest {
    private var done = 0
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun nothingRuns() {
        MacLink.stop(done = { done++ })
        idle()
        assertEquals(1, done)
    }

    /** No translator on this phone: the session's thread is over long before its end. */
    @Test fun sessionWithoutItsModels() {
        MacLink.onPhone = true
        try {
            MacLink.start(RuntimeEnvironment.getApplication(), MacLink.Source.MIC)
            val until = System.currentTimeMillis() + 10_000
            while (MacLink.conn != MacLink.Conn.OFFLINE && System.currentTimeMillis() < until) { Thread.sleep(20); idle() }
            assertEquals(MacLink.Conn.OFFLINE, MacLink.conn)
            Thread.sleep(200); idle()
            MacLink.stop(done = { done++ })
            idle()
            assertEquals(1, done)
            assertFalse("the models can be freed", MacLink.needsModels)
        } finally { MacLink.onPhone = false }
    }

    /** Stopped at once, while its thread is still at work. */
    @Test fun stoppedAtOnce() {
        MacLink.onPhone = true
        try {
            MacLink.start(RuntimeEnvironment.getApplication(), MacLink.Source.MIC)
            MacLink.stop(done = { done++ })
            val until = System.currentTimeMillis() + 10_000
            while (done == 0 && System.currentTimeMillis() < until) { Thread.sleep(20); idle() }
            assertEquals(1, done)
            assertFalse(MacLink.needsModels)
        } finally { MacLink.onPhone = false }
    }
}
