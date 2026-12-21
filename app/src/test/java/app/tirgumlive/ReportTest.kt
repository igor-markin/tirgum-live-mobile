package app.tirgumlive

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU", application = android.app.Application::class)
class ReportTest {
    @Before fun texts() { Texts.context = ApplicationProvider.getApplicationContext() }

    private val report = Report("0.57.0 (167)", "16", "Google Pixel", "Точный", "✓ Полный", 125, listOf("שלום" to "Привет"), "мало", listOf("gemma: boom"))

    @Test fun theLetterSaysWhatTheScreenPromises() {
        val t = report.text("  Пропал звук ", withPhrases = true)
        assertTrue(t.startsWith("Пропал звук\n"))
        for (part in listOf("0.57.0 (167)", "Android: 16", "Google Pixel", "Точный", "✓ Полный", "2:05, фраз: 1", "мало", "Ошибки: 1", "· gemma: boom", "שלום\nПривет"))
            assertTrue(part, part in t)
    }

    @Test fun phrasesStayOutWhenNotTicked() {
        val t = report.text("", withPhrases = false)
        assertFalse("שלום" in t || "Привет" in t)
        assertTrue("фраз: 1" in t)
    }

    @Test fun theSoundIsAttachedOnlyWhenTicked() {
        val with = report.copy(sound = 11_000_000)
        assertFalse("Звук сеанса" in with.text("", true))
        assertTrue("Звук сеанса: приложен, 11,0 МБ" in with.text("", true, withSound = true))
        assertFalse(Report.mail("s", "t").hasExtra(Intent.EXTRA_STREAM))
        val i = Report.mail("s", "t", android.net.Uri.parse("content://x/1"), "audio/ogg", listOf("mail.app"))
        assertEquals("audio/ogg", i.type)
        assertTrue(i.hasExtra(Intent.EXTRA_STREAM) && i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test fun aLongTalkKeepsItsEnd() {
        val many = report.copy(phrases = (1..5000).map { "מילה $it" to "x".repeat(100) })
        val t = many.text("", true)
        assertTrue(t.length < Report.MAX_CHARS + 20_000)
        assertTrue("מילה 5000" in t)
        assertFalse("מילה 1\n" in t)
        assertTrue(Regex("последние \\d+ из 5000").containsMatchIn(t))
    }

    @Test fun onlyMailAppsAreAsked() {
        val i = Report.mail("s", "t")
        assertEquals(Intent.ACTION_SENDTO, i.action)
        assertEquals("mailto:igor.markin.se@gmail.com", i.dataString)
        assertNull(i.type)
        assertNull(i.selector)
        assertEquals("t", i.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun soundGoesToMailAppsOnly() {
        val uri = android.net.Uri.parse("content://x/1")
        assertThrows(android.content.ActivityNotFoundException::class.java) { Report.mail("s", "t", uri, "audio/ogg") }
        assertEquals("a.mail", Report.mail("s", "t", uri, "audio/ogg", listOf("a.mail")).`package`)
        val two = Report.mail("s", "t", uri, "audio/ogg", listOf("a.mail", "b.mail"))
        assertEquals(Intent.ACTION_CHOOSER, two.action)
        assertEquals(listOf("b.mail"), two.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)!!.map { (it as Intent).`package` })
    }
}
