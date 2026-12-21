package app.tirgumlive

/** Why «Точный» was given up for the rest of a session, with its numbers (for the report). */
sealed interface ExactOff {
    /** [missed] of the last [of] phrases kept their draft: the model was late, a newer phrase came first, or it failed. */
    data class Slow(val missed: Int, val of: Int) : ExactOff
    data object Memory : ExactOff
    data class Heat(val status: Int) : ExactOff
    data class NotLoaded(val error: String) : ExactOff
}

/**
 * Says when a phone does not keep up with «Точный». Each phrase's [Finals] result comes to [phrase], the phone's memory and heat
 * to [health]; both return the reason to go back to «Быстрый», or null. One thread. A good phone misses hardly any phrase, so more
 * than half of the last [WINDOW] is no accident.
 */
class ExactWatch {
    private val last = ArrayDeque<Boolean>()
    private var firstMs = -1L
    private var low = 0

    fun reset() { last.clear(); firstMs = -1; low = 0 }

    /** [why] as in [app.tirgumlive.live.FinalText.Taken]. An answer turned down for its text came in time: the phone keeps up. */
    fun phrase(why: String, nowMs: Long): ExactOff? {
        if (why == "skipped" || why == "fast") return null       // never asked of the model
        if (firstMs < 0) firstMs = nowMs
        last += why == "late" || why == "behind" || why.startsWith("error")
        if (last.size > WINDOW) last.removeFirst()
        val enough = last.size >= PHRASES || last.size >= PHRASES_SLOW && nowMs - firstMs >= SLOW_MS
        val missed = last.count { it }
        return if (enough && missed * 2 > last.size) ExactOff.Slow(missed, last.size) else null
    }

    /** Every [CHECK_MS]: Android says it is [lowMemory] (twice in a row, a moment is nothing), and its thermal status. */
    fun health(lowMemory: Boolean, thermal: Int): ExactOff? {
        low = if (lowMemory) low + 1 else 0
        return when {
            low >= 2 -> ExactOff.Memory
            thermal >= HOT -> ExactOff.Heat(thermal)
            else -> null
        }
    }

    companion object {
        const val WINDOW = 10
        const val PHRASES = 5
        /** A slow talk: three phrases are enough once a minute has passed. */
        const val PHRASES_SLOW = 3
        const val SLOW_MS = 60_000L
        const val CHECK_MS = 10_000L
        /** PowerManager.THERMAL_STATUS_SEVERE. */
        const val HOT = 3
    }
}
