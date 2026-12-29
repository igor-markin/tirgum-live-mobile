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
 * Share of real words plus the mean log-probability of the tokens, below [BELOW], for [MIN_WORDS] words or more; a phrase of
 * real words only has a limit of its own ([REAL_WORDS_BELOW]).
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

    /**
     * The limit of the log-probability alone for a phrase of real words only, whatever came before it. In a quiet, far recording the
     * recognizer is unsure of nearly everything, and one hidden phrase made the next one easier to hide: 19 of 172 phrases of such a
     * talk (29.12) were hidden, 16 of them of real words only; with this limit 6 are. Public recordings, 3 s and 6 s, five in a row after a
     * Hebrew phrase: Russian still found 79 and 86 % (82 and 88 before), quiet with noise 54 and 70 % (59 and 74); quiet Hebrew hidden
     * by mistake 4.8 and 8.8 % (5.6 and 16.4). English is found badly with any limit: 12 and 14 % (14 and 16).
     */
    const val REAL_WORDS_BELOW = -2.1

    fun judge(text: String, hebrew: Double, logProb: Double, afterHebrew: Boolean = false): Boolean {
        val words = text.split(' ').count { it.isNotBlank() }
        return if (hebrew >= 1.0) words >= MIN_REAL_WORDS && logProb < REAL_WORDS_BELOW
        else words >= MIN_WORDS && hebrew + logProb < (if (afterHebrew) BELOW_AFTER_HEBREW else BELOW)
    }
}
