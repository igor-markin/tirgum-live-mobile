package com.markin.hebrewlive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MacVoiceTest {
    @Test fun readsAtTwiceTheSpeedAndFasterWhenStillBehind() {
        assertEquals(false to 2f, MacVoice.plan(0.0, 0))
        assertEquals(false to 2f, MacVoice.plan(0.99, 1))
        assertEquals(false to 2.5f, MacVoice.plan(1.0, 3))
    }

    @Test fun readsTheNewestPhraseHoweverLongItWaited() {
        assertEquals(false to 2.5f, MacVoice.plan(60.0, 0))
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
