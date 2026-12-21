package app.tirgumlive.live

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/** How loud each 100 ms of the last half minute was, for telling speech from a quiet room. */
class Loudness {
    /** Of a stretch: `over`, its loud part (the 90th percentile) over the noise of the room, dB; `voiced`, seconds of speech in it. */
    class Of(val over: Double, val voiced: Double)

    private val db = DoubleArray(KEEP) { DIGITAL }
    private var n = 0

    @Synchronized fun add(x: FloatArray) {
        var e = 0.0
        for (v in x) e += v.toDouble() * v
        db[n++ % KEEP] = max(DIGITAL, 20 * log10(sqrt(e / max(1, x.size)) + 1e-9))
    }

    /** `from`..`to`: seconds on the audio clock; null when that is no longer kept. */
    @Synchronized fun of(from: Double, to: Double): Of? {
        val a = max(0, (from / STEP).toInt())
        val b = minOf(n, (to / STEP).toInt() + 1)
        if (b <= a || a < n - KEEP) return null
        val part = DoubleArray(b - a) { db[(a + it) % KEEP] }.apply { sort() }
        // the room: the quiet fifth of the last 15 s, without a line that is switched off (zeros)
        val last = (max(0, n - FLOOR) until n).map { db[it % KEEP] }.filter { it > ZERO }.sorted()
        val floor = if (last.isEmpty()) ZERO else at(last.toDoubleArray(), .2)
        return Of(at(part, .9) - floor, STEP * part.count { it > max(VOICE_DB, floor + OVER) })
    }

    private fun at(sorted: DoubleArray, share: Double): Double {
        val x = share * (sorted.size - 1)
        val i = x.toInt()
        return if (i + 1 >= sorted.size) sorted[i] else sorted[i] + (x - i) * (sorted[i + 1] - sorted[i])
    }

    private companion object {
        const val STEP = .1
        const val KEEP = 400
        const val FLOOR = 150
        const val DIGITAL = -90.0
        const val ZERO = -85.0
        const val VOICE_DB = -50.0
        const val OVER = 8.0
    }
}

/**
 * «תודה רבה» that nobody said. The recognizer makes it up where there is no speech (21.12): once in 10 s of digital silence, and 18
 * of the 32 phrases it wrote in 5 minutes of an empty hall's hum. A phrase of nothing but thanks is dropped when its sound hardly
 * rises over the room, or rises a little, is shorter than a word and the recognizer doubts it. On the Pixel 12 of the 13 on that hum
 * go and the one real «תודה» of a 10-minute talk stays; synthetic thanks 15 dB over the hum all stay, at 10 dB 21 of 23. Other
 * quiet phrases stay: a far speaker's real ones look the same.
 * The server has the same check with a second hearing (invented.py).
 */
object MadeUp {
    private val THANKS = setOf("תודה", "רבה", "מאוד", "לכם", "לך")
    private val LETTERS = Regex("[^א-ת ]")

    fun onlyThanks(he: String): Boolean {
        val words = LETTERS.replace(he, " ").split(' ').filter { it.isNotEmpty() }
        return ("תודה" in words || "רבה" in words) && words.all { it in THANKS }
    }

    /** [logProb]: how sure the recognizer is ([Card.logProb]); 0: not known. */
    fun thanks(he: String, sound: Loudness.Of?, logProb: Double = 0.0): Boolean =
        sound != null && onlyThanks(he) && (sound.over < 8 || sound.over < 11 && sound.voiced < .45 && logProb < -1.2)
}
