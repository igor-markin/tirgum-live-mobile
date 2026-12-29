package app.tirgumlive.live

/**
 * The voice is too far from the microphone: it hardly rises over the noise of the room and the recognizer doubts most of what it
 * writes. Then its words are guesses, and only a phone that lies closer helps. Judged over the last [LAST] phrases, so that one bad
 * phrase says nothing; a room where nobody speaks has no phrases and gives no hint. Not for two threads at once.
 *
 * Recordings run on the Mac, 29.12, with the same recognizer: on a quiet, noisy talk the hint came after 52 s and was shown 58 % of the
 * time, 8 % in a clearer part before it; in two clear talks, a hall's hum, noise and silence never; in four others 1 to 14 %. In a
 * lecture heard worse than that talk, 91 %. The doubt does most of the work: a talk without pauses hides the noise of the room, and `over`
 * is small there however loud the voice is. With 4 phrases the words made up in the hum brought the hint.
 */
class FarVoice {
    private class Phrase(val end: Double, val over: Double, val logProb: Double)

    private val last = ArrayDeque<Phrase>()
    var far = false
        private set

    /** A phrase is over. [end]: on the audio clock; [over]: [Loudness.Of.over]; [logProb]: [Card.logProb]. Returns [far]. */
    fun phrase(end: Double, words: Int, over: Double, logProb: Double): Boolean {
        if (words < WORDS) return far
        last.addLast(Phrase(end, over, logProb))
        while (last.size > LAST) last.removeFirst()
        return look(end)
    }

    /** The clock went on: what was said long ago does not count. */
    fun look(now: Double): Boolean {
        while (last.isNotEmpty() && now - last.first().end > KEEP_S) last.removeFirst()
        if (last.isEmpty()) far = false
        if (last.size < LAST) return far
        val over = last.map { it.over }.sorted().let { (it[(LAST - 1) / 2] + it[LAST / 2]) / 2 }
        val sure = last.sumOf { it.logProb } / LAST
        far = if (far) over < OVER + OVER_BACK && sure < SURE + SURE_BACK else over < OVER && sure < SURE
        return far
    }

    /** The phone may lie elsewhere now. */
    fun reset() { last.clear(); far = false }

    companion object {
        const val WORDS = 2
        const val LAST = 8
        const val KEEP_S = 60.0
        /** dB over the room, the median. */
        const val OVER = 13.0
        /** The mean log-probability. */
        const val SURE = -1.25
        /** The hint goes only when it is better by this much: it must not blink. */
        const val OVER_BACK = 2.0
        const val SURE_BACK = .15
    }
}
