package app.tirgumlive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

/** A call's sound is kept from its first moment, however late the translator is ready. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CallSoundTest {
    private class Fake : AudioInput {
        val said = LinkedBlockingQueue<Int>()
        @Volatile var open = true
        override val label = "call"
        override val silenced = false
        override fun read(out: ShortArray): Int { val v = said.take(); if (v < 0) return -1; out.fill(v.toShort()); return out.size }
        override fun close() { open = false; said += -1 }
    }

    @Test fun nothingIsLostWhileTheModelsLoad() {
        val call = Fake()
        val recorded = AtomicInteger()
        val s = CallSound({ call.takeIf { it.open } }, { recorded.incrementAndGet() }, {})
        for (i in 1..35) call.said += i          // 3.5 s are said, and nobody takes them
        val until = System.nanoTime() + 5_000_000_000
        while (s.behind < 35 && System.nanoTime() < until) Thread.sleep(5)
        assertEquals(35, s.behind)
        assertEquals("the recording has them at once", 35, recorded.get())
        assertEquals((1..35).toList(), List(35) { s.take()!![0].toInt() })
        s.close()
        assertTrue("the call's sound is let go", !call.open)
    }

    @Test fun letGoAndOpenedAgain() {
        val opened = LinkedBlockingQueue<Fake>()
        val s = CallSound({ Fake().also { opened += it } }, {}, {})
        val one = opened.take()
        one.said += 1
        assertEquals(1, s.take(5000)!![0].toInt())
        s.hold()
        assertTrue(!one.open)
        Thread.sleep(100)
        // robolectric's clock stands still: the hold ends only by resume
        assertEquals("closed while the loudspeaker is switched", 0, opened.size)
        s.resume()
        val two = opened.poll(5, java.util.concurrent.TimeUnit.SECONDS)
        assertNotNull(two)
        two!!.said += 2
        assertEquals(2, s.take(5000)!![0].toInt())
        s.close()
        assertTrue(!two.open)
    }

    private fun until(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (!ok() && System.nanoTime() < end) Thread.sleep(5)
        assertTrue(what, ok())
    }

    /** A phone that opens the call's sound and gives only zeros: it is said, and both sides are tried, once. */
    @Test fun onlySilence() {
        val opened = LinkedBlockingQueue<Pair<Boolean, Fake>>()
        val told = LinkedBlockingQueue<String>()
        val s = CallSound({ both -> Fake().also { opened += both to it } }, {}, {}, emptyAfter = { 3 }, trouble = { told += it?.name ?: "none" })
        val (first, one) = opened.take()
        assertTrue(!first)
        repeat(3) { one.said += 0 }
        val (second, two) = opened.poll(5, java.util.concurrent.TimeUnit.SECONDS)!!
        assertTrue("both sides", second)
        assertEquals(listOf("EMPTY"), told.toList())
        repeat(5) { two.said += 0 }
        until("read") { two.said.isEmpty() }
        assertEquals("not opened a third time", 0, opened.size)
        two.said += 7
        until("the voice came") { told.toList() == listOf("EMPTY", "none") }
        s.close()
    }

    /** A call that rings is silent, and so is one on hold after it was heard. */
    @Test fun silenceThatIsRight() {
        val answered = java.util.concurrent.atomic.AtomicBoolean(false)
        val opened = LinkedBlockingQueue<Fake>()
        val told = LinkedBlockingQueue<String>()
        val s = CallSound({ Fake().also { opened += it } }, {}, {}, emptyAfter = { if (answered.get()) 3 else null }, trouble = { told += it?.name ?: "none" })
        val one = opened.take()
        repeat(10) { one.said += 0 }
        until("read") { s.behind == 10 }
        answered.set(true)
        one.said += 5
        repeat(10) { one.said += 0 }
        until("read") { s.behind == 21 }
        assertEquals(emptyList<String>(), told.toList())
        assertEquals(0, opened.size)
        s.close()
    }

    @Test fun itDoesNotOpen() {
        val told = LinkedBlockingQueue<String>()
        val works = java.util.concurrent.atomic.AtomicBoolean(false)
        val call = Fake()
        val s = CallSound({ call.takeIf { works.get() } }, {}, {}, trouble = { told += it?.name ?: "none" })
        until("said") { told.toList() == listOf("CLOSED") }
        works.set(true); call.said += 0
        until("it opened") { told.toList() == listOf("CLOSED", "none") }
        s.close()
    }
}
