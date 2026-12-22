package app.tirgumlive.live

/** A word and the second of audio where it ends. */
class Heard(val text: String, val end: Double)

/** What a quicker, less exact recognizer has heard past the last word of the exact one: the pale end of the open phrase. */
object Tail {
    /** The two put the same word's end up to this far apart, seconds. */
    private const val SLACK = .1
    /** The exact recognizer is never this far behind: a word it has passed over by then was not one. */
    const val STALE = 2.2
    /** Share of letters that may differ in the same word heard by both. */
    private const val LIKE = .4

    /** The words of [quick] after [last], the exact recognizer's last word (null: none yet), at the second [now]. */
    fun after(last: Heard?, quick: List<Heard>, now: Double): List<Heard> {
        val new = quick.filter { it.end > now - STALE && (last == null || it.end > last.end + SLACK) }
        // the last exact word again, whole where the exact one is still being written
        return if (last != null && new.isNotEmpty() && same(last.text, new[0].text)) new.drop(1) else new
    }

    private fun letters(word: String) = word.filter { it.isLetterOrDigit() }

    private fun same(exact: String, quick: String): Boolean {
        val a = letters(exact)
        val b = letters(quick)
        if (a.isEmpty() || b.isEmpty()) return a == b
        return b.startsWith(a) || MenuWords.edits(a, b) <= maxOf(a.length, b.length) * LIKE
    }

    /** Words of a stream's tokens; [start]: the second where the stream began. */
    fun words(tokens: Array<String>, timestamps: FloatArray, start: Double): List<Heard> {
        val out = mutableListOf<Heard>()
        val text = StringBuilder()
        var end = 0.0
        fun flush() { if (text.isNotBlank()) out += Heard(text.toString(), end); text.clear() }
        for ((i, token) in tokens.withIndex()) {
            val piece = token.replace('▁', ' ').trim()
            val mark = LiveText.PUNCTUATION.matches(piece)
            if (!mark && (token.startsWith(" ") || token.startsWith("▁"))) flush()
            text.append(piece)
            if (!mark) end = start + (timestamps.getOrNull(i) ?: 0f) + .04
        }
        flush()
        return out
    }
}
