package app.tirgumlive

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.tirgumlive.ui.Offer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** On a locked phone with its screen on: the button comes over the lock screen without a call, stays, and leaves with the offer. */
@RunWith(AndroidJUnit4::class)
class LockOfferTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext

    @Test fun overTheLockScreen() {
        assumeTrue("locked", LockOffer.locked(context))
        val core = App.core
        var on = true
        // no call: Core takes the offer back each second, this puts it on again
        val again = Thread { while (on) { inst.runOnMainSync { if (on) core.state.offer = Offer.ANSWER }; Thread.sleep(50) } }
        again.start()
        lateinit var watch: LockWatch
        Thread.sleep(200)
        inst.runOnMainSync { watch = LockWatch(context) { if (on) Offer.ANSWER else null }; watch.refresh() }
        try {
            assertTrue("comes", until(5_000) { LockOffer.front })
            Thread.sleep(6_000)          // time for a screenshot
            assertTrue("stays", LockOffer.front)
        } finally { on = false; again.join(); inst.runOnMainSync { core.state.offer = null; watch.stop() } }
        assertTrue("leaves", until(4_000) { !LockOffer.front })
        assertFalse(LockOffer.front)
    }

    private fun until(ms: Long, ok: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) { if (ok()) return true; Thread.sleep(50) }
        return ok()
    }
}
