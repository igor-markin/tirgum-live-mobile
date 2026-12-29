package app.tirgumlive.live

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

    /** The call of 22.12: 1 pressed at the end of «… press 1», half a second of quiet, and the next menu begins. */
    @Test fun aPressedButtonEndsItsPhrase() {
        val quiet = FloatArray(1600)
        fun voice() = tone(150.0, .1)
        val k = KeyCut()
        repeat(3) { assertFalse(k.step(quiet, false)) }
        repeat(10) { assertFalse(k.step(voice(), false)) }
        repeat(5) { assertFalse("no press, no cut", k.step(quiet, false)) }
        assertFalse(k.step(voice(), true))
        repeat(2) { assertFalse(k.step(quiet, false)) }
        assertTrue(k.step(quiet, false))
        k.reset()
        // pressed in the quiet: the menu that starts next is not torn at its first short pause
        assertFalse(k.step(quiet, true)); assertFalse(k.waits)
        repeat(5) { assertFalse(k.step(voice(), false)) }
        repeat(5) { assertFalse(k.step(quiet, false)) }
        // the press is forgotten after a while
        assertFalse(k.step(voice(), true))
        repeat(20) { assertFalse(k.step(voice(), false)) }
        repeat(5) { assertFalse(k.step(quiet, false)) }
    }

    @Test fun notHebrewNeedsBothFewWordsAndDoubt() {
        assertTrue(NotHebrew.judge("א ב ג ד", .5, -1.4))
        assertFalse("sure of it", NotHebrew.judge("א ב ג ד", .5, -.6))
        assertFalse("real words", NotHebrew.judge("א ב ג ד", 1.0, -1.2))
        assertFalse("too short", NotHebrew.judge("א ב", .0, -2.0))
    }

    @Test fun oneBadlyHeardPhraseAfterHebrewIsShown() {
        assertTrue(NotHebrew.judge("א ב ג ד", .75, -1.5))
        assertFalse(NotHebrew.judge("א ב ג ד", .75, -1.5, afterHebrew = true))
        assertTrue("nothing real in it", NotHebrew.judge("א ב ג ד", .2, -1.5, afterHebrew = true))
    }

    /** A quiet, far talk: the recognizer doubts words it wrote right, also after a phrase that was hidden. */
    @Test fun realWordsHeardFromAfarAreShown() {
        for (after in listOf(false, true)) {
            assertFalse(NotHebrew.judge("מחר נלך יחד לגן הגדול", 1.0, -1.9, after))
            assertTrue("hardly heard at all", NotHebrew.judge("מחר נלך יחד לגן הגדול", 1.0, -2.2, after))
        }
        assertTrue("one word is not real", NotHebrew.judge("מחר נלך יחד לגן הגדלון", .8, -1.9))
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

        /** Time goes on with nothing new from the recognizer. */
        fun wait(seconds: Double): Say {
            t += seconds
            live.setClock(t)
            live.tick()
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

    /** «At any time you may press the star» came as one card and what it is for as another (the National Insurance, 28.12). */
    @Test fun aButtonSaidBeforeItsSubjectDoesNotEndTheCard() {
        val star = "בכל עת ניתן להקיש כוכבית לחזרה לתפריט ראשי או אפס לתפריט קודם."
        assertEquals(listOf("לשעות קבלת קהל נא להקיש שלוש,", star), Say().say("לשעות קבלת קהל נא להקיש שלוש, $star").end())
        assertEquals("its subject first", listOf("לשירות בעברית ניתן להקיש 1", "לשעות הפעילות הקישו 7"),
            Say().say("לשירות בעברית ניתן להקיש 1 לשעות הפעילות הקישו 7").end())
    }

    private val menu = "למזכירות הקישו 1 "
    private val longItem = "לפעולות עצמאיות, ללא צורך בהמתנה לנציג בנושא פתיחת כרטיס, אישורי מחלה, חידוש מרשם קבוע, " +
        "סטטוס התחייבות, קבלת טפסים, עדכון פרטים, הזמנת תרופות, אנא הקישו 8"

    /** Over 9 s of speech with commas: it came as two cards, the button in the second. */
    @Test fun aLongMenuItemIsNotCutBeforeItsButton() {
        assertEquals(listOf(menu.trim(), longItem), Say().say(menu + longItem).end())
    }

    /** «אנא קישומש» (press five in one word) did not end its item: 5 and 6 came as one card (a call, 21.12). */
    @Test fun aGluedNumberEndsItsItem() {
        val five = "לחברות בקבוצה אסותא, מכבי דנט, מכבי טבעי או בית בלב, אנא קישומש,"
        val six = "ומעבר לחברת נטלי, לצורך הזמנת רופא לביקור בית, אנא קישור 6,"
        assertEquals(listOf(menu.trim(), five, six), Say().say("$menu$five $six").end())
    }

    private fun words(n: Int) = List(n) { "מילה" }.joinToString(" ")

    @Test fun aLongPhraseIsNotCutByTheClock() {
        assertEquals("10 s without a comma", listOf(words(25)), Say().say(words(25)).end())
        assertEquals("a comma at 6 s", listOf(words(14) + ", " + words(3)), Say().say(words(14) + ", " + words(3)).end())
    }

    @Test fun speechWithoutAPauseStillEndsItsCards() {
        assertEquals("a comma after 8 s", listOf(words(22) + ",", words(3)), Say().say(words(22) + ", " + words(3)).end())
        assertEquals("16 s without one", 2, Say().say(words(45)).end().size)
    }

    @Test fun aWordOrTwoGoOnInTheSameCard() {
        assertEquals(listOf("כן. אני מגיע מחר."), Say().say("כן. אני מגיע מחר.").end())
        assertEquals(listOf(menu.trim(), "חדש. להתפתחות הילד הקישו 3"), Say().say(menu + "חדש. להתפתחות הילד הקישו 3").end())
    }

    @Test fun aShortSentenceAloneEndsAfterAPause() {
        assertEquals(listOf("כן.", "אני מגיע מחר."), Say().say("כן.").wait(4.0).say("אני מגיע מחר.").end())
    }

    /** «…ומרשמים.» closed 1.5 s after its last word while «נאנה» (please) of its button was being written. */
    @Test fun aWordBeingWrittenHoldsTheCard() {
        assertEquals(listOf(menu.trim(), "למוקדי ייעוץ רפואי ומרשמים. נאנה הקיש ארבעה,"),
            Say().say(menu + "למוקדי ייעוץ רפואי ומרשמים. נאנה").wait(1.6).say("הקיש ארבעה,").end())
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
