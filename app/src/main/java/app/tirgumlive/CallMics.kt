package app.tirgumlive

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/**
 * Which of several microphones hears the other side best, 100 ms at a time. The phones differ in what microphones they have and in which
 * channel each comes, so nothing is assumed about them.
 *
 * A microphone's score is how far the speech rises over its own noise, averaged over the last [KEEP] blocks with speech in any of them. It
 * counts up to [CAP] dB only: the owner's own voice is far over that in every microphone, so it does not pull the choice to the one at his
 * mouth, while the quiet voice from the earpiece tells them apart. On recordings of a Pixel 10 Pro XL (a real call at the ear, and a call
 * played by the earpiece and by the speaker at several volumes) the choice settled in 0 to 4 s, and 36 s of the owner's voice did not move it.
 */
class BestMic(private val n: Int, start: Int = -1) {
    /** The one to listen to now. */
    var best = if (start in 0 until n) start else -1
        private set
    private val levels = ArrayDeque<DoubleArray>()
    private val over = ArrayDeque<DoubleArray>()
    private var speech = 0
    val scores get() = DoubleArray(n) { c -> if (over.isEmpty()) 0.0 else over.sumOf { it[c] } / over.size }

    /** [db]: the level of every microphone in the band of speech, [EMPTY] or less for one that gives nothing. */
    fun hear(db: DoubleArray): Int {
        levels.addLast(db.copyOf()); if (levels.size > LOOK) levels.removeFirst()
        val now = DoubleArray(n) { c ->
            val own = levels.map { it[c] }.filter { it > EMPTY }.sorted()
            if (db[c] <= EMPTY || own.isEmpty()) 0.0 else db[c] - own[(own.size - 1) / 10]
        }
        if (now.max() >= SPEECH) {
            over.addLast(DoubleArray(n) { now[it].coerceIn(0.0, CAP) }); if (over.size > KEEP) over.removeFirst()
            speech++
        }
        val alive = (0 until n).filter { c -> levels.takeLast(DEAD).any { it[c] > EMPTY } }
        if (alive.isEmpty()) return best.coerceAtLeast(0)
        val s = scores
        if (best !in alive) best = if (over.size >= ENOUGH) alive.maxBy { s[it] } else alive.maxBy { db[it] }
        else if (over.size >= ENOUGH) {
            val other = alive.maxBy { s[it] }
            if (s[other] - s[best] >= (if (speech <= FIRST) EARLY else MARGIN)) best = other
        }
        return best
    }

    companion object {
        /** dB: nothing at all, not even noise. */
        const val EMPTY = -110.0
        private const val SPEECH = 10.0
        private const val CAP = 20.0
        /** Blocks the noise is looked for in. */
        private const val LOOK = 100
        private const val KEEP = 100
        /** Blocks with speech before the first choice by it. */
        private const val ENOUGH = 5
        /** For the first blocks with speech a small difference is enough, then a clear one. */
        private const val FIRST = 30
        private const val EARLY = 1.0
        private const val MARGIN = 3.0
        /** Blocks of nothing after which a microphone is not listened to. */
        private const val DEAD = 10
    }
}

/** Interleaved [channels] at 48 kHz into one at 16 kHz: the one [BestMic] chooses, passing from one to another within a block. */
class MicChooser(private val channels: Int, start: Int = -1) {
    val mic = BestMic(channels, start)
    private val bands = List(channels) { Band() }
    private var last = -1
    /** Samples in a row in which every microphone gave nothing. */
    var empty = 0
        private set

    /** [buf]: [frames] frames at 48 kHz. Returns the samples written to [out]. */
    fun take(buf: ShortArray, frames: Int, out: ShortArray): Int {
        val k = FACTOR; val n = frames / k
        if (n == 0) return 0
        val x = List(channels) { c -> MicCheck.down(if (buf.size == n * k * channels) buf else buf.copyOf(n * k * channels), channels, c, k) }
        empty = if (x.all { c -> c.all { it == 0.toShort() } }) empty + n else 0
        val to = mic.hear(DoubleArray(channels) { bands[it].level(x[it]) })
        val from = if (last < 0) to else last
        for (i in 0 until n) out[i] = if (from == to) x[to][i] else (x[from][i] + (x[to][i] - x[from][i]) * (i + 1f) / n).toInt().toShort()
        last = to
        return n
    }

    /** The level of 300 to 3400 Hz, what a phone call carries: the phone's own hum is below. */
    private class Band {
        private val high = Cut(300.0, true); private val low = Cut(3400.0, false)
        fun level(x: ShortArray): Double {
            var s = 0.0
            for (v in x) { val y = low.next(high.next(v / 32768.0)); s += y * y }
            // the filter rings on for a moment after the sound has gone
            return if (x.all { it == 0.toShort() }) BestMic.EMPTY else maxOf(10 * log10(s / x.size + 1e-12), BestMic.EMPTY + 1)
        }
    }

