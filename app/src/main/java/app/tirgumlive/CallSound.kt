package app.tirgumlive

import android.os.SystemClock
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * A call's sound, read by a thread of its own from the moment the session starts: what is said while the models load waits in
 * a queue instead of being lost. [heard] gets each block as it comes (the recording); [take] gives them in order.
 * Some phones open the call's sound and give nothing but zeros: after [emptyAfter] such blocks (null: the call is not answered yet, they do
 * not count) [trouble] is told, and both sides of the call are tried once, [open] with true.
 */
class CallSound(private val open: (both: Boolean) -> AudioInput?, private val heard: (ShortArray) -> Unit, private val state: (label: String?) -> Unit,
                private val trace: (Map<String, Any?>) -> Unit = {}, private val emptyAfter: () -> Int? = { EMPTY },
                private val trouble: (Trouble?) -> Unit = {}) {
    /** CLOSED: it does not open; EMPTY: it is open, and there is nothing in it. */
    enum class Trouble { CLOSED, EMPTY }
    private val blocks = LinkedBlockingQueue<ShortArray>()
    private val lock = Object()
    private var input: AudioInput? = null
    @Volatile private var closed = false
    /** Until then the sound stays closed ([hold]). */
    @Volatile private var heldTo = 0L
    private val thread = Thread(::work, "call-sound").apply { priority = Thread.MAX_PRIORITY; start() }

    /** The reader is this many blocks of 100 ms behind the call. */
    val behind: Int get() = blocks.size

    /** The next 100 ms, or null when none came in [ms]. */
    fun take(ms: Long = 200): ShortArray? = blocks.poll(ms, TimeUnit.MILLISECONDS)

    /** Lets the call's sound go until [resume], at most [HOLD_MS]. Not on the main thread. */
    fun hold() {
        heldTo = SystemClock.elapsedRealtime() + HOLD_MS
        synchronized(lock) { input.also { input = null } }?.close()
    }

    fun resume() { heldTo = 0L; synchronized(lock) { lock.notifyAll() } }

    fun close() {
        closed = true
        synchronized(lock) { lock.notifyAll(); input.also { input = null } }?.close()
        thread.join(2000)
    }

    private fun held() = SystemClock.elapsedRealtime() < heldTo

    private fun work() {
        var lastAt = 0L
        var told: Trouble? = null
        fun tell(t: Trouble?) { if (t != told) { told = t; trouble(t) } }
        /** Opened in vain, one after another. */
        var failed = 0
        var both = false
        /** Something but zeros has come: what is silent later is a pause or a hold. */
        var alive = false
        var zeros = 0
        while (!closed) {
            synchronized(lock) { while (!closed && held()) lock.wait(50) }
            if (closed) return
            val asked = SystemClock.elapsedRealtime()
            val inp = open(both)
            if (inp == null) { if (++failed >= FAILS) tell(Trouble.CLOSED); state(null); synchronized(lock) { if (!closed) lock.wait(RETRY_MS) }; continue }
            // closed or held while it was opening
            if (!synchronized(lock) { (!closed && !held()).also { if (it) input = inp } }) { inp.close(); continue }
            state(inp.label)
            var first = true
            val chunk = ShortArray(AudioInput.RATE / 10)
            while (!closed) {
                val n = inp.read(chunk)
                if (n < 0) break
                if (n == 0) continue
                val now = SystemClock.elapsedRealtime()
                // how long nothing came: at a new start, and in the middle of a call (the loudspeaker is switched)
                if (first) trace(mapOf("open_ms" to now - asked, "silent_ms" to if (lastAt == 0L) null else now - lastAt))
                else if (now - lastAt > GAP_MS) trace(mapOf("silent_ms" to now - lastAt))
                first = false
                lastAt = now
                failed = 0
                if (told == Trouble.CLOSED) tell(null)
                if (!alive) {
                    alive = (0 until n).any { chunk[it] != 0.toShort() }
                    val most = emptyAfter()
                    if (alive) tell(null) else if (most != null && ++zeros >= most) {
                        tell(Trouble.EMPTY)
                        if (!both) { both = true; zeros = 0; trace(mapOf("empty" to true)); break }
                    }
                }
                val block = chunk.copyOf(n)
                heard(block)
                if (blocks.size >= MOST) { blocks.poll(); SessionStats.lost() }
                blocks += block
            }
            synchronized(lock) { if (input === inp) input = null }
            inp.close()
            state(null)
        }
    }

    companion object {
        /** Longer than the loudspeaker takes to switch. */
        const val HOLD_MS = 1500L
        private const val RETRY_MS = 1000L
        /** Three tries, a second apart. */
        private const val FAILS = 3
        /** 12 s of an answered call: a line that works has at least its noise. */
        const val EMPTY = 120
        /** Where Telecom does not say when the call was answered: longer than most calls ring. */
        const val EMPTY_UNKNOWN = 400
        /** Blocks come every 100 ms. */
        private const val GAP_MS = 400L
        /** A minute: far more than the models need to load. */
        private const val MOST = 600
    }
}
