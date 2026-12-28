package app.tirgumlive

import app.tirgumlive.live.Heard
import app.tirgumlive.live.Tail
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import java.util.concurrent.LinkedBlockingQueue

/**
 * The draft ahead of the exact recognizer: the same model in chunks of 0.64 s instead of 1.28 s hears a word sooner and is
 * wrong a little more often. Its words are only shown, pale, after those of the exact one, and never get into a card
 * or the history. It has a thread of its own: a slow phone loses the draft and nothing else.
 * Without a [recognizer] the words come from the exact one itself ([heard]): tinyasr shows what it is still writing.
 */
class Ahead(private val recognizer: OnlineRecognizer?, private val translate: (String) -> String?, private val changed: () -> Unit) {
    private sealed interface Job {
        class Sound(val x: FloatArray) : Job
        /** A new stream, from this second of the audio. */
        class Fresh(val start: Double, val turn: Int) : Job
        data object Text : Job
        data object Stop : Job
    }

    private val jobs = LinkedBlockingQueue<Job>()
    /** What was heard since the last pause. */
    @Volatile var words: List<Heard> = emptyList(); private set
    /** The Russian of a Hebrew text of the phrase `id`. */
    class Draft(val id: Int, val he: String, val ru: String)
    @Volatile var draft: Draft? = null; private set
    @Volatile private var wanted: Pair<Int, String>? = null
    /** Counts the pauses: words of a stream before the last one are dropped. */
    @Volatile private var turn = 0
    @Volatile private var fed = false
    /** It listens now. */
    val on: Boolean get() = fed && !off
    /** The phone does not keep up: no draft until the session's end. */
    @Volatile var off = false; private set

    private val worker = Thread(::work, "ahead").apply { start() }

    /** 100 ms of audio that begin at the second [at]. Not [on]: nobody looks at the screen, or the phone is hot. */
    fun audio(x: FloatArray, at: Double, on: Boolean) {
        if (off) return
        if (!on) { if (fed) { fed = false; clear() }; return }
        if (!fed) { fed = true; fresh(at) }
        if (recognizer == null) return
        if (jobs.size > BEHIND) {
            off = true
            clear()
            jobs.clear()
            Trace.event("phone_ahead", "off" to "behind")
            changed()
            return
        }
        jobs += Job.Sound(x)
    }

    /** The words past the exact ones, when they are not of this class's own hearing. The caller shows them. */
    fun heard(now: List<Heard>) { if (on) synchronized(this) { words = now } }

    /** A pause has ended the phrase; the next one begins at the second [at]. */
    fun pause(at: Double) { if (fed && !off) fresh(at) }

    private fun clear() { synchronized(this) { turn++; words = emptyList() } }

    private fun fresh(at: Double) {
        clear()
        if (recognizer != null) jobs += Job.Fresh(at, turn)
    }

    /** Asks for the Russian of [he], the open phrase [id]; it comes as [draft]. Only the newest is translated. */
    fun want(id: Int, he: String) {
        if (off || wanted == id to he) return
        wanted = id to he
        jobs += Job.Text
    }

    private fun work() {
        var stream = recognizer?.createStream("")
        var start = 0.0
        var mine = 0
        try {
            while (true) when (val job = jobs.take()) {
                is Job.Fresh -> { stream?.release(); stream = recognizer?.createStream(""); start = job.start; mine = job.turn }
                is Job.Sound -> if (recognizer != null && stream != null) {
                    stream.acceptWaveform(job.x, AudioInput.RATE)
                    var decoded = false
                    while (recognizer.isReady(stream)) { recognizer.decode(stream); decoded = true }
                    if (decoded) {
                        val r = recognizer.getResult(stream)
                        val now = Tail.words(r.tokens, r.timestamps, start)
                        val new = synchronized(this) { mine == turn && now.map { it.text } != words.map { it.text } && true.also { words = now } }
                        if (new) changed()
                    }
                }
                Job.Text -> {
                    // the sound first: a newer text may be on its way
                    val (id, he) = wanted ?: continue
                    if (draft?.let { it.id == id && it.he == he } == true) continue
                    draft = Draft(id, he, translate(he) ?: continue)
                    changed()
                }
                Job.Stop -> return
            }
        } catch (e: Throwable) {
            off = true
            Trace.error("phone_ahead", e)
        } finally { stream?.release() }
    }

    /** The models may be freed when this returns. */
    fun close() {
        off = true
        jobs.clear()
        jobs += Job.Stop
        worker.join()
    }

    companion object {
        /** Blocks of 100 ms that may wait: 1.5 s, past which the draft is no sooner than the exact text. */
        const val BEHIND = 15
    }
}
