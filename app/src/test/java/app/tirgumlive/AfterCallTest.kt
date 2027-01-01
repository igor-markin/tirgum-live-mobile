package app.tirgumlive

import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import app.tirgumlive.ui.SessionUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.sin

/** What the first real call showed: the end of a call, the start after an update, the numbers of the whole session. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU", application = App::class)
class AfterCallTest {
    /** Also in a run with -PspeakerCall: what the trial leaves out is looked at here. */
    @org.junit.Before fun allParts() { Parts.micCalls = false }
    @org.junit.After fun partsBack() { Parts.micCalls = BuildConfig.SPEAKER_CALL }

    private val app get() = ApplicationProvider.getApplicationContext<App>()

    @Before fun fresh() { Trace.clear() }
    @After fun end() { SessionStats.end(); SessionStats.begin(); SessionStats.end(); App.core.state.session = null; Trace.clear() }

    /** The audio mode is still a call's for half a second after the last one: the button must not offer to translate it. */
    @Test fun aCallThatJustEndedIsNoCall() {
        val s = Robolectric.buildService(CallWatch::class.java).create().get()
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 60_000)
        assertTrue(CallWatch.inCall(true))              // no word from Telecom, as in WhatsApp: the audio mode's
        s.onBind(Intent())
        assertFalse(CallWatch.inCall(true))             // Telecom has no call
        s.onUnbind(Intent())
        assertFalse(CallWatch.inCall(true))
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 5_000)
        assertTrue(CallWatch.inCall(true))
        assertFalse(CallWatch.inCall(false))
    }

    /** The voice is off at the start of every call, even when it was on in the last one or kept by an older version. */
    @Test fun everyCallBeginsWithoutTheVoice() {
        val core = App.core
        val prefs = app.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("speak_ru", true).commit()      // as an older version kept it
        core.refreshAll()
        assertFalse(core.state.speakRu)
        prefs.edit().remove("speak_ru").commit()
        core.setPref("speak_ru", "true")
        assertTrue(core.state.speakRu)
        assertFalse(prefs.contains("speak_ru"))
        core.callStarted()
        try {
            assertEquals("call", core.sessionKind)
            assertFalse(core.state.speakRu)
            core.setPref("speak_ru", "true")
            core.refreshAll()                       // the app comes to the front in the middle of the call
            assertTrue(core.state.speakRu)
        } finally { core.stopSession() }
    }

    @Test fun aStartRefusedInTheBackgroundIsNoError() {
        App.core.state.session = SessionUi("mic", "", 0L)
        fun start(e: RuntimeException) = CallService.update(object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent?): ComponentName? = throw e
        })
        start(ForegroundServiceStartNotAllowedException("startForegroundService() not allowed"))
        assertEquals(emptyList<String>(), Trace.errors())
        assertTrue(Trace.log(5).any { "call_service" in it })
        start(SecurityException("boom"))
        assertTrue("boom" in Trace.errors().single())
    }

    /** 1000 newer events push the voice, the filter and an error out of the last ones; the report still has them. */
    @Test fun theReportKeepsTheRareEventsOfALongSession() {
        SessionStats.begin()
        Trace.event("ru_voice_say", "id" to "1", "how" to "start")
        Trace.event("ru_voice_say", "id" to "1", "how" to "done")
        Trace.event("ru_voice_skip", "id" to 2, "waited_s" to 9)
        Trace.event("phone_thanks", "card" to 3, "dropped" to true)
        Trace.event("phone_thanks", "card" to 4, "dropped" to false)
        Trace.error("boom", IllegalStateException("x"))
        repeat(1000) { Trace.event("phone_append_words", "count" to it) }
        val log = Trace.log(80)
        assertEquals(85, log.size)
        assertEquals(listOf("ru_voice_say", "ru_voice_say", "ru_voice_skip", "phone_thanks", "phone_thanks"), log.take(5).map { it.split(' ')[1] })
        assertEquals(1, Trace.errors().size)
        val said = Diagnostics.session()
        assertTrue(said.toString(), "Озвучено фраз: 1, пропущено: 1, ошибок голоса: 0" in said)
        assertTrue("Фраз из одного «спасибо»: убрано 1, оставлено 1" in said)
        // a rare event among the last ones is there once
        Trace.event("ru_voice_say", "id" to "9", "how" to "stop")
        assertEquals(6, Trace.log(80).count { "ru_voice_say" in it || "ru_voice_skip" in it || "phone_thanks" in it })
        // and never without an end
        repeat(1000) { Trace.event("ru_voice_skip", "id" to it) }
        assertTrue(Trace.log(80).size <= 200)
    }

    private fun tone(amplitude: Double) = ShortArray(1600) { (amplitude * 32767 * sin(2 * PI * 200 * it / 16000)).toInt().toShort() }

    @Test fun theLoudnessOfBothSides() {
        SessionStats.begin()
        assertNull(SessionStats.sound(SessionStats.Side.HEARD))
        repeat(50) { SessionStats.sound(SessionStats.Side.HEARD, ShortArray(1600), 1600) }
        assertEquals(100, SessionStats.sound(SessionStats.Side.HEARD)!!.silence)
        assertTrue(Diagnostics.session().any { "✕ одна тишина" in it })
        repeat(45) { SessionStats.sound(SessionStats.Side.HEARD, tone(.1), 1600) }       // −23 dB
        repeat(5) { SessionStats.sound(SessionStats.Side.HEARD, tone(1.0), 1600) }       // −3 dB
        val s = SessionStats.sound(SessionStats.Side.HEARD)!!
        assertEquals(listOf(-23, -3, 50), listOf(s.usual, s.loud, s.silence))
        assertNull(SessionStats.sound(SessionStats.Side.OWN))                            // not taken: not in the report
        assertFalse(Diagnostics.session().any { "Твоя сторона" in it })
        SessionStats.end(); SessionStats.begin()
        assertNull(SessionStats.sound(SessionStats.Side.HEARD))
    }

    /** Two builds of one version are told apart by their commit. */
    @Test fun theReportNamesTheBuild() {
        val v = App.core.report().version
        assertTrue(v, Regex("\\d+\\.\\d+\\.\\d+(-speaker\\.\\d+)? \\(\\d+(, [0-9a-f]{7,})?\\)").matches(v))
        assertTrue(BuildConfig.COMMIT in v)
    }

    @Test fun theBusiestMomentOfTheProcessor() {
        SessionStats.begin()
        SessionStats.memory(500)
        for ((all, last) in listOf(80 to 80, 120 to 160, 90 to 30)) SessionStats.processor(all, last)
        assertTrue("Нагрузка: в среднем 90%, до 160% одного ядра" in Diagnostics.session())
    }
}
