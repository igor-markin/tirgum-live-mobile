package app.tirgumlive.live

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/**
 * A fixed gain with a peak limiter for the microphone, before the recognizer (0.35.0).
 *
 * A talk was recorded by the phone at -42.5 LUFS (speech is usually near -20). On that recording, +20 dB
 * with a limiter took the recognizer from 31.8 % to 30.6 % WER and 101 to 105 of 135 terms right, at almost no cost
 * (asr-candidates.md). Noise suppressors (RNNoise, DeepFilterNet3) made it worse: they cut the quiet consonants
 * and word endings the recognizer needs, so there is none here.
 *
 * The limiter has an instant attack and an exponential release: a sample that the gain would push past [ceiling] gets
 * just enough less gain to stay under it, and the gain then comes back to [gainDb] with time constant [releaseS].
 * Nothing is clipped.
 *
 * [whenQuiet]: only what is missing to a usual loudness is added, up to the full gain. On two meetings of 10 minutes (28.12) the fixed
 * +20 dB took a quiet one from 25.8 % to 22.5 % WER and a loud one from 9.0 % to 11.7 %. The loudness is that of the louder blocks: it
 * rises at once and falls slowly, so a pause does not bring the gain up.
 *
 * One instance per audio stream: it keeps the gain between chunks.
 */
class MicGain(gainDb: Double = 20.0, private val ceiling: Float = 0.97f, releaseS: Double = 0.05, private val rate: Int = 16000,
              private val whenQuiet: Boolean = false) {
    private val full = gainDb
    private var gain = 10.0.pow(gainDb / 20).toFloat()
    /** dB of the louder blocks so far. */
    private var level = USUAL - gainDb
    private val release = (1 - exp(-1.0 / (releaseS * rate))).toFloat()
    private var current = gain

    private fun measure(samples: FloatArray, n: Int) {
        var sum = 0.0
        for (i in 0 until n) sum += samples[i] * samples[i]
        val db = 10 * log10(sum / n + 1e-10)
        level = if (db > level) level + (db - level) * RISE else maxOf(db, level - FALL * n / rate)
        gain = 10.0.pow((USUAL - level).coerceIn(0.0, full) / 20).toFloat()
    }

    /** Applies the gain to `samples` (-1..1) in place. */
    fun process(samples: FloatArray, n: Int = samples.size) {
        if (whenQuiet && n > 0) measure(samples, n)
        for (i in 0 until n) {
            val x = samples[i]
            val a = abs(x)
            val most = if (a * gain <= ceiling) gain else ceiling / a
            val next = current + (gain - current) * release
            current = if (next < most) next else most
            samples[i] = x * current
        }
    }

    companion object {
        /** dB of the louder blocks of speech that needs no gain. */
        const val USUAL = -18.0
        /** Share of the way up that one block takes. */
        private const val RISE = .5
        /** dB a second on the way down. */
        private const val FALL = .5
    }
}
