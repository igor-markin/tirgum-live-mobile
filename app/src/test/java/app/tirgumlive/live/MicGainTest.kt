package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MicGainTest {
    @Test fun quietSpeechGetsTwentyDecibels() {
        val g = MicGain()
        val s = FloatArray(1600) { 0.01f * (if (it % 2 == 0) 1 else -1) }
        g.process(s)
        assertEquals(0.1f, abs(s[800]), 1e-4f)
    }

    @Test fun loudPeaksAreLimitedNotClipped() {
        val g = MicGain()
        val s = FloatArray(1600) { 0.5f * (if (it % 2 == 0) 1 else -1) }
        g.process(s)
        assertTrue(s.all { abs(it) <= 0.97f + 1e-6f })
        assertEquals(0.97f, abs(s[10]), 1e-4f)
    }

    @Test fun gainComesBackAfterAPeak() {
        val g = MicGain()
        val peak = floatArrayOf(0.9f)
        g.process(peak)
        val after = FloatArray(16000) { 0.01f }
        g.process(after)
        assertTrue(after[0] < 0.02f)          // just after the peak the gain is low
        assertEquals(0.1f, after[15999], 1e-3f) // 1 s later it is back to +20 dB
    }

    private fun tone(a: Float) = FloatArray(1600) { a * (if (it % 2 == 0) 1 else -1) }

    @Test fun onlyQuietSoundIsRaisedWhenAsked() {
        val quiet = MicGain(whenQuiet = true)
        repeat(20) { quiet.process(tone(.01f)) }
        assertEquals(0.1f, abs(tone(.01f).also { quiet.process(it) }[800]), 1e-3f)
        val loud = MicGain(whenQuiet = true)
        repeat(20) { loud.process(tone(.2f)) }
        assertEquals("loud sound as it came", 0.2f, abs(tone(.2f).also { loud.process(it) }[800]), 2e-3f)
    }

    @Test fun aPauseDoesNotBringTheGainUp() {
        val g = MicGain(whenQuiet = true)
        repeat(20) { g.process(tone(.2f)) }
        repeat(20) { g.process(tone(.001f)) }   // 2 s
        assertTrue(abs(tone(.001f).also { g.process(it) }[800]) < .0013f)
    }
}
