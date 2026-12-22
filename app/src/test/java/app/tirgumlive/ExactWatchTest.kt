package app.tirgumlive

import androidx.test.core.app.ApplicationProvider
import app.tirgumlive.ui.AppState
import app.tirgumlive.ui.CardUi
import app.tirgumlive.ui.dropExact
import app.tirgumlive.ui.exactOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU", application = android.app.Application::class)
class ExactWatchTest {
    /** The first reason, and after how many phrases, [everyMs] apart. */
    private fun feed(vararg why: String, everyMs: Long = 4000): Pair<Int, ExactOff>? {
        val w = ExactWatch()
        why.forEachIndexed { i, s -> w.phrase(s, i * everyMs)?.let { return i + 1 to it } }
        return null
    }

    @Test fun mostPhrasesLateGiveUpAfterFive() {
        assertEquals(5 to ExactOff.Slow(5, 5), feed("late", "late", "late", "late", "late", "late"))
        assertEquals(5 to ExactOff.Slow(3, 5), feed("", "late", "", "behind", "error: boom"))
    }

    @Test fun aPhoneThatKeepsUpStays() {
        assertNull(feed(*Array(100) { "" }))
        assertNull(feed(*Array(60) { if (it % 2 == 0) "" else "late" }))        // half is not most
        // an answer turned down for its text came in time; a word of noise was never asked
        assertNull(feed(*Array(20) { listOf("numbers", "short", "mismatch", "hebrew", "length", "empty")[it % 6] }))
        assertNull(feed(*Array(20) { if (it % 2 == 0) "skipped" else "fast" }))
    }

    @Test fun aPhoneThatGrowsSlowIsNoticedLater() {
        val (n, why) = feed(*Array(30) { "" }, *Array(10) { "late" })!!
        assertEquals(36, n)
        assertEquals(ExactOff.Slow(6, 10), why)
    }

    @Test fun aSlowTalkNeedsAMinuteAndThreePhrases() {
        assertEquals(3 to ExactOff.Slow(3, 3), feed("late", "late", "late", everyMs = 30_000))
        assertNull(feed("late", "late", everyMs = 90_000))
        assertNull(feed("late", "late", "late", "late", everyMs = 10_000))
    }

    @Test fun memoryTwiceInARowAndHeat() {
        val w = ExactWatch()
        assertNull(w.health(true, 0)); assertNull(w.health(false, 2)); assertNull(w.health(true, 0))
        assertEquals(ExactOff.Memory, w.health(true, 0))
        w.reset()
        assertNull(w.health(true, 0))
        assertEquals(ExactOff.Heat(3), w.health(false, 3))
    }

    @Test fun afterAResetItCountsAfresh() {
        val w = ExactWatch()
        repeat(4) { assertNull(w.phrase("late", 0)) }
        w.reset()
        repeat(4) { assertNull(w.phrase("late", 0)) }
        assertEquals(ExactOff.Slow(5, 5), w.phrase("late", 0))
    }

    /** The choice stays «Точный»; each time has its own card after the last phrase, with an id no phrase has. */
    @Test fun theSessionGoesOnInFastWithACard() {
        val state = AppState().apply { exactOffered = true; phoneMode = "exact"; exactReady = true; exactRam = true; cards += CardUi(7, listOf("שלום"), 1, "Привет", final = true) }
        assertTrue(state.exactOn)
        state.dropExact("раз")
        assertFalse(state.exactOn)
        assertEquals("exact", state.phoneMode)
        state.exactDropped = false
        assertTrue(state.exactOn)
        state.dropExact("два")
        assertEquals(listOf(7, -1, -2), state.cards.map { it.id })
        assertEquals(listOf("", "раз", "два"), state.cards.map { it.notice })
    }

    @Test fun theReportHasTheReason() {
        Texts.context = ApplicationProvider.getApplicationContext()
        SessionStats.begin()
        SessionStats.exactOff += 63L to ExactOff.Slow(4, 5)
        SessionStats.exactOff += 90L to ExactOff.NotLoaded("no memory")
        val lines = Diagnostics.session()
        assertTrue(lines.toString(), "«Точный» сам переключён на «Быстрый» на 63-й секунде: не успел к 4 из 5 фраз" in lines)
        assertTrue(lines.any { "no memory" in it })
        SessionStats.begin(); SessionStats.end()
        assertTrue(SessionStats.exactOff.isEmpty())
    }
}
