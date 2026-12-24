package app.tirgumlive

import app.tirgumlive.CallNames.Logged
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which call of the phone's log a talk was in. Times in seconds. */
class CallNamesTest {
    private fun of(start: Long, end: Long, vararg log: Logged) =
        CallNames.pick(start * 1000, end * 1000, log.map { it.copy(date = it.date * 1000) })?.who

    @Test fun theCallItself() = assertEquals("Dana", of(1010, 1100, Logged(1000, 95, "Dana")))

    /** 40 s of ringing: the talk ends after «began + talked». */
    @Test fun aLongRing() = assertEquals("Dana", of(1045, 1060, Logged(1000, 18, "Dana")))

    @Test fun theTranslationBeganLateInALongCall() = assertEquals("Dana", of(5000, 5400, Logged(1000, 4390, "Dana")))

    /** Two calls in a row: each its own, in any order of the log. */
    @Test fun twoInARow() {
        val a = Logged(1000, 60, "Dana"); val b = Logged(1070, 200, "Bank")
        assertEquals("Dana", of(1005, 1062, b, a))
        assertEquals("Bank", of(1080, 1275, a, b))
        assertEquals("Bank", of(1080, 1275, b, a))
    }

    /** The second one is not in the log yet, or was in another app: no name is better than the neighbour's. */
    @Test fun neverTheNeighbour() {
        assertNull(of(1080, 1275, Logged(1000, 60, "Dana")))
        assertNull(of(1000, 1100, Logged(1200, 60, "Dana")))
        assertNull(of(1000, 1100))
    }

    @Test fun aMissedCallDuringTheTalkIsNotIt() =
        assertEquals("Dana", of(1010, 1100, Logged(1000, 95, "Dana"), Logged(1020, 0, "Spam")))

    /** A call answered while another was on hold. */
    @Test fun theOneOnHoldIsNotIt() =
        assertEquals("Bank", of(1310, 1480, Logged(1000, 1200, "Dana"), Logged(1300, 175, "Bank")))
}
