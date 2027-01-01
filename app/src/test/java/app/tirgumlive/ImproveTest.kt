package app.tirgumlive

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.tirgumlive.live.NotHebrew
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** «Улучшить»: a saved talk gets the second translation, can be stopped and gone on with, and gives way to a session. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU", application = App::class)
class ImproveTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val core get() = App.core
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun until(ok: () -> Boolean): Boolean { val end = System.currentTimeMillis() + 10_000; while (!ok() && System.currentTimeMillis() < end) { Thread.sleep(10); idle() }; return ok() }

    /** The pass's thread has ended and the main thread has heard of it. */
    private fun over() = until { Thread.getAllStackTraces().keys.none { it.name == "improve" } }.also { idle() }

    private open class Fake(val answer: (String) -> String?) : ImproveModel {
        val asked = CopyOnWriteArrayList<String>()
        @Volatile var cancelled = 0
        override fun load() = true
        override fun translate(prompt: String, maxTokens: Int): String? { asked += prompt; return answer(prompt) }
        override fun cancel() { cancelled++ }
    }

    private fun talk(vararg more: History.Line) = History.Session("20270101-200000", "mic", 1_000L, 61_000L).apply {
        lines += History.Line(1, "mic", 1.0, "אני רוצה לקבוע תור לרופא", "Я хочу назначить очередь", true)
        lines += History.Line(2, "mic", 5.0, "הרופא יקבל אתכם מחר בבוקר", "Врач получит вас", true)
        lines += more
    }
    private val real by lazy { core.improveModel }

    @Before fun ready() { real; core.state.exactReady = true; core.state.exactRam = true }
    @After fun end() {
        core.stopImprove(); core.stopSession(); idle()
        core.improveModel = real; core.state.improving = null; ListenInput.replay = null
        core.deleteCall("20270101-200000"); idle()
    }

    @Test fun everyPhraseGetsTheModelsTextAndTheFirstOneStays() {
        val s = talk()
        val out = mutableListOf<Pair<Int, String>>()
        val why = Improve.run(Improve.left(s), Fake { if ("מחר" in it) "Врач примет вас завтра утром" else "Я хочу записаться к врачу" }, { _, ru -> ru }, { null }) { l, ru -> out += l.id to ru }
        assertNull(why)
        assertEquals(listOf(1 to "Я хочу записаться к врачу", 2 to "Врач примет вас завтра утром"), out)
    }

    /** An answer that is turned down counts as done: the phrase keeps its text and is not asked about for ever. */
    @Test fun aBadAnswerKeepsTheFirstTranslation() {
        val out = mutableListOf<String>()
        assertNull(Improve.run(Improve.left(talk()), Fake { "הרופא" }, { _, ru -> ru }, { null }) { _, ru -> out += ru })
        assertEquals(listOf("Я хочу назначить очередь", "Врач получит вас"), out)
    }

    @Test fun aBrokenModelIsNotAskedForEver() {
        val s = talk(*Array(20) { History.Line(10 + it, "mic", 9.0 + it, "אני רוצה לקבוע תור לרופא", "Я хочу назначить очередь", true) })
        val model = Fake { error("broken") }
        assertEquals(ImproveStop.FAILED, Improve.run(Improve.left(s), model, { _, ru -> ru }, { null }) { _, _ -> })
        assertEquals(3, model.asked.size)
    }

    /** Only Hebrew speech with a translation: not another language, my own words, a dictated number, noise. */
    @Test fun whatIsNotImproved() {
        val s = talk(History.Line(3, "mic", 9.0, "", "Вот и всё.", true, "ru", "Вот и всё."),
            History.Line(4, "me", 9.5, "אני רוצה לקבוע תור", "Я хочу записаться", true),
            History.Line(5, "mic", 10.0, "וזדרסטוויטה קאק דלא", NotHebrew.TEXT, true))
        assertEquals(listOf(1, 2), Improve.lines(s).map { it.id })
        s.target = "en"
        assertEquals(0, Improve.lines(s).size)
    }

    @Test fun aKeptTalkIsImprovedOnTheScreenAndOnTheDisk() {
        val s = talk(); core.history.save(s); core.state.history.add(0, s)
        core.improveModel = Fake { if ("מחר" in it) "Врач примет вас завтра утром" else "Я хочу записаться к врачу" }
        core.improve(s.id)
        assertEquals(true, core.state.improving?.running)
        assertTrue(until { core.state.improving == null })
        assertTrue(s.secondDone)
        assertEquals("Я хочу записаться к врачу", CallText.translation(s, s.lines[0]))
        assertEquals("Я хочу назначить очередь", s.lines[0].ru)
        val file = File(app.filesDir, "history/${s.id}.json")
        assertTrue(until { "записаться" in file.readText() })
        assertEquals(Improve.MODEL, History.Session.fromJson(org.json.JSONObject(file.readText())).second)
    }

    /** A talk that the user does not keep gets no file by being improved. */
    @Test fun aTalkInMemoryStaysInMemory() {
        val s = talk(); core.history.hold(s); core.state.history.add(0, s)
        core.improveModel = Fake { "Я хочу записаться к врачу завтра" }
        core.improve(s.id)
        assertTrue(until { core.state.improving == null })
        Thread.sleep(200)
        assertFalse(File(app.filesDir, "history/${s.id}.json").exists())
    }

    /** Stopped in the middle of the second phrase: the first stays, «Продолжить» asks about the second alone. */
    @Test fun itStopsAndGoesOn() {
        val s = talk(); core.history.hold(s); core.state.history.add(0, s)
        val busy = CountDownLatch(1); val go = CountDownLatch(1)
        core.improveModel = Fake { if ("מחר" in it) { busy.countDown(); go.await(10, TimeUnit.SECONDS); "Врач" } else "Я хочу записаться к врачу" }
        core.improve(s.id)
        assertTrue(busy.await(10, TimeUnit.SECONDS)); idle()
        core.stopImprove()
        assertEquals(ImproveStop.USER, core.state.improving?.stop)
        go.countDown()
        assertTrue(over())
        assertEquals(listOf("Я хочу записаться к врачу", ""), s.lines.map { it.ru2 })
        assertFalse(s.secondDone)
        val second = Fake { "Врач примет вас завтра утром" }
        core.improveModel = second
        core.improve(s.id)
        assertTrue(until { s.secondDone })
        assertEquals(1, second.asked.size)
    }

    /** A new talk needs the phone: «Улучшить» gives way at once. */
    @Test fun aSessionStopsIt() {
        val s = talk(); core.history.hold(s); core.state.history.add(0, s)
        val busy = CountDownLatch(1); val go = CountDownLatch(1)
        val model = Fake { busy.countDown(); go.await(10, TimeUnit.SECONDS); null }
        core.improveModel = model
        core.improve(s.id)
        assertTrue(busy.await(10, TimeUnit.SECONDS))
        ListenInput.replay = { object : AudioInput {
            override val label = "fake"; override val silenced = false
            override fun read(out: ShortArray): Int { Thread.sleep(20); return out.size }
            override fun close() {}
        } }
        core.state.micAllowed = true
        core.startMic(); idle()
        assertEquals("mic", core.state.session?.kind)
        assertEquals(ImproveStop.USER, core.state.improving?.stop)
        assertEquals(1, model.cancelled)
        core.improve(s.id)                                   // and it does not begin during one
        assertEquals(false, core.state.improving?.running)
        go.countDown()
    }

    @Test fun aDeletedTalkDoesNotComeBack() {
        val s = talk(); core.history.save(s); core.state.history.add(0, s)
        val busy = CountDownLatch(1); val go = CountDownLatch(1)
        core.improveModel = Fake { busy.countDown(); go.await(10, TimeUnit.SECONDS); "Я хочу записаться к врачу" }
        core.improve(s.id)
        assertTrue(busy.await(10, TimeUnit.SECONDS))
        core.deleteCall(s.id)
        go.countDown()
        assertTrue(over())
        Thread.sleep(200)
        assertFalse(File(app.filesDir, "history/${s.id}.json").exists())
        assertNull(core.history.get(s.id))
        assertNull(core.state.improving)
    }
}
