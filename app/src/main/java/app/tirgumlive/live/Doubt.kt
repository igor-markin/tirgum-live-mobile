package app.tirgumlive.live

/**
 * What the recognizer itself was unsure of. [words]: the places of the doubtful Hebrew words in the shown text; [phrase]: the
 * whole phrase is «? не точно».
 *
 * The bounds were chosen on recordings with checked transcripts (22.12: a phone menu, live phone and room speech, two talks). A word below
 * [WORD] was a wrong one in 71–87 % of the cases, a phrase below [PHRASE] had a wrong word in 88–97 %. About half of the badly
 * heard phrases stay unmarked: a phrase without the mark is not a promise.
 */
data class Doubt(val words: Set<Int> = emptySet(), val phrase: Boolean = false) {
    companion object {
        /** Mean log-probability of a word's tokens. */
        const val WORD = -1.5
        /** Mean of the words' means. */
        const val PHRASE = -1.0
        val NONE = Doubt()

        fun of(words: List<Word>): Doubt {
            val heard = words.indices.filter { words[it].tokens > 0 }
            if (heard.isEmpty()) return NONE
            fun sure(i: Int) = words[i].logProb / words[i].tokens
            val texts = words.map { it.text }
            // a menu option the app knows, or «please press», is spelled right by the rules: only its number can still be wrong
            val button = MenuWords.button(texts)
            // «please» and «press» stand within the last four words
            var from = if (button) texts.indexOfLast(MenuWords::lead).takeIf { it >= 0 && it >= texts.size - 4 } ?: texts.lastIndex else texts.size
            while (button && from > 0 && from > texts.size - 4 && MenuWords.lead(texts[from - 1])) from--
            val known = button && MenuPhrases.known(MenuWords.fix(texts.joinToString(" ")))
            val asked = heard.filter { i -> if (i >= from) MenuWords.isNumber(texts[i]) else !known }
            val low = asked.filter { sure(it) < WORD }.toSet()
            val body = asked.filter { it < from }
            return Doubt(low, low.any { it >= from } || body.isNotEmpty() && body.sumOf(::sure) / body.size < PHRASE)
        }
    }
}
