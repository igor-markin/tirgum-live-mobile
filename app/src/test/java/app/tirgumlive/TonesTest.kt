package app.tirgumlive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class TonesTest {
    /** Keys pressed faster than they sound: in order, one at a time. */
    @Test fun oneAfterAnother() {
        val heard = Collections.synchronizedList(mutableListOf<Char>())
        val at = AtomicInteger()
        var together = 0
        val all = CountDownLatch(5)
        val tones = Tones<Char>(gapMs = 5) { k -> together = maxOf(together, at.incrementAndGet()); Thread.sleep(20); heard += k; at.decrementAndGet(); true }
        for (k in "12*45") tones.press(k) { all.countDown() }
        assertTrue(all.await(5, TimeUnit.SECONDS))
        assertEquals("12*45".toList(), heard.toList())
        assertEquals(1, together)
    }

    /** What was still waiting when the call ended is not played into the next one. */
    @Test fun theNextCallGetsNoOldKeys() {
        val heard = Collections.synchronizedList(mutableListOf<Char>())
        val said = Collections.synchronizedList(mutableListOf<Char>())
        val began = CountDownLatch(1); val go = CountDownLatch(1); val end = CountDownLatch(1)
        val tones = Tones<Char>(gapMs = 1) { k -> if (k == '1') { began.countDown(); go.await(5, TimeUnit.SECONDS) }; heard += k; true }
        tones.press('1') { said += '1' }
        tones.press('2') { said += '2' }
        assertTrue(began.await(5, TimeUnit.SECONDS))
        tones.clear()
        tones.press('3') { said += '3'; end.countDown() }
        go.countDown()
        assertTrue(end.await(5, TimeUnit.SECONDS))
        assertEquals(listOf('1', '3'), heard.toList())
        assertEquals(listOf('3'), said.toList())
    }
}
