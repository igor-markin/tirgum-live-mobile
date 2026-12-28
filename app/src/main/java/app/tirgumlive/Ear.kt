package app.tirgumlive

import android.content.Context
import app.tirgumlive.live.Heard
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
    external fun open(models: Long): Long
    external fun push(session: Long, x: FloatArray): ByteArray
    external fun finish(session: Long): ByteArray
    external fun close(session: Long)
    external fun lidLoad(lid: ByteArray, vad: ByteArray): Long
    external fun lidFree(lid: Long)
    external fun foreign(lid: Long, x: FloatArray): Float
}

/** The models of the recognizer on trial: tinyasr's Hebrew and its judge of the language spoken. */
class TinyAsr private constructor(private val asr: Long, private val lid: Long) {
    fun ear(): Ear = TinyEar({ NativeTinyAsr.open(asr) }, { s, x -> String(NativeTinyAsr.push(s, x)) }, { String(NativeTinyAsr.finish(it)) }, NativeTinyAsr::close)

    /** Russian or English was said, not Hebrew. On telephone sound it was wrong once in 158 pieces of Hebrew of 2 s, never in longer ones. */
    fun foreign(x: FloatArray) = x.size >= 2 * AudioInput.RATE && NativeTinyAsr.foreign(lid, x) >= SURE

    fun release() {
        NativeTinyAsr.free(asr)
        NativeTinyAsr.lidFree(lid)
    }

    companion object {
        private const val SURE = .8f
        /** The fast cores of a phone are few, and the translator needs them too. */
        private const val THREADS = 2

        fun load(context: Context): TinyAsr {
            fun file(path: String) = context.assets.open(path).use { it.readBytes() }
            val vad = file("asr/silero_vad.onnx")
            val asr = NativeTinyAsr.load(file("tinyasr/he.tzf"), vad, THREADS)
            return runCatching { TinyAsr(asr, NativeTinyAsr.lidLoad(file("tinyasr/tinylid.bin"), vad)) }.onFailure { NativeTinyAsr.free(asr) }.getOrThrow()
        }
    }
}

/** A session of tinyasr. It writes a sentence anew while the sentence goes on ([open]) and gives it for good when it ends. */
class TinyEar(private val new: () -> Long, private val push: (Long, FloatArray) -> String, private val finish: (Long) -> String,
              private val free: (Long) -> Unit) : Ear {
    private var session = new()
    private val tokens = mutableListOf<String>()
    private val times = mutableListOf<Float>()
    override var open: List<Heard> = emptyList(); private set
    override val ended get() = false

    override fun audio(x: FloatArray) = take(push(session, x))
    override fun flush() = take(finish(session)).also { open = emptyList() }
    override fun said() = Ear.Said(tokens.toTypedArray(), times.toFloatArray(), FloatArray(0))
    override fun restart() {
        free(session)
        session = new()
        tokens.clear()
        times.clear()
        open = emptyList()
    }
    override fun close() = free(session)

    private fun take(json: String): Boolean {
        if (json.isEmpty()) return false
        val events = JSONArray(json)
        for (i in 0 until events.length()) events.getJSONObject(i).let { e ->
            when (e.getString("type")) {
                "commit" -> for (w in words(e.optJSONArray("words"))) {
                    tokens += " " + w.text
                    times += w.end.toFloat()
                }
                "partial" -> open = words(e.optJSONArray("open")) + words(e.optJSONArray("tail"))
            }
        }
        return events.length() > 0
    }

    private fun words(a: JSONArray?): List<Heard> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }
        // «...» after the last word means «not finished»: the phrase may go on after the pause, so it is no sentence end
        .map { Heard(it.getString("text").trim().removeSuffix("...").removeSuffix("…"), it.getDouble("end")) }
        .filter { it.text.isNotBlank() }
}
