package app.tirgumlive

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioRecord
import java.util.concurrent.atomic.AtomicInteger

/** A microphone that stops, stays silent or never opens is said, not waited for in silence. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MicLostTest {
    private class Fake(override val silenced: Boolean = false, val gives: () -> Int) : AudioInput {
        override val label = "fake"
        override fun read(out: ShortArray): Int { Thread.sleep(5); return gives() }
        override fun close() {}
    }

    private fun wait(what: () -> Boolean): Boolean {
        val until = System.currentTimeMillis() + 10_000
        while (!what() && System.currentTimeMillis() < until) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle() }
        return what()
    }

    @org.junit.Before fun begin() { MacLink.onPhone = false }
    @After fun end() { ListenInput.replay = null; MacLink.stop(); shadowOf(Looper.getMainLooper()).idle(); ShadowAudioRecord.clearSource() }

    @Test fun oneThatStopsAtOnceIsToldAndTakenBack() {
        val opened = AtomicInteger()
        var well = false
        ListenInput.replay = { opened.incrementAndGet(); Fake { if (well) 1600 else -1 } }
        MacLink.start(RuntimeEnvironment.getApplication(), MacLink.Source.MIC)
        assertTrue(wait { MacLink.trouble == MicTrouble.LOST })
        assertTrue("not opened again and again: ${opened.get()}", opened.get() <= Reopening.MOST + 1)
        well = true
        assertTrue(wait { MacLink.trouble == null })
    }

    @Test fun silenceFromAndroidIsTold() {
        ListenInput.replay = { Fake(silenced = true) { 1600 } }
        MacLink.start(RuntimeEnvironment.getApplication(), MacLink.Source.MIC)
        assertTrue(wait { MacLink.trouble == MicTrouble.SILENCED })
        MacLink.stop()
        assertNull(MacLink.trouble)
    }

    @Test fun theFirstEndIsOpenedAtOnceTheNextWait() {
        val slept = mutableListOf<Long>(); val told = mutableListOf<Boolean>()
        val r = Reopening({ slept += it }) { told += it }
        r.failed(opened = true)
        assertEquals(emptyList<Long>(), slept)
        r.failed(opened = true); r.failed(opened = false); r.failed(opened = false)
        assertEquals(List(3) { Reopening.PAUSE_MS }, slept)
        assertEquals(listOf(true), told)
        r.heard(); r.heard()
        assertEquals(listOf(true, false), told)
        r.failed(opened = false)
        assertEquals("one that did not open at all is not asked again at once", 4, slept.size)
    }

    @Test fun anErrorEndsTheInput() {
        ShadowAudioRecord.setSourceProvider { object : ShadowAudioRecord.AudioRecordSource {
            override fun readInShortArray(audioData: ShortArray, offsetInShorts: Int, sizeInShorts: Int, isBlocking: Boolean) = android.media.AudioRecord.ERROR_DEAD_OBJECT
        } }
        val am = RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val mic = MicInput(am)
        assertTrue(mic.ok)
        assertEquals(-1, mic.read(ShortArray(160)))
        mic.close()
    }
}
