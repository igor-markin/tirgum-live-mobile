package app.tirgumlive.live

/**
 * The final translation of a settled phrase by a language model (Gemma 4 E4B on the phone, «Точный»): the prompt, and
 * what of the answer may replace Bergamot's text. Port of the Mac's final_mt.py and phrases._take_mt.
 */
object FinalText {
    private const val ASK = "Translate the following text into Russian. Note that you must ONLY output the translated result " +
        "without any additional explanation:\n\n"

    /** The user turn: the dictionary's terms found in the phrase go first, as reference translations. */
    fun prompt(he: String, terms: List<Pair<String, String>>): String =
        (if (terms.isEmpty()) "" else "Reference the following translations:\n" +
            terms.joinToString("") { (a, b) -> "$a translates to $b\n" } + "\n") + ASK + he.trim()

    /** The dictionary's names and terms said in [he], with their Russian. */
    fun terms(he: String): List<Pair<String, String>> =
        (SharedTerms.pairs(he) + Terms.vocabulary.heard(he)).distinctBy { it.first }

    /** At most this many tokens of an answer (measured: enough for every phrase of the test set). */
    fun maxTokens(he: String) = minOf(256, he.length * 3 / 2 + 24)

    /** Numbers written in digits, «23 000» and «23,000» as one. */
    private fun figures(text: String) =
        Regex("\\d+").findAll(Regex("(?<=\\d)[\\s\u00a0\u202f,.](?=\\d{3}(?!\\d))").replace(text, "")).map { it.value }.toList()

    /** Why the model's answer is not taken; "" when it is. */
    fun refused(he: String, ru: String): String {
        val h = he.split(' ').count { it.isNotBlank() }
        val r = ru.split(' ').count { it.isNotBlank() }
        val said = figures(he).groupingBy { it }.eachCount()
        return when {
            !LiveText.saysSomething(ru) -> "empty"
            LiveText.hasHebrew(ru) -> "hebrew"
            r > 3 * h + 4 || r * 3 < h -> "length"
            NumberGuard.check(he, ru).isNotEmpty() -> "numbers"
            figures(ru).groupingBy { it }.eachCount().any { (d, n) -> n > (said[d] ?: 0) } -> "numbers"
            else -> ""
        }
    }

    /** The text that is shown as final, and why the model's was not taken ("" when it was). */
    class Taken(val ru: String, val why: String)

    /**
     * [answer] is the model's, [source] the Hebrew it was given (numbers said in words are digits there), [draft]
     * Bergamot's text; [polish] the genders and greetings of a call.
     */
    fun take(he: String, source: String, draft: String, answer: String?, polish: (String) -> String = { it }): Taken {
        val first = answer?.trim()?.substringBefore('\n')?.trim().orEmpty()
        refused(source, first).let { if (it.isNotEmpty()) return Taken(draft, it) }
        var ru = RudeGuard.clean(he, polish(first)).first
        if (LiveSettings.weekdays) ru = WeekdayGuard.fix(he, ru).first
        ru = LiveText.balanceQuotes(ru.split(" ")).joinToString(" ")
        // a phrase cut at a pause has no full stop of its own, as Bergamot's
        if (draft.isNotEmpty() && ru.endsWith(".") && !LiveText.SENTENCE.containsMatchIn(draft) && !LiveText.SENTENCE.containsMatchIn(he.trim()))
            ru = ru.dropLast(1)
        val why = when {
            !LiveText.saysSomething(ru) -> "empty"
            he.split(' ').size >= 3 && ru.split(' ').size < .6 * draft.split(' ').size -> "short"
            !mismatches(he, draft).containsAll(mismatches(he, ru)) -> "mismatch"
            else -> ""
        }
        return if (why.isEmpty()) Taken(ru, "") else Taken(draft, why)
    }

    private fun mismatches(he: String, ru: String): Set<String> {
        if (ru.isEmpty()) return emptySet()
        val (_, days) = WeekdayGuard.fix(he, ru, ru.length + 1)      // nothing replaced, all reported
        return (NumberGuard.check(he, ru).map { "${it.kind} ${it.number}" } + days.filter { it.kind != WeekdayGuard.ORDER }.map { "${it.kind} ${it.ru.ifEmpty { it.he }}" } +
            WeekdayGuard.relativeDays(he, ru).map { "extra ${it.second}" }).toSet()
    }
}
