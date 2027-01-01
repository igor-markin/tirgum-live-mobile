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
    /** Also in a run with -PspeakerCall: what the trial leaves out is looked at here. */
    @org.junit.Before fun allParts() { Parts.micCalls = false }
    @org.junit.After fun partsBack() { Parts.micCalls = BuildConfig.SPEAKER_CALL }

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
        assertEquals(null, with.soundMinutes)
        assertTrue("Звук сеанса: приложен, 11,0 МБ" in with.text("", true, withSound = true))
        assertFalse(Report.mail("s", "t", mailApps = listOf("a.mail")).hasExtra(Intent.EXTRA_STREAM))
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

    /** A long talk: a letter takes only its end, and says so. */
    @Test fun aLongSoundIsCutToItsEnd() {
        val long = report.copy(seconds = 7200, sound = 40_000_000)
        assertEquals(51L, long.soundMinutes)
        assertTrue("Звук сеанса: приложены последние 51 мин, 18,0 МБ" in long.text("", withSound = true))
    }

    /** The three ticks: each adds its own thing and nothing else; with none, nothing said, no voice and no name leaves the phone. */
    @Test fun eachTickAddsOnlyItsOwn() {
        val full = report.copy(phrases = listOf("סוד גדול" to "Большая тайна"), sound = 2_000_000, contact = "Анна 050-1234567")
        fun has(t: String) = listOf("סוד" in t, "тайна" in t, "Звук сеанса" in t, "Анна" in t || "1234567" in t)
        assertEquals(listOf(false, false, false, false), has(full.text("")))
        assertEquals(listOf(true, true, false, false), has(full.text("", withPhrases = true)))
        assertEquals(listOf(false, false, true, false), has(full.text("", withSound = true)))
        assertEquals(listOf(false, false, false, true), has(full.text("", withContact = true)))
    }

    /** What the owner's build writes in full, and errors that quote a phrase or a number, come out of the journal without words. */
    @Test @Config(application = App::class) fun theJournalInTheLetterHasNoWords() {
        Trace.clear()
        Trace.event("phone_append_words", "he" to "סוד גדול", "count" to 2, "lags" to listOf(.5, .7), "nested" to mapOf("ru" to "Тайна"))
        Trace.event("dtmf", "digit" to "5", "how" to "tone")
        Trace.event("pack_download", "pack" to "FULL", "ok" to true)
        Trace.event("prefs", "changed" to "mac_url", "to" to "wss://secret.example:1/ws")
        Trace.error("mt", IllegalStateException("bad text «Большая тайна» סוד גדול +972 50-123-4567 at https://a.example/x"))
        val r = App.core.report()
        val t = r.text("")
        for (secret in listOf("סוד", "тайна", "Тайна", "4567", "secret", "a.example")) assertFalse(secret, secret in t)
        assertTrue(r.log.any { it.endsWith(" pack_download pack=FULL ok=true") })
        assertTrue(r.log.any { "phone_append_words" in it && "count=2" in it && "lags=[0.5,0.7]" in it && "he=(8)" in it })
        assertTrue("the stack", Regex("mt: java.lang.IllegalStateException: bad text.*\\n {3}at app.tirgumlive.ReportTest").containsMatchIn(t))
        Trace.clear()
    }

    @Test @Config(application = App::class) fun theLetterHasThePhoneAndTheSession() {
        SessionStats.begin()
        SessionStats.event("append_words", mapOf("lags" to listOf(.4, .6, 1.2)))
        SessionStats.event("mt", mapOf("ms" to 40.0))
        SessionStats.time(SessionStats.Stage.FINAL, 1300.0)
        SessionStats.event("final_mt", mapOf("ms" to 4400L))
        SessionStats.memory(3300); SessionStats.frame(27); SessionStats.frame(140); SessionStats.queue(2)
        SessionStats.end()
        SessionStats.frame(900)                                              // after the session: not its frame
        val t = App.core.report().text("")
        for (part in listOf("Приложение: ", "Процессор: ", "Свободно на телефоне: ", "Батарея: ", "На телефоне: ничего", "Запись звука: выключено", "Звук звонка: ",
            "Слово в точном тексте: половина до 600 мс, девять из десяти до 1200 мс (замеров: 3)", "Готовый текст после фразы: половина до 1300 мс",
            "«Точный»: половина до 4400 мс", "Самый долгий кадр: 140 мс, рывков больше 100 мс: 1", "Память: до 3300 МБ", "до 2", "Режим: Быстрый"))
            assertTrue(part + "\n" + t, part in t)
    }

    @Test fun withoutAMailAppAnyAppIsOffered() {
        val i = Report.share("s", "t")
        assertEquals(Intent.ACTION_CHOOSER, i.action)
        assertEquals("t", i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals(Intent.ACTION_CHOOSER, Report.mail("s", "t", mailApps = listOf("a.mail", "b.mail")).action)
    }

    @Test fun onlyMailAppsAreAsked() {
        val i = Report.mail("s", "t", mailApps = listOf("a.mail"))
        assertEquals("a.mail", i.`package`)
        assertEquals("text/plain", i.type)
        assertNull(i.selector)
        assertArrayEquals(arrayOf("igor.markin.se@gmail.com"), i.getStringArrayExtra(Intent.EXTRA_EMAIL))
        assertEquals("s", i.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("t", i.getStringExtra(Intent.EXTRA_TEXT))
        assertThrows(android.content.ActivityNotFoundException::class.java) { Report.mail("s", "t", mailApps = emptyList()) }
    }

    @Test fun soundGoesToMailAppsOnly() {
        val uri = android.net.Uri.parse("content://x/1")
        assertThrows(android.content.ActivityNotFoundException::class.java) { Report.mail("s", "t", uri, "audio/ogg", emptyList()) }
        assertEquals("a.mail", Report.mail("s", "t", uri, "audio/ogg", listOf("a.mail")).`package`)
        val two = Report.mail("s", "t", uri, "audio/ogg", listOf("a.mail", "b.mail"))
        assertEquals(Intent.ACTION_CHOOSER, two.action)
        assertEquals(listOf("b.mail"), two.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)!!.map { (it as Intent).`package` })
    }
}
