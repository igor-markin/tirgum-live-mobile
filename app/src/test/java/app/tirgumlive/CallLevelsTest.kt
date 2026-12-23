package app.tirgumlive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLevelsTest {
    /** Levels for each output, as Android keeps them: 1 the earpiece, 2 the loudspeaker. Media is always on the loudspeaker. */
    private class FakePhone(override var callOn: Int = 2) : CallLevels.Phone {
        val calls = mutableMapOf(1 to 15, 2 to 8)
        var speakerMedia = 7
        override val voiceOn get() = callOn
        override val mediaOn = 2
        override var call: Int get() = calls.getValue(callOn); set(v) { calls[callOn] = v }
        override val callMin = 1
        override var media: Int get() = speakerMedia; set(v) { speakerMedia = v }
        override val mediaMax = 25
        override val voice get() = if (callOn == 2) speakerMedia / 25f else 1f
    }
    private class FakeStore : CallLevels.Store {
        val m = HashMap<String, Int>()
        override fun get(key: String) = m[key]
        override fun set(key: String, was: Int?) { if (was == null) m.remove(key) else m[key] = was }
        override val isEmpty get() = m.isEmpty()
    }
    private val phone = FakePhone()
    private val store = FakeStore()
    private val levels = CallLevels(phone, store)
    private fun asBefore() {
        assertEquals(mapOf(1 to 15, 2 to 8), phone.calls); assertEquals(7, phone.speakerMedia); assertTrue(store.isEmpty)
    }

    @Test fun onTheLoudspeakerTheVoiceIsLoudAndTheOtherSideQuiet() {
        levels.set(true)
        assertEquals(1, phone.call); assertEquals(20, phone.media)
        repeat(3) { levels.set(true) }
        levels.set(false)
        asBefore()
    }
    @Test fun inTheEarpieceTheMediaVolumeIsLeftAlone() {
        phone.callOn = 1
        levels.set(true)
        assertEquals(1, phone.call); assertEquals(7, phone.media)
        levels.set(false)
        asBefore()
    }
    @Test fun theLoudspeakerSwitchedMeanwhile() {
        levels.set(true); phone.callOn = 1; levels.set(true)          // switched in the dialer, not here
        assertEquals("nothing plays on the loudspeaker now", 7, phone.media)
        assertEquals(1, phone.call)
        levels.set(false)
        assertEquals(15, phone.call)
        phone.callOn = 2; levels.set(false)                             // the next time the loudspeaker is used
        asBefore()
    }
    @Test fun aCrashDoesNotLeaveThePhoneQuiet() {
        levels.set(true)
        CallLevels(phone, store).set(false)
        asBefore()
    }
    @Test fun whatTheUserSetsByHandStays() {
        levels.set(true); phone.call = 4; levels.set(true)
        assertEquals(4, phone.call)
        levels.set(false)
        assertEquals(8, phone.call)
        levels.set(true); phone.call = 12; levels.set(false)
        assertEquals(12, phone.call)
    }
}
