package com.markin.hebrewlive.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** The phone mode (0.55.0, T-790): the server's rules ported here. Synthetic text and sound only. */
class PhoneModeTest {
    private fun tone(hz: Double, seconds: Double, level: Double = .2) = FloatArray((16000 * seconds).toInt()) { i ->
        (level * (1..5).sumOf { k -> sin(2 * PI * hz * k * i / 16000) / k }).toFloat()
    }

    @Test fun pitchTellsAManFromAWoman() {
        assertEquals("m", VoicePitch.gender(VoicePitch.hz(tone(110.0, 1.0))))
        assertEquals("f", VoicePitch.gender(VoicePitch.hz(tone(210.0, 1.0))))
        assertNull(VoicePitch.gender(VoicePitch.hz(tone(152.0, 1.0))))
        assertNull(VoicePitch.hz(tone(110.0, .2)))
        assertNull(VoicePitch.hz(FloatArray(16000)))
    }

    @Test fun aPauseNeedsSpeechBeforeIt() {
        val p = EnergyPause(1.0)
        val quiet = FloatArray(1600)
        repeat(30) { assertFalse(p.step(quiet)) }
        repeat(5) { assertFalse(p.step(tone(150.0, .1))) }
        repeat(9) { assertFalse(p.step(quiet)) }
        assertTrue(p.step(quiet))
        p.reset()
        repeat(20) { assertFalse(p.step(quiet)) }
    }

    @Test fun notHebrewNeedsBothFewWordsAndDoubt() {
        assertTrue(NotHebrew.judge("א ב ג ד", .5, -1.4))
        assertFalse("sure of it", NotHebrew.judge("א ב ג ד", .5, -.6))
        assertFalse("real words", NotHebrew.judge("א ב ג ד", 1.0, -1.2))
        assertFalse("too short", NotHebrew.judge("א ב", .0, -2.0))
    }

    /** Gives the Hebrew back: the tests look at where cards are cut. */
    private class Echo : RawModel {
        var calls = 0
        override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String): String { calls++; return "перевод" }
        override fun lastCallInfo(): Map<String, Any?> = emptyMap()
    }

    private inner class Say(logProb: Float = -.5f, score: Double = 1.0) {
        val cards = mutableListOf<Card>()
        val model = Echo()
        @Volatile private var t = 0.0
        private val lp = logProb
        private val tokens = mutableListOf<String>()
        private val times = mutableListOf<Float>()
        private val live = AppendLive(ClauseMt(model) {}, object : AppendLive.Listener {
            override fun onCard(card: Card) { synchronized(cards) { if (card !in cards) cards += card } }
            override fun trace(event: String, fields: Map<String, Any?>) {}
        }, join = AppendLive.MEETING_JOIN, hold = AppendLive.JOIN_HOLD, now = { t }).also { it.hebrewScore = { score } }

        fun say(text: String): Say {
            for (w in text.split(" ")) {
                t += .4
                tokens += "▁$w"; times += t.toFloat()
                live.setClock(t)
                live.collect(tokens.toTypedArray(), times.toFloatArray(), 0.0, true, logProbs = FloatArray(tokens.size) { lp })
            }
            return this
        }

        fun end(): List<String> {
            live.finish("test", 5_000)
            live.shutdown()
            return synchronized(cards) { cards.map { it.hebrewText() } }
        }
    }

    @Test fun aMenuItemKeepsItsButton() {
        val said = Say().say("למזכירות הקישו 1 להזמנת רופא לביקור בית. אנא הקישו 6 לשעות הפעילות הקישו 7").end()
        assertEquals(listOf("למזכירות הקישו 1", "להזמנת רופא לביקור בית. אנא הקישו 6", "לשעות הפעילות הקישו 7"), said)
    }

    @Test fun aStarTakesItsDigit() {
        assertEquals(listOf("למשלוח תרופות הקישו כוכבית 3", "לשעות הפעילות הקישו 7"),
            Say().say("למשלוח תרופות הקישו כוכבית 3 לשעות הפעילות הקישו 7").end())
    }

    @Test fun outsideAMenuASentenceEndsItsCard() {
        assertEquals(listOf("אני בבית עכשיו.", "אנא חכה לי."), Say().say("אני בבית עכשיו. אנא חכה לי.").end())
    }

    @Test fun speechThatIsNotHebrewIsNotTranslated() {
        val s = Say(logProb = -1.5f, score = .3).say("דליה אבסלוז ברוטקי מזיקי.")
        s.end()
        assertEquals(NotHebrew.TEXT, s.cards.single().russianText())
        assertTrue(s.cards.single().settled)
        assertEquals(0, s.model.calls)
    }

    @Test fun aButtonIsHebrewHoweverItWasHeard() {
        val s = Say(logProb = -1.5f, score = .3).say("ללקוחות חדשים הקישו 4")
        s.end()
        assertFalse(s.cards.single().notHebrew)
    }
}
