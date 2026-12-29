package app.tirgumlive

import android.content.Context
import app.tirgumlive.live.Heard
import app.tirgumlive.live.LiveText
import app.tirgumlive.live.MenuWords
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import org.json.JSONArray

/** A recognizer's one stream, from a pause to the next: sound in, Hebrew out. All calls come from one thread. */
interface Ear {
    /** Tokens as sherpa-onnx gives them (a space before a new word), only ever added to; seconds from the stream's start. */
    class Said(val tokens: Array<String>, val times: FloatArray, val logProbs: FloatArray)

    /** 100 ms of sound; true when more of it was decoded. */
    fun audio(x: FloatArray): Boolean
    /** The recognizer itself says that the phrase is over. */
    val ended: Boolean
    /** Everything it still holds is decoded now; true when that brought anything. */
    fun flush(): Boolean
    fun said(): Said
    /** What may still change, after the words of [said]; null: this one has none, the draft comes from [Ahead]'s own model. */
    val open: List<Heard>? get() = null
    /** A new stream. */
    fun restart()
    fun close()
}

/** The recognizer of the app: zipformer2 of ivrit.ai. */
class ZipEar(private val recognizer: OnlineRecognizer) : Ear {
    private var stream = recognizer.createStream("")

    private fun decode(): Boolean {
        var decoded = false
        while (recognizer.isReady(stream)) { recognizer.decode(stream); decoded = true }
        return decoded
    }

    override fun audio(x: FloatArray): Boolean { stream.acceptWaveform(x, AudioInput.RATE); return decode() }
    override val ended get() = recognizer.isEndpoint(stream)
    /** The 1.28 s chunk the model still holds. */
    override fun flush(): Boolean { stream.acceptWaveform(FloatArray((1.3 * AudioInput.RATE).toInt()), AudioInput.RATE); return decode() }
    override fun said() = recognizer.getResult(stream).let { Ear.Said(it.tokens, it.timestamps, it.ysProbs) }
    override fun restart() { stream.release(); stream = recognizer.createStream("") }
    override fun close() = stream.release()
}

/** JNI bridge to tinyasr (cpp/tinyasr_jni.cpp), only in a build with -Ptinyasr. */
object NativeTinyAsr {
    init { System.loadLibrary("tinyasr_jni") }

    external fun load(asr: ByteArray, vad: ByteArray, threads: Int): Long
    external fun free(models: Long)
    /** [hints]: words to expect, UTF-8; empty: none. */
    external fun open(models: Long, hints: ByteArray, strength: Float): Long
    external fun push(session: Long, x: FloatArray): ByteArray
    external fun finish(session: Long): ByteArray
    external fun close(session: Long)
    external fun lidLoad(lid: ByteArray, vad: ByteArray): Long
    external fun lidFree(lid: Long)
    /** The likelier of Russian and English in [x], a space and its words, UTF-8: an array of them as JSON on each line; empty: no speech. */
    external fun other(models: Long, lid: Long, x: FloatArray): ByteArray
    external fun foreign(lid: Long, x: FloatArray): Float
}

/** The models of the recognizer on trial: tinyasr's Hebrew and its judge of the language spoken. */
class TinyAsr private constructor(private val asr: Long, /** Russian and English. */ private val enru: Long, private val lid: Long) {
    /** [menus]: a phone menu may be heard, and the words it presses buttons with are expected. */
    fun ear(menus: Boolean): Ear = TinyEar({ NativeTinyAsr.open(asr, if (menus) HINTS else ByteArray(0), HINT) }, { s, x -> String(NativeTinyAsr.push(s, x)) }, { String(NativeTinyAsr.finish(it)) }, NativeTinyAsr::close)

    /** Russian or English was said, not Hebrew. On telephone sound it was wrong once in 158 pieces of Hebrew of 2 s, never in longer ones. */
    fun foreign(x: FloatArray) = x.size >= 2 * AudioInput.RATE && NativeTinyAsr.foreign(lid, x) >= SURE

    /** The language, "ru" or "en", and what was said: for sound that is not Hebrew ([foreign]). */
    fun other(x: FloatArray): Pair<String, String>? =
        String(NativeTinyAsr.other(enru, lid, x)).takeIf { it.isNotEmpty() }?.let { it.substringBefore(' ') to words(it.substringAfter(' ')) }

    fun release() {
        NativeTinyAsr.free(asr)
        NativeTinyAsr.free(enru)
        NativeTinyAsr.lidFree(lid)
    }

    companion object {
        private const val SURE = .8f
        private val HINTS = MenuWords.HINTS.toByteArray()
        /** 19 menu recordings: 24.3 % word errors for 30.1. At 4 it is 21.2, but in a quiet meeting it made up 30 words of a menu; at 3, 5. */
        private const val HINT = 3f
        /** The fast cores of a phone are few, and the translator needs them too. */
        private const val THREADS = 2

        /** The text of a recording's pieces. */
        fun words(json: String) = json.lines().filter { it.isNotBlank() }.flatMap { l -> JSONArray(l).let { a -> List(a.length()) { a.getJSONObject(it).getString("text") } } }.joinToString(" ")

        fun load(context: Context): TinyAsr {
            fun file(path: String) = context.assets.open(path).use { it.readBytes() }
            val vad = file("asr/silero_vad.onnx")
            val asr = NativeTinyAsr.load(file("tinyasr/he.tzf"), vad, THREADS)
            var enru = 0L
            return runCatching {
                enru = NativeTinyAsr.load(file("tinyasr/en-ru-uk.tzf"), vad, THREADS)
                TinyAsr(asr, enru, NativeTinyAsr.lidLoad(file("tinyasr/tinylid.bin"), vad))
            }.onFailure { NativeTinyAsr.free(asr); NativeTinyAsr.free(enru) }.getOrThrow()
        }
    }
}

