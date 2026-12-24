package app.tirgumlive

import android.content.Context
import android.provider.CallLog

/** Who the other side of a talk in the history was: the phone's call log knows, the app keeps no number. */
object CallNames {
    /** A row of the call log: when it began to ring or to dial, how long it was talked, and the name or the number. */
    data class Logged(val date: Long, val seconds: Long, val who: String?)

    /** The log has no time of the answer, only the talk's length: it may have rung this long before. */
    private const val RING_MS = 60_000L
    /** A row may be dated a little after the translation began. */
    private const val LATE_MS = 30_000L
    /** The longest call looked for: the translation may be switched on hours after the call began. */
    private const val BEFORE_MS = 12 * 3_600_000L

    /**
     * The call a talk of [startMs]–[endMs] was in: the last one that had begun by then, was talked, and lasted to the talk's end.
     * Null when none did: a call of another app, or one the log does not have yet. Never the neighbour in its place.
     */
    fun pick(startMs: Long, endMs: Long, log: List<Logged>): Logged? {
        val end = maxOf(startMs, endMs)
        return log.filter { it.seconds > 0 && it.date <= startMs + LATE_MS && it.date + it.seconds * 1000 + RING_MS >= end }.maxByOrNull { it.date }
    }

    /** Not on the main thread of a screen being drawn: the log may be slow. */
    fun find(context: Context, s: History.Session): String? = runCatching {
        val rows = mutableListOf<Logged>()
        context.contentResolver.query(CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER),
            "${CallLog.Calls.DATE} BETWEEN ? AND ?", arrayOf((s.startMs - BEFORE_MS).toString(), (s.startMs + LATE_MS).toString()), null)?.use { c ->
            while (c.moveToNext()) rows += Logged(c.getLong(0), c.getLong(1),
                c.getString(2)?.takeIf { it.isNotBlank() } ?: c.getString(3)?.takeIf { it.isNotBlank() })
        }
        pick(s.startMs, s.endMs, rows)?.who
    }.onFailure { Trace.error("call_log", it) }.getOrNull()
}
