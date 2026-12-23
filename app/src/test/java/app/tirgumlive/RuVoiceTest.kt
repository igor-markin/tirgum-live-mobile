package app.tirgumlive

import android.media.AudioAttributes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RuVoiceTest {
    @Test fun spokenDropsTheOtherLanguageMark() {
        assertEquals("Для обслуживания нажмите три", RuVoice.spoken("[другой язык] Для обслуживания нажмите три"))
        assertNull(RuVoice.spoken("[другой язык]"))
        assertNull(RuVoice.spoken("…"))
        assertEquals("Нажмите 1.", RuVoice.spoken("Нажмите 1."))
    }

    @Test fun inACallTheVoiceGoesWhereTheCallIsHeard() {
        assertEquals(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY, RuVoice.attributes(true).usage)
        assertEquals(AudioAttributes.USAGE_MEDIA, RuVoice.attributes(false).usage)
    }

    private val google = listOf("ru-RU-language", "ru-ru-x-dfc-local", "ru-ru-x-ruc-local", "ru-ru-x-rud-local", "ru-ru-x-star02-local", "ru-ru-x-star05-local", "ru-ru-x-star16-local")

    /** 23.12: the last voice of the list, a woman's, read a man. */
    @Test fun aManIsReadByAVoiceMeasuredToBeAMans() {
        val known = mapOf("ru-ru-x-star02-local" to "f", "ru-ru-x-star05-local" to "f", "ru-ru-x-rud-local" to "m", "ru-ru-x-star16-local" to "f")
        assertEquals("ru-ru-x-rud-local", RuVoice.pick(google, "m") { known[it] })
        assertEquals("ru-ru-x-star02-local", RuVoice.pick(google, "f") { known[it] })
        assertEquals("the likeliest while nothing is measured", "ru-ru-x-star05-local", RuVoice.pick(google, "m") { null })
        assertEquals("one voice is better than none", "x", RuVoice.pick(listOf("x"), "m") { "f" })
        assertNull(RuVoice.pick(emptyList(), "m") { null })
    }

    @Test fun thePitchOfASpokenFile() {
        fun wav(hz: Int, rate: Int = 24000): ByteArray {
            val n = rate * 2
            val b = java.nio.ByteBuffer.allocate(44 + 2 * n).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            b.put("RIFF".toByteArray()).putInt(36 + 2 * n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            b.put("data".toByteArray()).putInt(2 * n)
            for (i in 0 until n) b.putShort((8000 * Math.sin(2 * Math.PI * hz * i / rate)).toInt().toShort())
            return b.array()
        }
        val pitch = app.tirgumlive.live.VoicePitch
        assertEquals("m", pitch.gender(pitch.hz(RuVoice.wav16k(wav(110)))))
        assertEquals("f", pitch.gender(pitch.hz(RuVoice.wav16k(wav(210)))))
        assertEquals(0, RuVoice.wav16k(ByteArray(50)).size)
    }

    @Test fun theVoiceStopsWhenTheCallEnds() {
        assertEquals(true, RuVoice.inCall(android.media.AudioManager.MODE_IN_CALL))
        assertEquals(true, RuVoice.inCall(android.media.AudioManager.MODE_IN_COMMUNICATION))
        assertEquals(false, RuVoice.inCall(android.media.AudioManager.MODE_NORMAL))
        assertEquals(false, RuVoice.inCall(android.media.AudioManager.MODE_RINGTONE))
    }

    @Test fun aPhraseThatWaitedIsReadFasterOrSkipped() {
        assertEquals(false to 1.5f, RuVoice.plan(1.0, 3, 1.5f))
        assertEquals(false to 1.5f * RuVoice.CATCH_UP, RuVoice.plan(5.0, 0, 1.5f))
        assertEquals(false to RuVoice.MAX_RATE, RuVoice.plan(5.0, 2, 2.0f))
        assertEquals(true to 1.5f, RuVoice.plan(11.0, 1, 1.5f))
        // the newest phrase is read however long it waited
        assertEquals(false, RuVoice.plan(30.0, 0, 1.5f).first)
    }
}
