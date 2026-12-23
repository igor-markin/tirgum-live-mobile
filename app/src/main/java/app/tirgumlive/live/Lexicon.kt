package app.tirgumlive.live

/** The most frequent Hebrew words (assets/lex/he.txt): what a real word is. */
class Lexicon(private val words: Set<String>) {
    private fun known(word: String): Boolean {
        val w = word.lowercase()
        // Hebrew sticks ו ה ל ב מ ש כ to the front of a word
        return w in words || (1..2).any { i -> w.length - i >= 2 && w.take(i).all { it in PREFIXES } && w.substring(i) in words }
    }

    /** The share of real Hebrew words in `text` (1 with none to judge; numbers are no words). */
    fun hebrew(text: String): Double {
        val ws = WORD.findAll(text).map { it.value }.filter { w -> !w.all(Char::isDigit) }.toList()
        return if (ws.isEmpty() || words.isEmpty()) 1.0 else ws.count(::known).toDouble() / ws.size
    }

    companion object {
        private const val PREFIXES = "ובלמהשכ"
        private val WORD = Regex("[\\p{L}\\p{Nd}]+(?:['’][\\p{L}]+)?")
        val EMPTY = Lexicon(emptySet())

        fun parse(text: String) = Lexicon(text.lineSequence().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet())
    }
}

/**
 * Speech that is not Hebrew. The Hebrew recognizer writes Hebrew
 * letters whatever it hears; on Russian, Arabic or English few of its words are real ones and it is less sure of them.
 * Share of real words plus the mean log-probability of the tokens, below [BELOW], for [MIN_WORDS] words or more.
 *
 * Measured 20.12 on the Mac with the same model: 214 of 216 pieces of Russian speech (Common Voice, 6 s) found, 7 of 505
 * Hebrew sentences taken by mistake; 162 Hebrew phrases of calls: 3, all of them a button heard as
 * other words («אנא כי שוחט»). The share of real words alone found 53 % of the Russian at the same rate of mistakes.
 */
object NotHebrew {
    const val TEXT = "не иврит"
    const val MIN_WORDS = 3
    const val BELOW = -0.45

    /**
     * A short phrase of real words only is shown, with its doubt mark: on 23.12 «כמה זמן אתה בישראל?», heard right, was hidden. On the same
     * recordings: 210 of 216 pieces of Russian still found (214 before).
     */
    const val MIN_REAL_WORDS = 5

    /**
     * The limit right after a phrase that was Hebrew: people seldom change the language for one phrase, and badly heard Hebrew looks
     * the same («אוקיי, בוא ניכנס לאפדיה», a call of 23.12: five such phrases were hidden). On 16 hours of recordings, Hebrew that a larger
     * recognizer heard the same way: hidden 8 times of 1,528 (27 before). The second foreign phrase in a row has the usual limit.
     */
    const val BELOW_AFTER_HEBREW = -1.0

    fun judge(text: String, hebrew: Double, logProb: Double, afterHebrew: Boolean = false): Boolean =
        text.split(' ').count { it.isNotBlank() } >= (if (hebrew >= 1.0) MIN_REAL_WORDS else MIN_WORDS) &&
            hebrew + logProb < (if (afterHebrew) BELOW_AFTER_HEBREW else BELOW)
}
