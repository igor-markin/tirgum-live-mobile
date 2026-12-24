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

    private class Slow(val log: MutableList<String>, val n: Int) : AudioInput {
        override val label = "fake"
        override val silenced = false
        override fun read(out: ShortArray): Int { Thread.sleep(20); out.fill(7); return out.size }
        /** As a phone that takes its time to let the microphone go. */
        override fun close() { Thread.sleep(700); log += "closed $n" }
    }

    private fun wait(what: () -> Boolean): Boolean {
        val until = System.currentTimeMillis() + 10_000
        while (!what() && System.currentTimeMillis() < until) { Thread.sleep(10); idle() }
        return what()
    }

    /** The main thread is not held, and the next session opens the microphone only after the last one closed it. */
    @Test fun startStopStart() {
        MacLink.onPhone = false
        val log = java.util.Collections.synchronizedList(mutableListOf<String>())
        val n = java.util.concurrent.atomic.AtomicInteger()
        ListenInput.replay = { val i = n.incrementAndGet(); log += "open $i"; Slow(log, i) }
        try {
            MacLink.start(RuntimeEnvironment.getApplication(), MacLink.Source.MIC)
            org.junit.Assert.assertTrue(wait { log.size == 1 })
            val t = System.nanoTime()
            MacLink.stop(done = { done++ })
            MacLink.start(RuntimeEnvironment.getApplication(), MacLink.Source.MIC)
            val ms = (System.nanoTime() - t) / 1_000_000
            org.junit.Assert.assertTrue("the main thread waited $ms ms", ms < 400)
            org.junit.Assert.assertTrue(wait { log.size == 3 })
            assertEquals(listOf("open 1", "closed 1", "open 2"), log.toList())
            assertEquals(1, done)
        } finally { MacLink.stop(); ListenInput.replay = null }
    }

    /** The translator is not there: a talk that is recorded is recorded to its end, and the screen says so. */
    @Test @Config(application = App::class) fun theRecordingOutlivesTheTranslator() {
        val dir = java.nio.file.Files.createTempDirectory("rec").toFile()
        val rec = Recorder(Recordings(dir), "talk", stereo = false) {}
        ListenInput.replay = { Slow(java.util.Collections.synchronizedList(mutableListOf()), 1) }
        MacLink.onPhone = true
        try {
            MacLink.start(RuntimeEnvironment.getApplication(), MacLink.Source.MIC, null, rec)
            org.junit.Assert.assertTrue(wait { MacLink.conn == MacLink.Conn.OFFLINE })
            org.junit.Assert.assertTrue(MacLink.detail, MacLink.detail.startsWith(tr(R.string.engine_stopped_rec)))
            Thread.sleep(500); idle()
            assertEquals("fake", MacLink.input)
            MacLink.stop(done = { done++ })
            org.junit.Assert.assertTrue(wait { done == 1 })
            rec.finish()
            org.junit.Assert.assertTrue(Recordings(dir).file("talk")!!.length() > 0)
        } finally { MacLink.onPhone = false; ListenInput.replay = null }
    }
}
