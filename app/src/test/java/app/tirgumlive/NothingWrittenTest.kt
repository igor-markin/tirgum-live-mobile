package app.tirgumlive

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

/** What a new install writes about talks: nothing, until the user turns something on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NothingWrittenTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val talk = History.Session("20261221-100000", "mic", 0L, 5_000L).apply { lines += History.Line(1, "mic", 1.0, "שלום", "Здравствуйте", true) }

    @Test fun aTalkIsHeldInMemory() {
        val dir = File(context.filesDir, "history")
        val h = History(dir)
        h.hold(talk)
        assertEquals(talk, h.get(talk.id))
        assertFalse(dir.exists())
        h.save(talk)
        assertEquals(listOf("${talk.id}.json"), dir.list()!!.toList())
        assertEquals(1, h.all().size)
        assertEquals("Здравствуйте", History(dir).get(talk.id)!!.summary)
    }

    @Test fun theJournalHasNoWords() {
        // Hebrew, a Latin-letter translation, a dictated number, a list: none of it may stay
        assertEquals(mapOf("he" to "(4 chars)", "ru" to "(5 chars)", "out" to "(10 chars)", "issues" to listOf("(6 chars)"), "ms" to 12, "why" to "clause"),
            Trace.words(mapOf("he" to "שלום", "ru" to "Hello", "out" to "0501234567", "issues" to listOf("Привет"), "ms" to 12, "why" to "clause")))
    }

    @Test fun theJournalIsAFileOnlyWhenOn() {
        Trace.init(context)
        Trace.writing = false
        Trace.clear()
        Trace.error("test", IllegalStateException("boom"))
        assertTrue(Trace.dir.list().orEmpty().isEmpty())
        assertTrue(Trace.errors().single { " test: " in it }.lines()[0].endsWith("java.lang.IllegalStateException: boom"))
        Trace.writing = true
        assertTrue(Trace.file!!.readText().contains("boom"))
        Trace.writing = false
        Trace.event("after")
        assertFalse(Trace.file!!.readText().contains("after"))
        Trace.clear()
    }

    /** The whole app, as installed: no switch is on, no folder of talks, no notification waiting for calls. */
    @Test @Config(application = App::class) fun aNewInstallKeepsNothing() {
        val app = ApplicationProvider.getApplicationContext<App>()
        assertEquals("fast", App.core.state.phoneMode)
        assertFalse(App.core.state.keepTalks || App.core.state.journal || Trace.writing)
        assertFalse(File(app.filesDir, "history").exists())
        assertNull(Shadows.shadowOf(app).nextStartedService)
    }
}
