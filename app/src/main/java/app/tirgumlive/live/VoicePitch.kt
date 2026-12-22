package app.tirgumlive.live

import kotlin.math.max
import kotlin.math.sqrt

/**
 * The other side's gender by the pitch of the voice; port of the server's voice_pitch.py. The median fundamental
 * frequency of the voiced 40 ms frames, by autocorrelation in 70–350 Hz: men speak at about 85–155 Hz, women at about
 * 165–255 Hz. Between [LOW] and [HIGH] it says nothing.
 */
object VoicePitch {
    private const val RATE = 16000
    private const val FRAME = 640
    const val LOW = 145.0
    const val HIGH = 160.0
    private const val MIN_FRAMES = 10
    private const val LAG_MIN = RATE / 350
    private const val LAG_MAX = RATE / 70

    /** The median pitch in Hz of 16 kHz mono audio, or null with less than 0.4 s of voice in it. */
    fun hz(a: FloatArray): Double? {
        val n = a.size / FRAME
        if (n == 0) return null
        val rms = DoubleArray(n) { f -> var e = 0.0; for (i in f * FRAME until (f + 1) * FRAME) e += a[i].toDouble() * a[i]; sqrt(e / FRAME + 1e-12) }
        val loud = max(rms.max() * .1, 1e-3)
        val got = ArrayList<Double>()
        val x = DoubleArray(FRAME)
        val ac = DoubleArray(LAG_MAX)
        for (f in 0 until n) {
            if (rms[f] <= loud) continue
            var mean = 0.0
            for (i in 0 until FRAME) mean += a[f * FRAME + i]
            mean /= FRAME
            var zero = 0.0
            for (i in 0 until FRAME) { x[i] = a[f * FRAME + i] - mean; zero += x[i] * x[i] }
            if (zero <= 0) continue
            var best = LAG_MIN
            for (lag in LAG_MIN until LAG_MAX) {
                var s = 0.0
                for (i in 0 until FRAME - lag) s += x[i] * x[i + lag]
                ac[lag] = s
                if (s > ac[best]) best = lag
            }
            if (ac[best] / zero < .45) continue   // not periodic enough: unvoiced or noise
            // an octave error: half the lag nearly as strong means the true period is the shorter one
            val half = best / 2
            if (half >= LAG_MIN && ac[half] > .8 * ac[best]) best = half
            got += RATE.toDouble() / best
        }
        if (got.size < MIN_FRAMES) return null
        got.sort()
        return if (got.size % 2 == 1) got[got.size / 2] else (got[got.size / 2 - 1] + got[got.size / 2]) / 2
    }

    /** "m", "f" or null. */
    fun gender(hz: Double?): String? = when {
        hz == null -> null
        hz < LOW -> "m"
        hz > HIGH -> "f"
        else -> null
    }
}

/**
 * A pause by loudness, as on the server (xl_worker.Pause): speech is louder than [VOICE_DB] and 8 dB over a slow noise
 * floor; `seconds` of anything else after speech end the phrase.
 */
class EnergyPause(private val seconds: Double) {
    private var floor = -90.0
    private var silence = 0.0
    private var spoke = false

    /** One chunk of 16 kHz audio (100 ms); true when the pause is long enough now. */
    fun step(x: FloatArray): Boolean {
        var e = 0.0
        for (v in x) e += v.toDouble() * v
        val level = 20 * kotlin.math.log10(sqrt(e / max(1, x.size)) + 1e-9)
        floor = if (level < floor) level else floor + .02 * (level - floor)
        if (level > max(VOICE_DB, floor + 8)) { silence = 0.0; spoke = true } else silence += x.size / 16000.0
        return spoke && silence >= seconds - 1e-6
    }

    /** Something was said since the last [reset]. */
    val heard: Boolean get() = spoke

    /** The phrase ended: the next pause needs speech before it. */
    fun reset() { spoke = false }

    private companion object { const val VOICE_DB = -50.0 }
}

/**
 * A button pressed in a phone menu ends the phrase it answers: the menu falls silent for about half a second and goes on
 * with another list, too soon for [EnergyPause]. So for [WINDOW] s after a press the first quiet of [QUIET] s is an end.
 */
class KeyCut {
    private val pause = EnergyPause(QUIET)
    private var left = 0.0
    /** A press waits for that quiet. */
    val waits: Boolean get() = left > 0

    /** One chunk of audio, [pressed] with it; true when the phrase ends here. Without speech before the press nothing is cut. */
    fun step(x: FloatArray, pressed: Boolean): Boolean {
        val quiet = pause.step(x)
        if (pressed) left = if (pause.heard) WINDOW else 0.0
        if (left <= 0) return false
        left -= x.size / 16000.0
        if (quiet) left = 0.0
        return quiet
    }

    /** The phrase ended, by this or by a pause. */
    fun reset() { pause.reset(); left = 0.0 }

    private companion object { const val QUIET = .3; const val WINDOW = 2.0 }
}
