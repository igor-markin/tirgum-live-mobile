package app.tirgumlive

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.RandomAccessFile

/** 23.12: 0.60.1 fell at every start on a phone with the translator downloaded; the tests started the app without it only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU", application = App::class)
class StartTest {
    @Test fun theAppStartsWithTheTranslatorDownloaded() {
        val app = ApplicationProvider.getApplicationContext<App>()
        val store = ModelStore(app)
        for (p in LangPacks.LIVE) {
            for (f in p.files) store.file(f).let { it.parentFile!!.mkdirs(); RandomAccessFile(it, "rw").use { r -> r.setLength(f.size) } }
            java.io.File(store.folder, p.lang + ".verified").writeText("")
        }
        try { assertTrue(Core(app).state.phoneReady) } finally { LangPacks.LIVE.forEach { store.delete(it) } }
    }
}
