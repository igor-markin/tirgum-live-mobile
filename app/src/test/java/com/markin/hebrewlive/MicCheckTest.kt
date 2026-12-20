package com.markin.hebrewlive

import com.markin.hebrewlive.MicCheck.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** «Проверить микрофоны» (0.56.0): where a microphone is, its level, one channel of several, the saved way to it. */
class MicCheckTest {
    @Test fun placeByNameThenByCoordinates() {
        assertEquals(Place.BACK, MicCheck.place("back", "", null, null))
        assertEquals(Place.BOTTOM, MicCheck.place("bottom", "builtin_mic_1", .15f, null))      // Android's word before its numbers
        assertEquals(Place.TOP, MicCheck.place("", "front mic", null, null))
        assertEquals(Place.BOTTOM, MicCheck.place("", "mic0", .001f, 0f))
        assertEquals(Place.TOP, MicCheck.place("", "mic1", .16f, 0f))
        assertEquals(Place.BACK, MicCheck.place("", "mic2", .14f, -1f))
        assertEquals(Place.UNKNOWN, MicCheck.place("", "mic3", null, null))
        assertEquals(Place.UNKNOWN, MicCheck.place("", "mic3", .07f, 1f))
    }

    @Test fun speechOverTheBackground() {
        // 5 s: a quiet tone with a 20 dB louder second in every two
        val x = ShortArray(16000 * 5) { i -> ((if (i / 16000 % 2 == 0) 3000 else 300) * sin(2 * PI * 200 * i / 16000)).toInt().toShort() }
        fun db(x: ShortArray) = x.toList().chunked(1600).map { MicCheck.loud(it.toShortArray()) }
        val l = MicCheck.level(db(x))!!
        assertEquals(20.0, l.over, .3); assertEquals(-23.8, l.speech, .3)
        assertNull(MicCheck.level(db(ShortArray(1600 * 9))))
        assertEquals(0.0, MicCheck.level(db(ShortArray(16000)))!!.over, 1e-9)
    }

    @Test fun oneChannel() {
        // two channels, three frames make one sample
        assertEquals(listOf<Short>(2, 5), MicCheck.down(shortArrayOf(1, 10, 2, 20, 3, 30, 4, 40, 5, 50, 6, 60), 2, 0, 3).toList())
        assertEquals(listOf<Short>(20, 50), MicCheck.down(shortArrayOf(1, 10, 2, 20, 3, 30, 4, 40, 5, 50, 6, 60), 2, 1, 3).toList())
    }

    @Test fun quietIsPlayedLouder() {
        assertEquals(1f, MicCheck.boost(ShortArray(10)), 0f)
        assertEquals(1f, MicCheck.boost(shortArrayOf(32767)), 0f)
        assertEquals(9f, MicCheck.boost(shortArrayOf(0, -3277)), .01f)
    }

    @Test fun fileNameAndHeader() {
        val at = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).parse("2026-12-20 19:05:12")!!
        assertEquals("mic23_back_raw_2026-12-20_19-05-12.wav", MicCheck.name(MicCheck.Mic(23, Place.BACK, ""), MicCheck.Mode.RAW, at))
        val h = java.nio.ByteBuffer.wrap(MicCheck.header(32000)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(44, h.capacity()); assertEquals(32036, h.getInt(4)); assertEquals(1, h.getShort(22).toInt())
        assertEquals(16000, h.getInt(24)); assertEquals(32000, h.getInt(28)); assertEquals(16, h.getShort(34).toInt()); assertEquals(32000, h.getInt(40))
    }

    @Test fun channelsOfTheirOwn() {
        // four channels, two frames: a sound, silence, a copy of the first, another sound
        assertEquals(listOf(0, 3), MicCheck.own(shortArrayOf(5, 0, 5, 1, 6, 0, 6, 0), 4))
        assertEquals(emptyList<Int>(), MicCheck.own(ShortArray(6), 3))
        val h = java.nio.ByteBuffer.wrap(MicCheck.header(6, 48000, 3)).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(3, h.getShort(22).toInt()); assertEquals(288000, h.getInt(28)); assertEquals(6, h.getShort(32).toInt())
    }

    @Test fun savedWay() {
        for (w in listOf(MicWay("back"), MicWay(""))) assertEquals(w, MicWay.read(w.save()))
        for (s in listOf(null, "", "ch:1/3", "other")) assertNull(MicWay.read(s))
        assertEquals(Listen.USUAL, Listen.of(null)); assertEquals(Listen.AWAY, Listen.of("away"))
    }
}
