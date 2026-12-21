package app.tirgumlive

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The phone's own encoder, which Robolectric only stands in for: what an hour of recording takes and costs, and that the end cut
 * for a letter plays. The sound: bench/clean.wav (16 kHz mono) of the app's external folder. By hand, as [SessionBench].
 */
@RunWith(AndroidJUnit4::class)
class PhoneSoundTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun length(f: File): Double = MediaExtractor().run {
        setDataSource(f.path)
        val s = getTrackFormat(0).getLong(MediaFormat.KEY_DURATION) / 1e6
        release(); s
    }

    @Test fun record() {
        val pcm = File(context.getExternalFilesDir(null), "bench/clean.wav").readBytes().let { b ->
            ShortArray((b.size - 44) / 2).also { ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) } }
        val out = Bundle()
        for (stereo in listOf(false, true)) {
            val r = Recordings(File(context.cacheDir, "sound-test").apply { deleteRecursively() })
            var failed = false
            val seconds = 240
            val cpu = Process.getElapsedCpuTime()
            val rec = Recorder(r, "talk", stereo) { failed = true }
            for (i in 0 until seconds * 10) {
                val at = i * 1600 % (pcm.size - 1600)
                val block = pcm.copyOfRange(at, at + 1600)
                if (stereo) rec.right(pcm.copyOfRange((at + pcm.size / 2) % (pcm.size - 1600), (at + pcm.size / 2) % (pcm.size - 1600) + 1600), 1600)
                rec.left(block, 1600)
                if (i % 10 == 9) Thread.sleep(100)                         // 10 times faster than speech: at 20 the encoder fell behind
            }
            rec.finish()
            val spent = Process.getElapsedCpuTime() - cpu
            val f = r.file("talk")!!
            assertTrue(Trace.errors().lastOrNull() ?: "failed", !failed)
            assertEquals(seconds.toDouble(), length(f), 1.0)
            val tail = File(r.dir, "tail.ogg")
            SoundTail.cut(f, tail, f.length() / 4)
            assertTrue("${tail.length()} of ${f.length()}", tail.length() <= f.length() / 4)
            assertTrue("${length(tail)}", length(tail) in seconds * .15..seconds * .26)
            MediaPlayer().apply { setDataSource(tail.path); prepare(); assertTrue(duration > 30_000); seekTo(20_000); release() }
            out.putString(if (stereo) "call" else "mic", "%.1f MB/h, %.1f %% of a core (app's part), tail %.0f s".format(f.length() / 1e6 * 3600 / seconds, spent / 10.0 / seconds, length(tail)))
            r.dir.deleteRecursively()
        }
        InstrumentationRegistry.getInstrumentation().sendStatus(0, out)
    }
}
