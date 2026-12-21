package app.tirgumlive

import android.os.Debug
import kotlin.concurrent.thread

/** How the last session went, in numbers only: for «Сообщить о проблеме». Begun by [begin], kept after [end] until the next one. */
object SessionStats {
    /** What a phrase waits for. HEARD: a word's end → it is on the screen. DRAFT, FINAL and EXACT: the time of a draft's translation; the
     * phrase's end → its text; «Точный»'s own time, with the wait for the phrases before it. */
    enum class Stage { HEARD, DRAFT, FINAL, EXACT }

    private const val MOST = 5000
    private val times = Stage.entries.associateWith { ArrayList<Double>() }
    @Volatile var going = false; private set
    var slowestFrameMs = 0L; private set
    /** Frames over 100 ms: a stall a person sees. */
    var stalls = 0; private set
    var peakMb = 0L; private set
    var longestQueue = 0; private set
    /** Each time the session left «Точный» by itself: its second and the reason. */
    val exactOff = java.util.concurrent.CopyOnWriteArrayList<Pair<Long, ExactOff>>()
    /** The last load of each model, ms; from the app's start, not one session. */
    val loads = java.util.concurrent.ConcurrentHashMap<String, Long>()

    @Synchronized fun begin() {
        times.values.forEach { it.clear() }
        slowestFrameMs = 0; stalls = 0; peakMb = 0; longestQueue = 0; exactOff.clear()
        if (going) return
        going = true
        thread(name = "session-stats", isDaemon = true) {
            while (going) {
                memory(Debug.getPss() / 1024)
                var s = 0
                while (going && s++ < 20) Thread.sleep(500)
            }
        }
    }

    fun end() { going = false }

    @Synchronized fun time(stage: Stage, ms: Double) { times.getValue(stage).let { if (it.size < MOST) it += ms } }
    @Synchronized fun memory(mb: Long) { peakMb = maxOf(peakMb, mb) }
    @Synchronized fun queue(n: Int) { longestQueue = maxOf(longestQueue, n) }
    @Synchronized fun frame(ms: Long) { if (going) { slowestFrameMs = maxOf(slowestFrameMs, ms); if (ms > 100) stalls++ } }

    /** The engine's events that carry a time. */
    fun event(ev: String, fields: Map<String, Any?>) {
        fun ms(v: Any?) = (v as? Number)?.toDouble()
        when (ev) {
            "append_words" -> (fields["lags"] as? Iterable<*>)?.forEach { l -> ms(l)?.let { time(Stage.HEARD, it * 1000) } }
            "mt" -> ms(fields["ms"])?.let { time(Stage.DRAFT, it) }
            "final_mt" -> ms(fields["ms"])?.let { time(Stage.EXACT, it) }
        }
    }

    class Times(val median: Double, val p90: Double, val count: Int)

    @Synchronized fun of(stage: Stage): Times? = times.getValue(stage).sorted().takeIf { it.isNotEmpty() }?.let { v ->
        fun at(share: Double) = v[((v.size - 1) * share + .5).toInt()]
        Times(at(.5), at(.9), v.size)
    }
}
