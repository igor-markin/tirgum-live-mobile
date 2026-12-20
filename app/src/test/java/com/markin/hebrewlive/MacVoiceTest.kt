package com.markin.hebrewlive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacVoiceTest {
    @Test fun readsFasterTheLongerAPhraseWaited() {
        assertEquals(false to 1f, MacVoice.plan(0.0, 0))
        assertEquals(1.15f, MacVoice.plan(0.5, 1).second, 0.001f)
        assertEquals(MacVoice.MAX_RATE, MacVoice.plan(1.0, 3).second, 0.001f)
    }

    @Test fun neverFasterThanTheLimit() {
        assertEquals(1.3f, MacVoice.MAX_RATE, 0f)
        assertEquals(false, MacVoice.plan(60.0, 0).first)      // the newest phrase is read however long it waited
        assertEquals(MacVoice.MAX_RATE, MacVoice.plan(60.0, 0).second, 0.001f)
    }

    @Test fun skipsAnOldPhraseOnlyForANewerOne() {
        assertTrue(MacVoice.plan(10.0, 1).first)
        assertFalse(MacVoice.plan(9.9, 5).first)
    }

    @Test fun waitsOnlyForWhatTheMacReads() {
        assertTrue(MacVoice.expected("Нажмите 1."))
        assertFalse(MacVoice.expected("…"))
        assertFalse(MacVoice.expected("[другой язык] Для обслуживания нажмите три"))
    }
}