/**
 * A session of tinyasr. It writes a sentence anew while the sentence goes on ([open]) and gives it for good when it ends, but only by
 * a full stop, and then only when the LAST full stop it wrote is old enough: a menu read without a pause («…, press 5, …») came two and
 * three items at once, up to 17 s late (28.12). So a phrase that ended in [open] and stays as written is given here, sooner ([ready]).
 */
class TinyEar(private val new: () -> Long, private val push: (Long, FloatArray) -> String, private val finish: (Long) -> String,
              private val free: (Long) -> Unit) : Ear {
    private var session = new()
    private val tokens = mutableListOf<String>()
    private val times = mutableListOf<Float>()
    override var open: List<Heard> = emptyList(); private set
    override val ended get() = false
    /** Seconds of sound this session has had. */
    private var clock = 0.0
    /** The words of [open] that were decoded with what follows them; the rest is a first guess. */
    private var sure: List<Heard> = emptyList()
    /** For each of [sure]: since when it and all before it are written the same. */
    private var since: List<Double> = emptyList()
    /** The last word given before the session itself gave it. */
    private var given: Heard? = null

    override fun audio(x: FloatArray): Boolean {
        clock += x.size.toDouble() / AudioInput.RATE
        val news = take(push(session, x))
        return ready() || news
    }
    override fun flush() = take(finish(session)).also { open = emptyList() }
    override fun said() = Ear.Said(tokens.toTypedArray(), times.toFloatArray(), FloatArray(0))
    override fun restart() {
        free(session)
        session = new()
        tokens.clear()
        times.clear()
        open = emptyList()
        sure = emptyList()
        since = emptyList()
        given = null
        clock = 0.0
    }
    override fun close() = free(session)

    private fun take(json: String): Boolean {
        if (json.isEmpty()) return false
        val events = JSONArray(json)
        for (i in 0 until events.length()) events.getJSONObject(i).let { e ->
            when (e.getString("type")) {
                "commit" -> fresh(words(e.optJSONArray("words"))).forEach(::give)
                "partial" -> {
                    val now = fresh(words(e.optJSONArray("open")))
                    val same = now.zip(sure).takeWhile { (a, b) -> bare(a.text) == bare(b.text) }.size
                    since = List(now.size) { if (it < same) since[it] else clock }
                    sure = now
                    open = now + (if (now.isEmpty()) fresh(words(e.optJSONArray("tail"))) else words(e.optJSONArray("tail")))
                }
            }
        }
        return events.length() > 0
    }

    private fun give(w: Heard) {
        tokens += " " + w.text
        times += w.end.toFloat()
    }

    /** Gives the phrases of [sure] that are over: a menu's button or a full stop, written the same for [SAME] s, or just old words ([OLD]). */
    private fun ready(): Boolean {
        val n = sure.indices.lastOrNull { i ->
            clock - since[i] >= OLD_SAME && clock - sure[i].end >= OLD || clock - since[i] >= SAME && (clock - sure[i].end >= AFTER && button(i) || i < sure.size - 1 && clock - sure[i].end >= SURE && LiveText.SENTENCE.containsMatchIn(sure[i].text))
        }?.plus(1) ?: return false
        sure.take(n).forEach(::give)
        given = sure[n - 1]
        open = open.drop(n)
        sure = sure.drop(n)
        since = since.drop(n)
        return true
    }

    /** The word at [i] is the number of a button; one without its subject, «אנא הקישו שש», only when more is said after it. */
    private fun button(i: Int): Boolean {
        val said = sure.take(i + 1).map { it.text }
        return MenuWords.enabled && (MenuWords.button(said) || i < sure.size - 1 && MenuWords.buttonAlone(said.dropLast(1) + (said.last().trimEnd(',', '.') + ","))) && !MenuWords.starOpen(said)
    }

    /** Without the words that were given already; their times move a little when they are written anew. */
    private fun fresh(words: List<Heard>): List<Heard> {
        val g = given ?: return words
        return words.dropWhile { it.end <= g.end + MOVED || it.end <= g.end + 3 * MOVED && bare(it.text) == bare(g.text) }
    }

    private fun bare(s: String) = s.filter { it.isLetterOrDigit() }

    private fun words(a: JSONArray?): List<Heard> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }
        // «...» after the last word means «not finished»: the phrase may go on after the pause, so it is no sentence end
        .map { Heard(it.getString("text").trim().removeSuffix("...").removeSuffix("…"), it.getDouble("end")) }
        .filter { it.text.isNotBlank() }

    /**
     * Seconds, chosen on a call's menu of 80 s and 81 read sentences: a phrase comes 3.4 s after its end at most instead of 17, and no
     * word of the read ones changed. With [SAME] .3 a button «7» was given as «72».
     */
    private companion object {
        /** A word heard this long ago is given without waiting for a full stop or a button, when it stays as written for [OLD_SAME] s:
         *  read sentences waited 21 s at most, now 8, and 6 words of 1339 differ. */
        const val OLD = 6.0
        const val OLD_SAME = 2.0
        /** Sound past a button. */
        const val AFTER = .7
        /** Sound past a full stop, and a word after it: the model likes to end what it has heard so far with a full stop. */
        const val SURE = 1.5
        const val SAME = .6
        /** How far a word's time moves when it is written anew. */
        const val MOVED = .15
    }
}