    /** A second-order Butterworth filter. */
    private class Cut(hz: Double, high: Boolean) {
        private val w = 2 * PI * hz / AudioInput.RATE; private val a = sin(w) / 1.4142; private val k = (if (high) 1 + cos(w) else 1 - cos(w)) / 2 / (1 + a)
        private val b1 = if (high) -2 * k else 2 * k; private val a1 = -2 * cos(w) / (1 + a); private val a2 = (1 - a) / (1 + a)
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun next(x: Double): Double { val y = k * x + b1 * x1 + k * x2 - a1 * y1 - a2 * y2; x2 = x1; x1 = x; y2 = y1; y1 = y; return y }
    }

    companion object { const val FACTOR = 48000 / AudioInput.RATE }
}

/**
 * All the phone's microphones in one record during a call, and of them the one that hears the other side best (the speakerphone trial).
 * At the ear the usual microphone, the bottom one, is the farthest from the earpiece: on a real call with a Pixel 10 Pro XL the recognizer
 * got 33 % of the words wrong by it and 18 % by the best one. One record and not one for each: with a second record open the phone left
 * all channels but the first empty.
 */
@SuppressLint("MissingPermission")
class CallMics private constructor(private val am: AudioManager, private val record: AudioRecord, private val channels: Int) : AudioInput {
    private val chooser = MicChooser(channels, heard)
    private var buf = ShortArray(0)
    private var closed = false
    @Volatile override var silenced = false
        private set
    override val label get() = chooser.mic.best.let { if (it < 0) "🎙 выбираю микрофон из $channels" else "🎙 сам выбрал микрофон ${it + 1} из $channels" }
    private val watcher = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) { look(configs) }
    }

    private fun look(configs: List<AudioRecordingConfiguration>) {
        configs.firstOrNull { it.clientAudioSessionId == record.audioSessionId }?.let { silenced = it.isClientSilenced }
    }

    override fun read(out: ShortArray): Int {
        val size = out.size * MicChooser.FACTOR * channels
        if (buf.size != size) buf = ShortArray(size)
        val got = record.read(buf, 0, size)
        if (got < 0) { Trace.event("mic_read", "error" to got); return -1 }
        val before = chooser.mic.best
        val n = chooser.take(buf, got / channels, out)
        val best = chooser.mic.best
        if (best != before) { heard = best; Trace.event("call_mic", "mic" to best + 1, "of" to channels, "scores" to chooser.mic.scores.joinToString(" ") { "%.1f".format(java.util.Locale.US, it) }) }
        // no sound at all, and not because Android silenced the app: this phone does not give so many at once
        if (chooser.empty >= EMPTY_S * AudioInput.RATE && !silenced) { Trace.event("call_mic", "empty" to channels); most = channels - 1; return -1 }
        return n
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { am.unregisterAudioRecordingCallback(watcher) }
        runCatching { record.stop() }
        record.release()
    }

    companion object {
        private const val MOST = 3
        private const val EMPTY_S = 2
        /** How many to ask for, and the one chosen last: for the next opening in this call, after a pause or a change of the route. */
        @Volatile private var most = MOST
        @Volatile private var heard = -1

        /** The next call starts anew. */
        fun forget() { most = MOST; heard = -1 }

        /** Three microphones, or two; null when the phone gives neither. */
        fun open(am: AudioManager): CallMics? {
            for (c in most downTo 2) {
                val r = record(c)
                if (r == null) { Trace.event("call_mic", "refused" to c); continue }
                val mics = CallMics(am, r, c)
                am.registerAudioRecordingCallback(mics.watcher, null)
                runCatching { r.startRecording() }.onFailure { Trace.error("mic_start", it) }
                if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    mics.look(am.activeRecordingConfigurations)
                    Trace.event("call_mic", "open" to c, "frames" to r.bufferSizeInFrames)
                    return mics
                }
                mics.close()
            }
            return null
        }

        /** As many seconds of buffer as the phone gives, up to the ten of [MicInput]. Only VOICE_RECOGNITION is heard during a call. */
        private fun record(channels: Int): AudioRecord? {
            val f = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48000)
            // every phone knows stereo; more has no name, only numbers
            if (channels == 2) f.setChannelMask(AudioFormat.CHANNEL_IN_STEREO) else f.setChannelIndexMask((1 shl channels) - 1)
            for (seconds in listOf(10, 4, 1)) {
                val r = runCatching {
                    AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION).setAudioFormat(f.build())
                        .setBufferSizeInBytes(48000 * 2 * channels * seconds).build()
                }.getOrNull() ?: continue
                if (r.state == AudioRecord.STATE_INITIALIZED && r.channelCount == channels) return r
                r.release()
            }
            return null
        }
    }
}

/** [inner] until [over]: then it ends, and the session opens the input for what goes on now. */
class Until(private val inner: AudioInput, private val over: () -> Boolean) : AudioInput by inner {
    override fun read(out: ShortArray): Int = if (over()) -1 else inner.read(out)
}
