package app.tirgumlive

import app.tirgumlive.live.AppendLive
import app.tirgumlive.live.Card
import app.tirgumlive.live.NotHebrew
import app.tirgumlive.live.Other
import app.tirgumlive.live.ClauseMt
import app.tirgumlive.live.MenuWords
import app.tirgumlive.live.RawModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class TinyEarTest {
    private fun word(text: String, end: Double) = """{"text":"$text","start":${end - .2},"end":$end}"""
    private fun event(type: String, words: String) = if (type == "commit") """{"type":"commit","words":[$words]}""" else """{"type":"partial","open":[$words],"tail":[]}"""

    private class Fake(val answers: ArrayDeque<String>, var last: String = "[]") {
        var opened = 0L
        val freed = mutableListOf<Long>()
        val ear = TinyEar({ ++opened }, { _, _ -> answers.removeFirstOrNull() ?: "[]" }, { last }, { freed += it })
    }

    @Test fun onlyWhatIsSaidForGoodIsAToken() {
        val f = Fake(ArrayDeque(listOf("[]", "[" + event("partial", word("שלום", .5)) + "]",
            "[" + event("commit", word("שלום,", .5) + "," + word("אולגה.", 1.0)) + "," + event("partial", word("מה", 1.4)) + "]")))
        val x = FloatArray(1600)
        assertFalse(f.ear.audio(x))
        assertTrue(f.ear.audio(x))
        assertEquals(0, f.ear.said().tokens.size)
        assertEquals(listOf("שלום"), f.ear.open.map { it.text })
        f.ear.audio(x)
        assertEquals(listOf(" שלום,", " אולגה."), f.ear.said().tokens.toList())
        assertEquals(listOf("מה"), f.ear.open.map { it.text })
    }

    /** A menu read without a pause: tinyasr gave «press 5» only with the full stop after the next items, up to 17 s late (28.12). */
    @Test fun aButtonDoesNotWaitForTheNextFullStop() {
        val item = word("מכבי", .5) + "," + word("טבעי,", 1.0) + "," + word("הקישו", 1.5) + "," + word("חמש,", 2.0)
        val next = word("לחברת", 2.6) + "," + word("נטלי.", 3.0)
        val f = Fake(ArrayDeque(List(20) { "[]" } + ("[" + event("partial", item) + "]") + List(9) { "[]" } +
            ("[" + event("partial", "$item,$next") + "]") + List(9) { "[]" } + ("[" + event("commit", "$item,$next") + "]")))
        val x = FloatArray(1600)
        repeat(26) { f.ear.audio(x) }
        assertEquals("not yet: it may be written anew", 0, f.ear.said().tokens.size)
        repeat(3) { f.ear.audio(x) }
        assertEquals(listOf(" מכבי", " טבעי,", " הקישו", " חמש,"), f.ear.said().tokens.toList())
        assertEquals(0, f.ear.open.size)
        repeat(5) { f.ear.audio(x) }
        assertEquals("what was given is not open again", listOf("לחברת", "נטלי."), f.ear.open.map { it.text })
        repeat(10) { f.ear.audio(x) }
        assertEquals("nor given twice", listOf(" מכבי", " טבעי,", " הקישו", " חמש,", " לחברת", " נטלי."), f.ear.said().tokens.toList())
    }

    @Test fun aFullStopAtTheVeryEndIsNotTrusted() {
        val f = Fake(ArrayDeque(listOf("[" + event("partial", word("ללא", .05) + "," + word("צורך.", .1)) + "]")))
        repeat(40) { f.ear.audio(FloatArray(1600)) }
        assertEquals(0, f.ear.said().tokens.size)
        repeat(25) { f.ear.audio(FloatArray(1600)) }
        assertEquals("but words do not wait for ever", listOf(" ללא", " צורך."), f.ear.said().tokens.toList())
    }

    @Test fun aPauseGivesTheRestAndANewSession() {
        val f = Fake(ArrayDeque(), "[" + event("commit", word("אני", .4) + "," + word("רוצה...", .9)) + "]")
        assertTrue(f.ear.flush())
        assertEquals("the dots say «not finished»", listOf(" אני", " רוצה"), f.ear.said().tokens.toList())
        assertEquals(0, f.ear.open.size)
        f.ear.restart()
        assertEquals(0, f.ear.said().tokens.size)
        f.ear.close()
        assertEquals(listOf(1L, 2L), f.freed)
    }

    /** The menu of a health fund as tinyasr wrote it on 28.12: «הקישו» right twice in 13. */
    @Test fun itsSpellingsOfPressAreUnderstood() {
        val said = listOf("אנא הקישוב כוכבית אחת." to '1', "אנא קישו אחת." to '1', "אנא הקישו 2." to '2', "אנא הקישו 8" to '8', "אנא קיש הוא שלוש," to '3',
            "הקיש ארבע," to '4', "אנא הקישואו כוכבית 3." to '3', "אנא קישוב חמש," to '5', "אנא קישוק שש" to '6', "אנא קישוק 7" to '7',
            "אנא קישוש 8" to '8', "אנא עקישו תשע." to '9', "אנא קישו אפס." to '0')
        val missed = said.filterNot { (he, _) -> MenuWords.button(("למוקד המידע $he").split(" ")) }.map { it.first }
        assertEquals(emptyList<String>(), missed)
        for ((he, key) in said) assertEquals(he, key, MenuWords.digit(MenuWords.fix("למוקד המידע $he").split(" ").last()))
    }

    /** A call, 28.12 16:43: the 7 and the 9 were not understood, so two items came as one card. */
    @Test fun aButtonWithoutItsPressAndOneGluedToIt() {
        assertEquals("לרכישת ביטוח חו״ל, אנא הקישו 7, לפעולות עצמאיות", MenuWords.fix("לרכישת ביטוח חו״ל, אנא שבע, לפעולות עצמאיות"))
        assertTrue(MenuWords.button("לרכישת ביטוח חו״ל, אנא שבע,".split(" ")))
        assertEquals("please five minutes", "אנא חמש דקות", MenuWords.fix("אנא חמש דקות"))
        assertEquals("לחזרה לתסריט קודם, אנא הקישו-9 לשמיעה חוזרת", MenuWords.fix("לחזרה לתסריט קודם, אנא הקישוטשה לשמיעה חוזרת"))
        assertTrue(MenuWords.button("לחזרה לתסריט קודם, אנא הקישוטשה".split(" ")))
        assertEquals("קישוטים יפים וקישורים", MenuWords.fix("קישוטים יפים וקישורים"))
        assertEquals("נא להקיש שנית, למוקד", MenuWords.fix("נא לעקישנית, למוקד"))
    }

    private fun live(cards: MutableList<Card>, clock: () -> Double) = AppendLive(ClauseMt(object : RawModel {
        override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String) = "Перевод."
        override fun lastCallInfo() = emptyMap<String, Any?>()
    }) {}, object : AppendLive.Listener {
        override fun onCard(card: Card) { if (card.settled && cards.none { it.id == card.id }) cards += card }
        override fun trace(event: String, fields: Map<String, Any?>) {}
    }, now = clock)

    private fun AppendLive.say(vararg words: String) = collect(Array(words.size) { " " + words[it] }, FloatArray(words.size) { 1f + it * .5f }, 0.0, true, final = true, reason = "end")

    private fun waitFor(what: () -> Boolean) { val end = System.nanoTime() + 5_000_000_000; while (!what() && System.nanoTime() < end) Thread.sleep(10) }

    @Test fun theSoundTellsWhatIsNotHebrew() {
        for (other in listOf(true, false)) {
            val cards = CopyOnWriteArrayList<Card>()
            val asked = CopyOnWriteArrayList<Pair<Double, Double>>()
            val a = live(cards) { 4.0 }
            a.foreign = { from, to -> asked += from to to; other }
            a.setClock(4.0)
            a.say("אני", "רוצה", "לדבר", "איתך")
            waitFor { cards.isNotEmpty() }
            a.shutdown()
            assertEquals(other, cards.single().notHebrew)
            assertEquals("asked once", 1, asked.size)
        }
    }

    @Test fun anotherLanguageIsHeardOnceMoreInItself() {
        for (said in listOf(Other("en", "Where are you?", "Где ты?"), null)) {
            val cards = CopyOnWriteArrayList<Card>()
            val a = live(cards) { 4.0 }
            a.foreign = { _, _ -> true }
            a.other = { _, _ -> said }
            a.setClock(4.0)
            a.say("אני", "רוצה", "לדבר", "איתך")
            waitFor { cards.isNotEmpty() }
            a.shutdown()
            assertEquals(said?.ru ?: NotHebrew.TEXT, cards.single().russianText())
            assertEquals(said, cards.single().other)
        }
    }

    @Test fun theWordsOfARecording() =
        assertEquals("Hello, there. Yes.", TinyAsr.words("""[{"text":"Hello,","start":0.1,"end":0.4},{"text":"there.","start":0.5,"end":0.8}]""" + "\n" + """[{"text":"Yes.","start":1.0,"end":1.2}]"""))
}
