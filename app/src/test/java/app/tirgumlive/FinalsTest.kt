package app.tirgumlive

import app.tirgumlive.live.FinalText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** «Точный»: which answers of the model replace the draft, and that a slow or broken model loses no phrase. */
class FinalsTest {
    private val he = "אני צריך לקבוע תור לרופא מחר"
    private val draft = "Мне нужно назначить встречу к врачу завтра"
    private fun take(answer: String?, he: String = this.he, draft: String = this.draft) = FinalText.take(he, he, draft, answer)

    @Test fun aGoodAnswerReplacesTheDraft() {
        val t = take("Мне нужно записаться к врачу на завтра.\nПояснение: запись")
        assertEquals("Мне нужно записаться к врачу на завтра", t.ru)      // the first line, no full stop of its own
        assertEquals("", t.why)
    }

    @Test fun aBadAnswerKeepsTheDraft() {
        for ((answer, why) in listOf(null to "empty", "  " to "empty", "Мне нужен תור к врачу завтра" to "hebrew",
            "Мне нужно записаться к врачу на завтра в 15:30" to "numbers", "Да" to "length",
            List(30) { "слово" }.joinToString(" ") to "length")) {
            val t = take(answer)
            assertEquals(why, t.why)
            assertEquals(draft, t.ru)
        }
    }

    @Test fun aNumberSaidOnceIsNotRepeated() {
        assertEquals("numbers", take("Нажмите 8 для центра развития — 8", "הקישו 8 למוקד התפתחות הילד", "Нажмите 8 для центра развития ребёнка").why)
        assertEquals("", take("Нажмите 8 для центра развития ребёнка", "הקישו 8 למוקד התפתחות הילד", "Нажмите 8, центр развития").why)
    }

    @Test fun thePromptNamesTheTerms() {
        assertTrue(FinalText.prompt("שלום", emptyList()).startsWith("Translate the following text into Russian."))
        assertTrue(FinalText.prompt("שלום", listOf("חיפה" to "Хайфа")).startsWith("Reference the following translations:\nחיפה translates to Хайфа\n\nTranslate"))
    }

    private class Model(val answer: () -> String?) : PhraseModel {
        @Volatile var cancels = 0
        override fun translate(prompt: String, maxTokens: Int) = answer()
        override fun cancel() { cancels++ }
    }

    private fun run(model: PhraseModel, wait: Long = 5000, use: (Finals) -> Unit): List<Pair<Int, String>> {
        val got = LinkedBlockingQueue<Pair<Int, String>>()
        val f = Finals(model, wait) { id, ru -> got += id to ru }
        use(f)
        val out = generateSequence { got.poll(700, TimeUnit.MILLISECONDS) }.toList()
        f.close()
        return out
    }

    @Test fun eachPhraseGetsItsTextOnce() {
        val good = "Мне нужно записаться к врачу на завтра"
        assertEquals(listOf(1 to good, 2 to good), run(Model { good }) { it.submit(1, he, draft); it.submit(2, he, draft) })
    }

    @Test fun aSlowModelIsStoppedAndThePhraseKeepsItsDraft() {
        val hold = CountDownLatch(1)
        val m = Model { hold.await(3, TimeUnit.SECONDS); "Мне нужно записаться к врачу на завтра" }
        val got = run(m, wait = 100) { it.submit(1, he, draft); it.submit(2, he, draft) }
        hold.countDown()
        assertEquals(listOf(1 to draft, 2 to draft), got)
        assertTrue(m.cancels >= 1)
    }

    @Test fun aFastTalkBuildsNoQueue() {
        val hold = CountDownLatch(1)
        val good = "Мне нужно записаться к врачу на завтра"
        val got = run(Model { hold.await(3, TimeUnit.SECONDS); good }) { f ->
            f.submit(1, he, draft); Thread.sleep(100)          // in work
            for (i in 2..5) f.submit(i, he, draft)
            hold.countDown()
        }
        assertEquals(listOf(2 to draft, 3 to draft, 4 to draft), got.take(3))
        assertEquals(setOf(1 to good, 5 to good), got.drop(3).toSet())
    }

    @Test fun backToFastLeavesNothingWaiting() {
        val hold = CountDownLatch(1)
        val m = Model { hold.await(3, TimeUnit.SECONDS); "Мне нужно записаться к врачу на завтра" }
        val got = run(m) { it.submit(1, he, draft); Thread.sleep(100); it.submit(2, he, draft); it.giveUp() }
        hold.countDown()
        assertEquals(setOf(1 to draft, 2 to draft), got.toSet())
        assertTrue(m.cancels >= 1)
    }

    @Test fun aBrokenModelAndADictatedNumberKeepTheDraft() {
        assertEquals(listOf(1 to draft), run(Model { throw IllegalStateException("no memory") }) { it.submit(1, he, draft) })
        val m = Model { throw AssertionError("not asked") }
        assertEquals(listOf(1 to "0 5 4 1"), run(m) { it.submit(1, "אפס חמש ארבע אחת שתיים שלוש", "0 5 4 1") })
    }

    @Test fun nothingComesAfterClose() {
        val got = LinkedBlockingQueue<Int>()
        val f = Finals(Model { Thread.sleep(200); "Мне нужно записаться к врачу на завтра" }) { id, _ -> got += id }
        f.submit(1, he, draft); Thread.sleep(50); f.close()
        assertEquals(null, got.poll(500, TimeUnit.MILLISECONDS))
    }
}
