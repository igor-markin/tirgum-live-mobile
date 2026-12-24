package app.tirgumlive

import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * The keys of a call, one after another in the order they were pressed: two threads playing at once cut each other's tones, and an answering
 * machine heard «12» as one key or none. [send] plays one key and returns when it is over.
 */
class Tones<K>(private val gapMs: Long = GAP_MS, private val send: (K) -> Boolean) {
    private val line = Executors.newSingleThreadExecutor { Thread(it, "dtmf").apply { isDaemon = true } }
    private val call = AtomicInteger()

    /** [done] on the tones' thread with what [send] said; never for a key the call's end overtook. */
    fun press(key: K, done: (Boolean) -> Unit) {
        val mine = call.get()
        line.execute {
            if (mine != call.get()) return@execute
            val ok = send(key)
            if (mine != call.get()) return@execute
            done(ok)
            if (ok) Thread.sleep(gapMs)
        }
    }

    /** The call is over: the keys still waiting are not for the next one. */
    fun clear() { call.incrementAndGet() }

    private companion object { const val GAP_MS = 100L }
}
