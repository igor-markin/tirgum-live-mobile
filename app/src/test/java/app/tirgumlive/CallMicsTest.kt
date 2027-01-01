package app.tirgumlive

import android.content.Context
import android.media.AudioManager
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioRecord
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CallMicsTest {
    private val am = RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @After fun end() { ShadowAudioRecord.clearSource(); SpeakerCallService.on = false; am.mode = AudioManager.MODE_NORMAL; CallMics.forget() }

    /** [speech] dB over the noise of each microphone, a second of words and half a second of pause in turn, for [blocks]. */
    private fun BestMic.talk(blocks: Int, vararg speech: Double, noise: DoubleArray = doubleArrayOf(-74.0, -73.0, -77.0)): List<Int> =
        (0 until blocks).map { i -> hear(DoubleArray(speech.size) { c -> if (noise[c] <= BestMic.EMPTY || i % 15 >= 10) noise[c] else noise[c] + speech[c] }) }

    /** At the ear the earpiece is near the last microphone. */
    @Test fun theOneThatHearsTheOtherSideIsTaken() {
        val m = BestMic(3)
        assertEquals(2, m.talk(40, 11.0, 17.0, 22.0).last())
        assertTrue("it stays", m.talk(200, 11.0, 17.0, 22.0).all { it == 2 })
    }

    /** The owner speaks to the bottom microphone for half a minute: he is heard well by all of them. */
    @Test fun theOwnersVoiceDoesNotTakeTheChoiceAway() {
        val m = BestMic(3); m.talk(60, 11.0, 17.0, 22.0)
        assertTrue(m.talk(300, 45.0, 25.0, 24.0).all { it == 2 })
    }

    @Test fun aChangedRouteChangesTheChoice() {
        val m = BestMic(3); m.talk(60, 11.0, 17.0, 22.0)
        assertEquals(0, m.talk(300, 20.0, 13.0, 11.0).last())
    }

    /** A difference too small to hear is no reason to go back and forth. */
    @Test fun closeOnesAreLeftAlone() {
        val m = BestMic(2); m.talk(120, 15.0, 17.0)
        val first = m.best
        assertTrue(m.talk(200, 17.0, 15.0).all { it == first })
    }

    @Test fun anEmptyOneIsNotListenedTo() {
        val m = BestMic(3, start = 2)
        val none = doubleArrayOf(-74.0, -200.0, -200.0)
        assertEquals(0, m.talk(1, 11.0, 0.0, 0.0, noise = none).last())
        // it goes silent in the middle of a call
        val n = BestMic(3); n.talk(60, 11.0, 17.0, 22.0); assertEquals(2, n.best)
        assertEquals(1, n.talk(20, 11.0, 17.0, 0.0, noise = doubleArrayOf(-74.0, -73.0, -200.0)).last())
    }

    @Test fun theChosenChannelComesOutAt16kHz() {
        val c = MicChooser(3); val out = ShortArray(1600); val r = Random(1); val buf = ShortArray(4800 * 3); var at = 0
        repeat(40) { b ->
            for (i in 0 until 4800) { val t = at++ / 48000.0; val s = if (b % 15 < 10) sin(2 * PI * 1000 * t) else 0.0
                for (m in 0..2) buf[i * 3 + m] = (s * 32768 * 10.0.pow(doubleArrayOf(-62.0, -50.0, -45.0)[m] / 20) + r.nextInt(-9, 10)).toInt().toShort() }
            assertEquals(1600, c.take(buf, 4800, out))
        }
        assertEquals(2, c.mic.best)
        assertArrayEquals(MicCheck.down(buf, 3, 2, 3), out)
        assertEquals(0, c.empty)
        assertEquals("less than a block", 100, c.take(buf, 300, out))
        buf.fill(0); repeat(3) { c.take(buf, 4800, out) }
        assertEquals(4800, c.empty)
    }

    /** From one microphone to another without a jump: the block begins with the old one and ends with the new. */
    @Test fun aChangeIsSmooth() {
        val c = MicChooser(2, start = 0); val out = ShortArray(1600)
        fun block(a: Int, b: Int) = ShortArray(9600) { if (it % 2 == 0) a.toShort() else b.toShort() }
        c.take(block(1000, 3000), 4800, out); assertEquals(1000, out[800].toInt())
        var i = 0
        do c.take(block(0, 3000), 4800, out) while (c.mic.best == 0 && i++ < 20)
        assertEquals(1, c.mic.best)
        assertTrue(out[0] < 10); assertEquals(1500.0, out[800].toDouble(), 5.0); assertEquals(3000, out[1599].toInt())
        c.take(block(0, 3000), 4800, out); assertEquals(3000, out[0].toInt())
    }

    /** A call that begins while «Слушать» is on ends the usual microphone, and the session opens the one for a call. */
    @Test fun aCallThatBeginsReopensTheInput() {
        SpeakerCallService.on = true
        val before = ListenInput.open(am, Listen.AUTO)
        assertNotNull(before)
        assertEquals("микрофон", before!!.label)
        assertTrue(before.read(ShortArray(160)) >= 0)
        am.mode = AudioManager.MODE_IN_CALL
        assertEquals(-1, before.read(ShortArray(160)))
        before.close()
        val during = ListenInput.open(am, Listen.AUTO)
        assertNotNull(during)
        during!!.read(ShortArray(1600))
        assertTrue(during.label, during.label.endsWith("из 3"))
        am.mode = AudioManager.MODE_NORMAL
        assertEquals(-1, during.read(ShortArray(160)))
        during.close()
    }

    /** A phone that gives three empty channels is asked for two, and then for the usual one. */
    @Test fun emptyChannelsAreGivenUp() {
        SpeakerCallService.on = true; am.mode = AudioManager.MODE_IN_CALL
        ShadowAudioRecord.setSourceProvider { object : ShadowAudioRecord.AudioRecordSource {
            override fun readInShortArray(audioData: ShortArray, offsetInShorts: Int, sizeInShorts: Int, isBlocking: Boolean) = sizeInShorts
        } }
        val labels = ArrayList<String>()
        for (i in 0 until 3) {
            val inp = ListenInput.open(am, Listen.AUTO)!!
            var blocks = 0
            while (blocks < 30 && inp.read(ShortArray(1600)) >= 0) blocks++
            labels += inp.label; inp.close()
            if (blocks == 30) break
        }
        assertEquals(listOf("3", "2", "микрофон"), labels.map { it.substringAfterLast(" ") })
    }
}
