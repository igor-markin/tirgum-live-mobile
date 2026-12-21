package app.tirgumlive

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RecordingsTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun shorts(vararg v: Int) = ShortArray(v.size) { v[it].toShort() }

    @Test fun theOtherSideSetsThePaceAndMineFollows() {
        val s = TwoSides(limit = 4)
        s.right(shorts(1, 2), 2)
        assertArrayEquals(shorts(9, 1, 8, 2, 7, 0), s.left(shorts(9, 8, 7), 3))        // mine ran out: silence
        s.right(shorts(1, 2, 3), 3); s.right(shorts(4, 5), 2)                          // over the limit: the oldest goes
        assertArrayEquals(shorts(9, 2, 9, 3, 9, 4, 9, 5), s.left(shorts(9, 9, 9, 9), 4))
        assertArrayEquals(shorts(9, 0), s.left(shorts(9), 1))
    }

    @Test fun filesAreFoundCountedAndDeleted() {
        val r = Recordings(File(tmp.root, "recordings"))
        assertEquals(emptyMap<String, Long>(), r.all())
        r.fresh("a", "ogg").writeBytes(ByteArray(10)); r.fresh("b", "m4a").writeBytes(ByteArray(5)); r.fresh("c", "ogg").writeBytes(ByteArray(0))
        assertEquals(mapOf("a" to 10L, "b" to 5L), r.all())
        assertEquals("audio/mp4", Recordings.mime(r.file("b")!!))
        r.delete("a")
        assertNull(r.file("a")); assertNotNull(r.file("b"))
    }

    /** The loop itself, over Robolectric's stand-in encoder: every sample goes in, the file is closed, nothing fails. */
    @Test fun aRecordingEndsWithAFile() {
        val r = Recordings(File(tmp.root, "recordings"))
        var failed: Boolean? = null
        val rec = Recorder(r, "talk", stereo = true) { failed = it }
        val block = ShortArray(1600) { 1000 }
        repeat(20) { rec.right(block, block.size); rec.left(block, block.size) }
        rec.finish()
        assertNull(failed)
        // the stand-in copies what it is given: 2 s, two sides, two bytes each
        assertEquals(2L * 16_000 * 2 * 2, r.file("talk")!!.length())
        rec.left(block, block.size)                                                     // after the end: ignored
    }

    /** As installed: the switch is off; a recording is only lent to other apps, through the provider. */
    @Test @Config(application = App::class) fun offUntilTurnedOn() {
        val app = ApplicationProvider.getApplicationContext<App>()
        assertFalse(App.core.state.record)
        assertFalse(App.core.recordings.dir.exists())
        App.core.setPref("record", "true")
        assertTrue(App.core.state.record)
        val f = App.core.recordings.fresh("20261221-100000", "ogg").apply { writeBytes(ByteArray(3)) }
        val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", f)
        assertEquals("content", uri.scheme)
        assertTrue(runCatching { androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", File(app.filesDir, "history/x.json")) }.isFailure)
        App.core.deleteSound("20261221-100000")
        assertFalse(f.exists())
    }
}
