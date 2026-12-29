package app.tirgumlive

import android.os.Debug
import android.os.SystemClock
import kotlin.math.log10
import kotlin.concurrent.thread

/** How the last session went, in numbers only: for «Сообщить о проблеме». Begun by [begin], kept after [end] until the next one. */
object SessionStats {
    /** What a phrase waits for. HEARD: a word's end → it is on the screen. DRAFT, FINAL and EXACT: the time of a draft's translation; the
     * phrase's end → its text; «Точный»'s own time, with the wait for the phrases before it.
     * SEEN and READ: a word's end → it is on the screen, from whichever recognizer was first ([Ahead]); → the draft's Russian has it. */
    enum class Stage { SEEN, READ, HEARD, DRAFT, FINAL, EXACT }

    private const val MOST = 5000
    private val times = Stage.entries.associateWith { ArrayList<Double>() }
    @Volatile var going = false; private set
    var slowestFrameMs = 0L; private set
    /** Frames over 100 ms: a stall a person sees. */
    var stalls = 0; private set
    var peakMb = 0L; private set
    var longestQueue = 0; private set
    /** The most of a call's sound that waited for the recognizer (the models' load too), and what was thrown away, in seconds. */
    var behindS = 0.0; private set
    var lostS = 0.0; private set
    /** Each time the session left «Точный» by itself: its second and the reason. */
    val exactOff = java.util.concurrent.CopyOnWriteArrayList<Pair<Long, ExactOff>>()
    /** Processor time of the app, % of one core: the whole session's and the busiest 10 s. */
    var cpu = 0; private set
    var peakCpu = 0; private set

    /** What the translator hears (the microphone, or the other side of a call), and the user's own side, taken only for a recording. */
    enum class Side { HEARD, OWN }
    /** How many 100 ms blocks were at each loudness, 0 to −96 dB of full scale. */
    private val levels = Side.entries.associateWith { IntArray(QUIETEST + 1) }
    private const val QUIETEST = 96
    /** Quieter than this nobody speaks: the line's or the room's silence. */
    private const val SILENCE = 60

    /** Phrases read aloud, passed over for newer ones, failed; made-up thanks dropped, thanks left. */
    var said = 0; private set
    var unsaid = 0; private set
    var voiceErrors = 0; private set
    var thanksDropped = 0; private set
    var thanksLeft = 0; private set
    /** The last load of each model, ms; from the app's start, not one session. */
    val loads = java.util.concurrent.ConcurrentHashMap<String, Long>()

    @Synchronized fun begin() {
        times.values.forEach { it.clear() }
        slowestFrameMs = 0; stalls = 0; peakMb = 0; longestQueue = 0; exactOff.clear(); behindS = 0.0; lostS = 0.0
        cpu = 0; peakCpu = 0; said = 0; unsaid = 0; voiceErrors = 0; thanksDropped = 0; thanksLeft = 0
        levels.values.forEach { it.fill(0) }
        if (going) return
        going = true
        thread(name = "session-stats", isDaemon = true) {
            val used = android.os.Process.getElapsedCpuTime(); val from = SystemClock.elapsedRealtime()
            var used0 = used; var t0 = from
            while (going) {
                memory(Debug.getPss() / 1024)
                var s = 0
                while (going && s++ < 20) Thread.sleep(500)
                val u = android.os.Process.getElapsedCpuTime(); val t = SystemClock.elapsedRealtime()
                // a last piece of a second or two says nothing of the peak
                processor(((u - used) * 100 / (t - from).coerceAtLeast(1)).toInt(), if (t - t0 >= 5000) ((u - used0) * 100 / (t - t0)).toInt() else 0)
                used0 = u; t0 = t
            }
        }
    }

    fun end() { going = false }

    @Synchronized fun time(stage: Stage, ms: Double) { times.getValue(stage).let { if (it.size < MOST) it += ms } }
    @Synchronized fun memory(mb: Long) { peakMb = maxOf(peakMb, mb) }
    @Synchronized fun processor(all: Int, last: Int) { cpu = all; peakCpu = maxOf(peakCpu, all, last) }

    fun sound(side: Side, pcm: ShortArray, n: Int) {
        if (n <= 0) return
        var sum = 0.0
        for (i in 0 until n) sum += pcm[i].toDouble() * pcm[i]
        val db = if (sum == 0.0) QUIETEST else (-10 * log10(sum / n / (32768.0 * 32768.0))).toInt().coerceIn(0, QUIETEST)
        synchronized(this) { levels.getValue(side)[db]++ }
    }

    /** dB of full scale: the middle of what is not silence, the loudest twentieth; [silence]: the share of silence, %. */
    class Sound(val usual: Int, val loud: Int, val silence: Int)

    /** Null when nothing came at all; a line of zeros is 100 % silence. */
    @Synchronized fun sound(side: Side): Sound? {
        val l = levels.getValue(side)
        val all = l.sum()
        if (all == 0) return null
        val heard = (0 until SILENCE).sumOf { l[it] }
        fun at(share: Double): Int { var left = heard * share; return -(0 until SILENCE).first { left -= l[it]; left <= 0 } }
        return if (heard == 0) Sound(-QUIETEST, -QUIETEST, 100) else Sound(at(.5), at(.05), (all - heard) * 100 / all)
    }

    /** Every event of the journal passes here: the counts of the voice and of the filter of thanks. */
    @Synchronized fun count(ev: String, fields: Array<out Pair<String, Any?>>) {
        fun of(name: String) = fields.firstOrNull { it.first == name }?.second
        if (!going) return
        when (ev) {
            "ru_voice_say" -> (of("how") as? String)?.let { if (it == "done") said++ else if (it.startsWith("error")) voiceErrors++ }
            "ru_voice_skip" -> unsaid++
            "phone_thanks" -> if (of("dropped") == true) thanksDropped++ else thanksLeft++
        }
    }

    @Synchronized fun queue(n: Int) { longestQueue = maxOf(longestQueue, n) }
    /** [blocks] of 100 ms. */
    @Synchronized fun behind(blocks: Int) { behindS = maxOf(behindS, blocks / 10.0) }
    @Synchronized fun lost() { lostS += .1 }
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
