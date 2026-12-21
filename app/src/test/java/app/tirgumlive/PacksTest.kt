package app.tirgumlive

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/** The packs: honest sizes, and a download that stops with the right words and goes on where it was. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PacksTest {
    private val store = ModelStore(ApplicationProvider.getApplicationContext())
    private val bytes = ByteArray(3_000_000) { (it * 31 + it / 7).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val net = Net { it.openConnection() as HttpURLConnection }

    /** A file server on this machine: `cut` bytes of an answer and it hangs up (once); the ranges it was asked for. */
    private inner class Server(var cut: Int = Int.MAX_VALUE, var code: Int = 0, val ranges: Boolean = true) {
        val socket = ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress())
        val asked = mutableListOf<Int>()
        init { thread(isDaemon = true) { while (true) runCatching { socket.accept() }.getOrNull()?.use { serve(it) } ?: break } }

        private fun serve(s: Socket) = runCatching {
            val head = generateSequence { s.getInputStream().bufferedReader().let { r -> generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.toList() } }.first()
            val from = head.firstOrNull { it.startsWith("Range:") }?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
            asked += from
            val o = s.getOutputStream()
            if (code != 0) { o.write("HTTP/1.1 $code No\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return@runCatching }
            val at = if (ranges) from else 0
            o.write(((if (at > 0) "HTTP/1.1 206 Partial\r\nContent-Range: bytes $at-${bytes.size - 1}/${bytes.size}\r\n" else "HTTP/1.1 200 OK\r\n") +
                "Content-Length: ${bytes.size - at}\r\nConnection: close\r\n\r\n").toByteArray())
            val n = minOf(cut, bytes.size - at); cut = Int.MAX_VALUE
            o.write(bytes, at, n); o.flush()
        }
        val base get() = "http://127.0.0.1:${socket.localPort}/"
    }

    private val servers = mutableListOf<Server>()
    private fun server(cut: Int = Int.MAX_VALUE, code: Int = 0, ranges: Boolean = true) = Server(cut, code, ranges).also { servers += it }
    @After fun close() = servers.forEach { it.socket.close() }

    private val dest get() = File(store.folder, "t/file.bin").apply { parentFile!!.mkdirs() }
    private fun fetch(s: Server, sha: String = this.sha, stopped: () -> Boolean = { false }) =
        Downloads.fetch(s.base + "file", bytes.size.toLong(), sha, dest, net, stopped) { _, _ -> }

    @Test fun sizesAreTheFilesOwn() {
        assertEquals(69_288_134L, Pack.STANDARD.size)
        assertEquals(69_288_134L + 3_486_040_064L, Pack.FULL.size)
    }

    @Test fun aBrokenDownloadGoesOnFromItsPlace() {
        val s = server(cut = 1_200_000)
        assertThrows(java.io.IOException::class.java) { fetch(s) }
        assertFalse(dest.exists())
        val have = File(dest.path + ".part").length()
        assertTrue("$have", have in 1..1_200_000)
        fetch(s)
        assertEquals(listOf(0, have.toInt()), s.asked)
        assertArrayEquals(bytes, dest.readBytes())
    }

    @Test fun aServerWithoutRangesStartsOver() {
        val s = server(cut = 1_000_000, ranges = false)
        assertThrows(java.io.IOException::class.java) { fetch(s) }
        fetch(s)
        assertArrayEquals(bytes, dest.readBytes())
    }

    @Test fun aDamagedFileIsNotKept() {
        assertThrows(PackProblem.Damaged::class.java) { fetch(server(), sha = "0".repeat(64)) }
        assertFalse(dest.exists() || File(dest.path + ".part").exists())
    }

    @Test fun refusalAndStopHaveTheirOwnWords() {
        assertEquals(404, assertThrows(PackProblem.Server::class.java) { fetch(server(code = 404)) }.code)
        assertThrows(PackProblem.Stopped::class.java) { fetch(server(), stopped = { true }) }
    }

    private fun download(unmetered: () -> Net? = { net }, any: () -> Net? = { net }, free: Long = 100_000_000_000L, waits: MutableList<Long> = mutableListOf()) =
        PackDownload(store, unmetered, any, { free }, { false }, { waits += it })

    @Test fun mobileDataIsNotUsedUnasked() {
        assertThrows(PackProblem.NoWifi::class.java) { download(unmetered = { null }).run(Pack.STANDARD, mobile = false) { _, _ -> } }
        assertThrows(PackProblem.NoNetwork::class.java) { download({ null }, { null }).run(Pack.STANDARD, mobile = true) { _, _ -> } }
    }

    @Test fun spaceIsCheckedBeforeTheDownload() {
        val e = assertThrows(PackProblem.NoSpace::class.java) { download(free = 1_000_000_000L).run(Pack.FULL, mobile = false) { _, _ -> } }
        assertEquals(Pack.FULL.size + PackDownload.RESERVE, e.need)
        assertEquals(1_000_000_000L, e.free)
    }

    /** No answer at all: a few tries with longer pauses, then the words about the connection. */
    @Test fun aDeadNetworkIsTriedAFewTimes() {
        val waits = mutableListOf<Long>()
        val dead = Net { throw java.io.IOException("no route") }
        assertThrows(PackProblem.NoNetwork::class.java) { download({ dead }, { dead }, waits = waits).run(Pack.STANDARD, false) { _, _ -> } }
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L), waits)
    }

    @Test fun whatIsHereIsNotDownloadedAgain() {
        for (p in LangPacks.LIVE) {
            for (f in p.files) store.file(f).apply { parentFile!!.mkdirs() }.let { java.io.RandomAccessFile(it, "rw").use { r -> r.setLength(f.size) } }
            File(store.folder, p.lang + ".verified").writeText("ok")
        }
        val d = download()
        assertEquals(0L, d.left(Pack.STANDARD))
        assertEquals(LangPacks.EXACT.size, d.left(Pack.FULL))
        d.run(Pack.STANDARD, false) { done, total -> assertEquals(total, done) }
    }
}
