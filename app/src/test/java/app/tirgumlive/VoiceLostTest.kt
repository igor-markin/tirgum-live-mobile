package app.tirgumlive

import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowTextToSpeech

/** The phone's voice refuses a phrase: it is started anew once, then it is off and says so, never silent for ever. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, shadows = [VoiceLostTest.Engine::class])
class VoiceLostTest {
    @Implements(TextToSpeech::class)
    class Engine : ShadowTextToSpeech() {
        @Implementation public override fun speak(text: CharSequence?, mode: Int, params: Bundle?, id: String?): Int {
            if (refuses > 0) { refuses--; return TextToSpeech.ERROR }
            said += text.toString()
            return TextToSpeech.SUCCESS
        }
    }
    companion object { var refuses = 0; val said = mutableListOf<String>() }

    private var lost = 0
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun engine() = ShadowTextToSpeech.getLastTextToSpeechInstance()
    private fun comesUp() { idle(); shadowOf(engine()).onInitListener.onInit(TextToSpeech.SUCCESS); idle() }
    private val voice = RuVoice(RuntimeEnvironment.getApplication()).apply { lost = { this@VoiceLostTest.lost++ } }

    @After fun end() { refuses = 0; said.clear(); voice.close() }

    @Test fun startedAnewTheVoiceReadsThePhrase() {
        voice.start(); comesUp()
        val first = engine()
        refuses = 1
        voice.say(1, "Первая", null, inCall = false)
        voice.say(2, "Вторая", null, inCall = false)
        assertEquals(emptyList<String>(), said)
        comesUp()
        assertNotSame(first, engine())
        assertEquals("nothing is lost, in order", listOf("Первая", "Вторая"), said)
        assertEquals(0, lost)
    }

    @Test fun refusedAgainItIsOffAndSaysSo() {
        voice.start(); comesUp()
        refuses = 100
        voice.say(1, "Первая", null, inCall = false)
        comesUp()
        assertEquals(1, lost)
        // the next session tries again
        refuses = 0
        voice.reset()
        voice.say(1, "Первая", null, inCall = false)
        assertEquals(listOf("Первая"), said)
    }
}
