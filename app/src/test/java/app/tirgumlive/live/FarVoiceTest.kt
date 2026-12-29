package app.tirgumlive.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Плохо слышно, поднеси телефон ближе»: when it comes and when it goes. */
class FarVoiceTest {
    private val quiet = FarVoice.OVER - 3
    private val loud = FarVoice.OVER + 10
    private val unsure = FarVoice.SURE - .3
    private val sure = FarVoice.SURE + .5
    private var t = 0.0
    private fun FarVoice.say(over: Double, logProb: Double, n: Int = FarVoice.LAST, words: Int = 4): Boolean {
        repeat(n) { t += 3; phrase(t, words, over, logProb) }
        return far
    }

    @Test fun aQuietVoiceTheRecognizerDoubts() {
        val f = FarVoice()
        assertFalse("too few phrases to tell", f.say(quiet, unsure, FarVoice.LAST - 1))
        assertTrue(f.say(quiet, unsure, 1))
    }

    @Test fun oneSignIsNotEnough() {
        assertFalse("quiet and well heard", FarVoice().say(quiet, sure))
        assertFalse("loud and badly heard: another language, a poor line", FarVoice().say(loud, unsure))
    }

    @Test fun oneBadPhraseOfATalkIsNothing() {
        val f = FarVoice()
        f.say(loud, sure)
        assertFalse(f.say(quiet, unsure, 1))
    }

    @Test fun shortWordsDoNotCount() = assertFalse(FarVoice().say(quiet, unsure, 20, words = 1))

    @Test fun itGoesWhenThePhoneIsCloserAndDoesNotBlink() {
        val f = FarVoice()
        f.say(quiet, unsure)
        assertTrue("hardly better", f.say(FarVoice.OVER + FarVoice.OVER_BACK / 2, unsure))
        assertFalse(f.say(loud, sure))
    }

    @Test fun silenceAndAPausePutItAway() {
        val f = FarVoice()
        f.say(quiet, unsure)
        assertTrue(f.look(t + 5))
        assertFalse("nobody has spoken for long", f.look(t + FarVoice.KEEP_S + 1))
        f.say(quiet, unsure)
        f.reset()
        assertFalse(f.far)
        assertFalse(f.say(quiet, unsure, 1))
    }
}
