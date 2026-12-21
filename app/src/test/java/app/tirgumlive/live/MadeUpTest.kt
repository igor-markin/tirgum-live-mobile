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
}
