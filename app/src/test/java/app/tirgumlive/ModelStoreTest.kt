package app.tirgumlive

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

/** The three translation sets on the phone (0.32.0), the versions «О моделях» shows, and the one-time clean-up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ModelStoreTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val store = ModelStore(context)

    private fun put(p: LangPack) = p.files.forEach { f ->
        store.file(f).apply { parentFile!!.mkdirs() }.let { RandomAccessFile(it, "rw").use { r -> r.setLength(f.size) } }
    }

    private fun ready(p: LangPack) { put(p); File(store.folder, p.lang + ".verified").writeText("ok") }

    @Test fun enruThreeIsTheDesktopBaseOfTheRegistry() {
        val model = LangPacks.RU.files.first { it.name == "model.bin" }
        assertEquals(42_992_955L, model.size)
        assertEquals("0ef9a209c5edc46692750e7505b3695655b1c7c3ec73058b641201ef18c481ce", model.sha256)
        assertTrue(LangPacks.RU.files.all { it.folder == "enru30" && it.pair == "enru" })
        assertEquals("3.0", LangPacks.INFO.first { it.pair == "enru" }.version)
        assertEquals(listOf("heen", "enru"), LangPacks.INFO.map { it.pair })
    }

    /** A set is ready only with its mark and every file at its size; the folder of each direction is the one of its set. */
    @Test fun aSetIsReadyWithMarkAndEveryFile() {
        assertTrue(store.ready().isEmpty())
        put(LangPacks.HE)
        assertFalse("no mark yet", store.isReady(LangPacks.HE))
        File(store.folder, "he.verified").writeText("ok")
        assertTrue(store.isReady(LangPacks.HE))
        assertEquals(mapOf("heen" to store.dir("heen")), store.dirs())
        ready(LangPacks.RU)
        assertEquals(listOf("he", "ru"), store.ready().map { it.lang })
        assertEquals(mapOf("heen" to store.dir("heen"), "enru" to store.dir("enru30")), store.dirs())
        assertEquals(LangPacks.ALL.sumOf { it.size }, store.usedBytes())
        // a file cut short makes its set not ready
        store.file(LangPacks.RU.files.first()).let { RandomAccessFile(it, "rw").use { r -> r.setLength(10) } }
        assertFalse(store.isReady(LangPacks.RU))
    }

    /** «Точный»'s model is not a Bergamot set: the translator's list of directions does not see it. */
    @Test fun theExactModelIsASetOfItsOwn() {
        val f = LangPacks.EXACT.files.single()
        assertTrue(f.url.startsWith("https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/b36a48015f01c40eb6f973fc4dd3b7e67d1f734e/"))
        assertFalse(store.isReady(LangPacks.EXACT))
        assertFalse(LangPacks.EXACT in LangPacks.ALL)
        assertFalse("gemma" in store.pairs())
    }
}
