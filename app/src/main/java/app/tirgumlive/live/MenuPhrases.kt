package app.tirgumlive.live

/**
 * The options of a health fund's phone menu, told by likeness. The recognizer writes the same recording differently in
 * every call («לביטוחים המשלימים» came as «לביטוחים הנוסלמים»), so a list of what it wrote never ends. What stands before
 * «press N» is compared with the options letter by letter; a close one is given to the translator spelled right. Only the
 * translator's text: the shown Hebrew and the button's number stay as heard.
 */
object MenuPhrases {
    private val OPTIONS = listOf(
        "להצטרפות למכבי, לביטוחים המשלימים, או רישום תינוק",
        "למוקד זימון תורים, פריסת שירותים ושעות פעילות",
        "למוקד המידע",
        "לפעולות עצמאיות, ללא צורך בהמתנה לנציג, בנושא פתיחת כרטיס, אישורי מחלה, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארמה",
        "למוקד התפתחות הילד",
        "למוקדי ייעוץ רפואי ומרשמים",
        "להזמנת תרופות במשלוח",
        "לחברות בקבוצה אסותא, מכבי דנט, מכבי טבעי או בית בלב",
        "למעבר לחברת נטלי, לצורך הזמנת רופא לביקור בית",
        "לרכישת ביטוח חו\"ל או קבלת מידע בנושא ביטוח חו\"ל",
        "לחזרה לתפריט קודם",
        "לשמיעה חוזרת",
    ).map(::Option)

    private class Option(val text: String) {
        val words = text.split(" ").map(::letters)
        val all = words.joinToString("")
        /** The word each letter belongs to. */
        val wordOf = words.flatMapIndexed { i, w -> List(w.length) { i } }
    }

    /** At most this share of an option's letters, and this many letters, may differ. */
    private const val SHARE = .25
    private const val MOST = 8
    /** And of one word's letters: another word in its place («לתפריט ראשי» for «קודם») is another option. */
    private const val WORD_SHARE = .55

    private const val FINALS = "ךםןףץ"
    private const val PLAIN = "כמנפצ"
    private fun letters(text: String) = buildString {
        for (c in text) if (c in 'א'..'ת') append(FINALS.indexOf(c).let { if (it < 0) c else PLAIN[it] })
    }

    private val PRESS = Regex("^(.*?)((?:[,.;:]?\\s+(?:אנא|נא|יש))?[,.;:]?\\s+(?:הקישו|לחצו|להקיש)[\\s-]+(?:כוכבית|סולמית|[0-9]{1,2}).*)$")
    /** «חדש.» (new) is said before some options. */
    private val NEW = Regex("^חדש[.,]?\\s+")

    /** [text] as [MenuWords.fix] left it, the option before its button spelled right. */
    fun fix(text: String): String {
        val m = PRESS.matchEntire(text) ?: return text
        val new = NEW.find(m.groupValues[1])?.value.orEmpty()
        val option = closest(m.groupValues[1].drop(new.length)) ?: return text
        return (if (new.isEmpty()) "" else "חדש. ") + option + m.groupValues[2]
    }

    /** [text] (after [MenuWords.fix]) is one of the options with its button. */
    fun known(text: String): Boolean = PRESS.matchEntire(text)?.let { closest(NEW.replace(it.groupValues[1], "")) } != null

    /** The option these words are, or null. */
    fun closest(said: String): String? {
        val heard = letters(said)
        return OPTIONS.mapNotNull { o -> distance(heard, o)?.let { it to o.text } }.minByOrNull { it.first }?.second
    }

    /** How many letters differ, or null when it is too many, in all or in one word. */
    private fun distance(heard: String, o: Option): Int? {
        val n = heard.length
        val m = o.all.length
        val most = minOf(MOST, (m * SHARE).toInt())
        if (kotlin.math.abs(n - m) > most) return null
        val d = Array(n + 1) { i -> IntArray(m + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
        for (i in 1..n) for (j in 1..m)
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (heard[i - 1] == o.all[j - 1]) 0 else 1)
        if (d[n][m] > most) return null
        val wrong = IntArray(o.words.size)
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            val same = i > 0 && j > 0 && heard[i - 1] == o.all[j - 1]
            if (i > 0 && j > 0 && d[i][j] == d[i - 1][j - 1] + (if (same) 0 else 1)) {
                if (!same) wrong[o.wordOf[j - 1]]++
                i--; j--
            } else if (j > 0 && d[i][j] == d[i][j - 1] + 1) {
                wrong[o.wordOf[j - 1]]++
                j--
            } else {
                wrong[o.wordOf[minOf(j, m - 1)]]++
                i--
            }
        }
        return if (wrong.indices.any { wrong[it] > o.words[it].length * WORD_SHARE }) null else d[n][m]
    }
}
