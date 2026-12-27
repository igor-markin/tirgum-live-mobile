package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class MadeUpTest {
    private fun tone(db: Double) = FloatArray(1600) { (sqrt(2.0) * 10.0.pow(db / 20) * sin(2 * PI * 200 * it / 16000)).toFloat() }

    /** 20 s of a room at -40 dB, then `n` tenths of a second at `db`; the sound of that end. */
    private fun after(db: Double, n: Int, room: Double = -40.0): Loudness.Of {
        val l = Loudness()
        repeat(200) { l.add(tone(room)) }
        repeat(n) { l.add(tone(db)) }
        return l.of(20.0, 20.0 + n * .1 - .05)!!
    }

    @Test fun thanksNobodySaidAreDropped() {
        assertTrue(MadeUp.thanks("תודה רבה.", after(-40.0, 5)))                              // the room itself
        assertTrue(MadeUp.thanks("תודה רבה", after(-35.0, 5), -2.1))
        assertTrue(MadeUp.thanks("רבה.", after(-30.0, 3), -1.6))                             // a click, and the recognizer doubts
        val zeros = Loudness().apply { repeat(100) { add(FloatArray(1600)) } }
        assertTrue(MadeUp.thanks("תודה רבה", zeros.of(3.4, 4.1), -2.15))                     // a line switched off
    }

    @Test fun zerosAtTheStartDoNotMakeTheRoomLoud() {
        val l = Loudness().apply { repeat(5) { add(FloatArray(1600)) }; repeat(15) { add(tone(-40.0)) } }
        assertTrue(MadeUp.thanks("תודה רבה", l.of(.9, 1.6), -1.8))
    }

    @Test fun realThanksStay() {
        assertFalse(MadeUp.thanks("תודה.", after(-25.0, 4), -1.5))
        assertFalse("quiet but sure", MadeUp.thanks("תודה רבה.", after(-30.0, 3), -.6))
        assertFalse("long enough", MadeUp.thanks("תודה רבה לכם.", after(-30.0, 6), -1.5))
        assertFalse("other words", MadeUp.thanks("תודה על הכול", after(-40.0, 5), -2.0))
        assertFalse("no sound to judge by", MadeUp.thanks("תודה רבה", null, -2.0))
        assertFalse(MadeUp.onlyThanks("לך")); assertFalse(MadeUp.onlyThanks(""))
    }

    @Test fun onlyTheLastHalfMinuteIsKept() {
        val l = Loudness().apply { repeat(1000) { add(tone(-40.0)) } }
        assertNull(l.of(10.0, 11.0))
        assertEquals(0.0, l.of(98.0, 99.0)!!.over, .01)
    }

    /** A detector that hears a voice in every window whose last sample is above zero. */
    private fun voice(vararg parts: Pair<Double, Boolean>) = Voice { if (it.last() > 0) .9f else .1f }.apply {
        for ((s, spoken) in parts) add(FloatArray((s * 16000).toInt()) { if (spoken) .1f else 0f })
    }

    @Test fun loudNoiseWithoutAVoiceIsNotThanks() {
        val loud = after(-15.0, 6)
        assertFalse(MadeUp.thanks("תודה רבה", loud, -.6))
        assertTrue(MadeUp.thanks("תודה רבה", loud, -.6, voice = 0.0))
        assertFalse(MadeUp.thanks("תודה רבה", loud, -.6, voice = .5))
        assertFalse("other words", MadeUp.thanks("תודה על הכול", loud, -.6, voice = 0.0))
        assertTrue("no loudness yet", MadeUp.thanks("תודה רבה", null, voice = 0.0))
    }

    @Test fun secondsOfSpeechAreCountedOnTheAudioClock() {
        val v = voice(2.0 to false, 1.0 to true, 2.0 to false)
        assertEquals(0.0, v.seconds(.5, 1.5)!!, .001)
        assertEquals(1.0, v.seconds(1.5, 3.5)!!, .07)
        assertEquals(.5, v.seconds(2.5, 4.0)!!, .07)
        assertNull("not heard yet", v.seconds(6.0, 7.0))
    }

    @Test fun speechIsKeptForHalfAMinute() {
        val v = voice(60.0 to true)
        assertNull(v.seconds(5.0, 6.0))
        assertEquals(1.0, v.seconds(58.0, 59.0)!!, .07)
    }

    /** The microphone gives pieces of any size; every window comes with the end of the one before. */
    @Test fun piecesOfAnySizeMakeWholeWindows() {
        val got = mutableListOf<FloatArray>()
        val v = Voice { got += it; 1f }
        var t = 0
        repeat(10) { v.add(FloatArray(700) { (++t).toFloat() }) }
        assertEquals(7000 / Voice.WINDOW, got.size)
        for ((i, w) in got.withIndex()) {
            assertEquals(Voice.CONTEXT + Voice.WINDOW, w.size)
            assertEquals(maxOf(0, i * Voice.WINDOW - Voice.CONTEXT + 1).toFloat(), w[0], 0f)
            assertEquals(((i + 1) * Voice.WINDOW).toFloat(), w.last(), 0f)
        }
    }

    @Test fun aDetectorThatFailedDropsNothing() {
        val v = Voice { -1f }.apply { add(FloatArray(16000)) }
        assertNull(v.seconds(0.0, 1.0))
        assertFalse(MadeUp.thanks("תודה רבה", after(-15.0, 6), voice = v.seconds(0.0, 1.0)))
    }
}
