package app.tirgumlive

import android.telecom.Call
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which of several calls «Завершить» ends and whose name is shown. */
class ForemostCallTest {
    private fun of(vararg states: Int) = CallWatch.foremost(states.toList()) { it }

    @Test fun theOneTalking() {
        assertEquals(Call.STATE_ACTIVE, of(Call.STATE_RINGING, Call.STATE_HOLDING, Call.STATE_ACTIVE))
        assertEquals(Call.STATE_ACTIVE, of(Call.STATE_HOLDING, Call.STATE_ACTIVE, Call.STATE_DIALING))
    }

    @Test fun thenDialedThenHeldThenRinging() {
        assertEquals(Call.STATE_DIALING, of(Call.STATE_HOLDING, Call.STATE_DIALING))
        assertEquals(Call.STATE_CONNECTING, of(Call.STATE_RINGING, Call.STATE_CONNECTING))
        assertEquals(Call.STATE_HOLDING, of(Call.STATE_RINGING, Call.STATE_HOLDING))
        assertEquals(Call.STATE_RINGING, of(Call.STATE_DISCONNECTED, Call.STATE_RINGING))
    }

    @Test fun noneLeft() {
        assertNull(of())
        assertNull(of(Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING))
    }
}
