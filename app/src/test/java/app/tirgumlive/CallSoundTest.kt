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
}
