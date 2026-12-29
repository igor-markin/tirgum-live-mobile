package app.tirgumlive.live

/**
 * Phone menus: «… הקישו 2». Port of the desktop's menu_words.py.
 *
 * The telephone band makes the recognizer write «הקישו» (press) and the «אנא» (please) before it as
 * other words; the translator then invents («ответьте на сообщение 2»). [fix] replaces them for the
 * translator only and writes the button's number as a digit, word for word: the count of words stays,
 * the shown Hebrew stays. [button] says that a menu phrase ends here: after the number.
 */
object MenuWords {
    private const val EDGE = ".,?!…:;\""
    private val DIGITS: Map<String, String> = buildMap {
        listOf("אפס", "אחת אחד", "שתיים שתים שניים", "שלוש שלושה", "ארבע ארבעה", "חמש חמישה חמיש", "שש שישה",
            "שבע שבעה", "שמונה", "תשע תשעה").forEachIndexed { digit, words ->
            for (word in words.split(" ")) put(word, digit.toString())
        }
    }
    private val NUMBERS = DIGITS.keys + setOf("כוכבית", "סולמית")
    private val PRESS = setOf("קישו", "כישו", "קיישו", "כיישו", "הקיישו", "הקייסו", "הכישו", "הכיישו",
        "הקישוב")   // «אנא הקישוב כוכב»: a phone menu
    // «הקיש», «הקישום» («אנה הקיש ארבעה» → «Анна нажала четыре»).
    private val NEAR = setOf("הקישור", "הקיישור", "הקישוש", "קישוש", "הקשוש", "קישור", "כישור", "הקיש", "הקישום", "קישום",
        "קישוק", "הקישוק", "הקיששור")   // «אנא קישוק כוכבית אחת»: a phone menu
    /** «הקישו» and the number heard as one word. */
    private val GLUED: Map<String, String> = buildMap {
        // each number said right after the «ו» of «הקישו», whole or without its first letters: «אנא קישומש, ומעבר לחברת…» lost its 5,
        // and the next item came in the same card (a health fund's menu, 21.12)
        for ((number, tails) in mapOf(
            "אפס" to "אפס פס", "אחת" to "אחת חת", "שתיים" to "שתיים שתים תיים תים", "שלוש" to "שלוש לוש",
            "ארבע" to "ארבע רבע ארבעה", "חמש" to "חמש מש חמיש", "שבע" to "שבע", "שמונה" to "שמונה מונה", "תשע" to "תשע",
        )) for (t in tails.split(" ")) for (press in listOf("הקישו", "קישו")) put(press + t, number)
    }
    // «ההנאה הקישו 2» (the pleasure, press 2): a phone menu (0.25.1)
    private val PLEASE = setOf("אנה", "אנאה", "ענה", "הענה", "אמא", "אימא", "אנהג", "ההנאה",
        "הנר",   // «הנר קישו שמונה»: «нажмите свечу»
        "מאנה", "נאנה")   // «מאנה הקיש ארבעה», «נאנה הקיש ארבעה»: a phone menu
    private val SPLIT = mapOf(
        "שו" to setOf("כי", "קי", "הקי"),
        // «ההנהג ישו אחת» (the driver Jesus one → «водитель Иисус»): a phone menu (0.25.1)
        "ישו" to setOf("הענק", "ענק", "אנהג", "ההנהג", "הנהג"),
        "ישוע" to setOf("הענק", "ענק", "אנהג"),
        // a phone menu: «ה-K שהוא 0», «ענקי שהוא אחת», «אנארקי שהוא שמונה».
        "שהוא" to setOf("ה-K", "ענקי", "הענקי", "אנארקי", "הנארקי", "הנרקי", "הענק", "ענק"),
    )
    /** «אנא הקישו» and the number heard as two words: «הענק ישועת» (a phone menu). */
    private val SPLIT_GLUED = mapOf("ישועת" to "אחת", "ישוחת" to "אחת")
    // «הקישו» and the other ways menus say it: «לחצו», «בחרו», and the singular («לחץ», «בחר»).
    // Not «הקש»: it also dictates a phone number («הקש אפס חמש ארבע», desktop cases).
    private val VERBS = setOf("הקישו", "להקיש", "הקישי", "לחצו", "לחץ", "לחצי", "בחרו", "בחר", "בחרי")
    private val STAR = setOf("כוכבית", "סולמית")
    /** The first word of «אנא הקישו N» as the recognizer writes it, not the short everyday pieces («כי», «ענק»). */
    private val LEAD = PLEASE + setOf("אנא", "נא", "אנאקי", "אנארקי", "ענקי", "הענקי", "ה-Q", "ה-Q0") + PRESS + NEAR + VERBS +
        GLUED.keys + SPLIT_GLUED.keys
    private val SIX = Regex("ה?קישוש+י*ש+")
    /**
     * A menu's «ל» («for») heard as another prefix, only before the word that follows it in menus: «בשירות בשפה
     * העברית» for «לשירות בשפה העברית», «כפעולות עצמאיות» for «לפעולות עצמאיות» (a phone menu).
     */
    private val FOR = mapOf(
        "בשירות" to ("לשירות" to "בשפה"), "ושירות" to ("לשירות" to "בשפה"),
        "כפעולות" to ("לפעולות" to "עצמאיות"),
        "בפעולות" to ("לפעולות" to "עצמאיות"),
    )
    private val PRESS_THEN = Regex("ה?קישו(\\p{L}{2,})")
    /** The number that the end of a word after «הקישו» sounds like: «הקישוטשה» (a call, 28.12) is «הקישו תשע»; or null. */
    private fun gluedByEar(word: String): String? = PRESS_THEN.matchEntire(word)?.let { SOUNDS[sound(it.groupValues[1])] }
    /** The consonants that are heard; ט and ת are one sound. */
    private fun sound(s: String) = s.filter { it !in "אהעוי" }.replace('ט', 'ת').replace('ם', 'מ')
    /** Not the 6: «קישוש» is «press» alone more often ([SIX]). */
    private val SOUNDS = listOf("אפס", "אחת", "שתיים", "שלוש", "ארבע", "חמש", "שבע", "שמונה", "תשע").associateBy { sound(it) }
    private val JOINED = Regex("(\\S+?)-(\\S+)")
    private val TWO_DIGITS = Regex("[0-9]{1,2}")

    @Volatile var enabled = true

    private val BUTTON_AHEAD = "(?=\\s+(?:[0-9]{1,2}|" + (DIGITS.keys + setOf("כוכבית", "סולמית")).sorted().joinToString("|") + ")(?![\\p{L}]))"
    /** A digit as menus say it, in the feminine: «איש אחד», one man, is no button. */
    private const val BUTTON_SAID = "[0-9]|אפס|אחת|שתיים|שתים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע"
    private const val WORD_START = "(?<![\\p{L}\\-])"
    /**
     * Whole menu words heard as other words, which the word by word pass does not see (a phone menu;
     * the log review, П1–П5). Only these exact forms; some change the count of words.
     */
    private val HEARD = listOf(
        // «הקישו כוכבית3»: the star and its digit written as one word
        Regex("(?<!\\p{L})(כוכבית|סולמית)(?=[0-9])") to "$1 ",
        // The server's forms since (menu_words.py): phone menus, only before a button
        Regex(WORD_START + "אנא,? כי שהוא" + BUTTON_AHEAD) to "אנא הקישו",
        // a call, 22.12: «ענה ה-K שהוא 2» → «ответьте, нажмите 2», «אנא כיי שהוא 8» → «пожалуйста, 8», «הלאה כישוש שמונה» → «далее как новая восьмерка»
        Regex(WORD_START + "(?:(?:אנא|אנה|ענה),? )?(?:ה-K|כיי|ענהי|הכי) שהוא" + BUTTON_AHEAD) to "אנא הקישו",
        Regex(WORD_START + "(?:(?:אנא|אנה|ענה|הלאה),? )?ה?כישוש" + BUTTON_AHEAD) to "אנא הקישו",
        // a call, 22.12: «אנא, כי 6» → «пожалуйста, что 6», «הלאה, כי שוב 8» → «далее, что ещё раз 8», «הנה רק אישור שמונה», «אנא קישוטי שעה» («украшения»)
        Regex(WORD_START + "(?:אנא|אנה|ענה|הלאה),? כי(?: שוב)?" + BUTTON_AHEAD) to "אנא הקישו",
        // a call, 22.12 17:51: «אנה כישו שתי, כפעולות…», the 2 without its end; not «הקישו שתי ספרות», two digits
        Regex(WORD_START + "(ה?[קכ]י?ישו) שתי(?=[,.])") to "$1 שתיים",
        Regex(WORD_START + "הנה רק אישור" + BUTTON_AHEAD) to "אנא הקישו",
        Regex(WORD_START + "(?:אנא|אנה|ענה),? ה?קישוטי שעה(?![\\p{L}])") to "אנא הקישו תשע",
        // a call, 22.12: «לשירות בשפה העברית, אנא תשוחת» («for service in Hebrew, please press 1»); no such word
        Regex(WORD_START + "(?:אנא|אנה|ענה),? תשוחת(?![\\p{L}])") to "אנא הקישו אחת",
        // a call, 23.12: «בשירות בשפה העברית, אנא קישור.» («please, a link»): the number was not heard, so none is written
        Regex(WORD_START + "אנא,? קישור(?=[.,]?$)") to "אנא הקישו",
        // the same call: «ללא צורך דם טענה לנציג» («blood»), without waiting for a clerk
        Regex(WORD_START + "צורך דם טענה לנציג") to "צורך בהמתנה לנציג",
        Regex(WORD_START + "(נא|אנא),? ל[הע]קישנית(?![\\p{L}])") to "$1 להקיש שנית",
        Regex(WORD_START + "(נא|אנא),? להקי(?= שנית(?![\\p{L}]))") to "$1 להקיש",
        // a call, 28.12: «מידע בנושא ביטוח חו״ל, אנא שבע, לפעולות…» («please, seven»): «press» was not heard at all
        Regex("(?<=, )(אנא),? (" + BUTTON_SAID + ")(?=[,.](?:\\s|$))") to "$1 הקישו $2",
        // another menu says «נא להקיש» (a call to the National Insurance, 28.12): «נעלה את איש אחת» («we raise one man»), «נעלי עקיש 2» («shoes»)
        Regex(WORD_START + "נעל(?:י?ה|י)?,? (?:את )?(?:[אהע]?קיש|כ?איש)(?=\\s+(?:" + BUTTON_SAID + "|כוכבית|סולמית)(?![\\p{L}0-9]))") to "נא להקיש",
        // the same menu, a call of 29.12: «נע להקיש, 9» («move a click»), «נא להקיז' 3», and «נא להקיף שמונה,» (to go round), «נא להגיש 1.» (to submit):
        // these two are words of their own, so only when nothing is counted after the number
        Regex(WORD_START + "(?:נע|נא),? (?:לה ?[קכ]יש|להקיז['׳’]?),?" + BUTTON_AHEAD) to "נא להקיש",
        Regex(WORD_START + "(?:נע|נא),? (?:להקיף|להגיש),?(?=\\s+(?:" + BUTTON_SAID + ")(?:[,.](?:\\s|$)|$))") to "נא להקיש",
        Regex(WORD_START + "למידה כללי(?= בנושא(?!\\p{L}))") to "למידע כללי",
        Regex(WORD_START + "ענק אישור" + BUTTON_AHEAD) to "אנא הקישו",
        Regex(WORD_START + "ה?קיש ש?הוא" + BUTTON_AHEAD) to "הקישו",
        Regex(WORD_START + "לה [קכ]יש" + BUTTON_AHEAD) to "להקיש",
    )

    /**
     * «אנא הקישו» told by likeness: every call brings a new spelling («ענק יישוב», «אנארקישוב», «אנא קישוק»). The skeleton is the
     * consonants that stay: א ה ע ו י fall out, כ and ג are ק. «Please press» is then נ (or נק, נרק: «ענק», «אנארקי») and קש.
     * Used only before a button's number.
     */
    private fun skeleton(word: String) = buildString {
        for (c in word) when (c) {
            'א', 'ה', 'ע', 'ו', 'י', '-', '\'' -> {}
            'כ', 'ך', 'ג' -> append('ק')
            else -> append(c)
        }
    }
    private val SKELETON_PLEASE = Regex("[נמ]?נ(?:ר?ק)?")
    private val SKELETON_PRESS = Regex("ק+ש[בקרת]?")
    private val SKELETON_REST = Regex("ק*ש[בקרת]?")   // after «ענק», which has taken the ק
    private val SKELETON_ONE = Regex("[נמ]?נר?ק+ש[בקרת]?")
    private val ONE_WORD = Regex("(?:אנ|ענ|נא|נע|הענ|הנע|הנא|מאנ).{3,}")
    /** «אני אקיש 2» (I will press), «הנה» (here is): not «please». */
    private val NOT_PLEASE = setOf("אני", "אנו", "הנה", "נו", "נוי", "עונה", "עוני", "עונג", "עניי",
        "נוגע", "אנכי", "נועה", "נעה", "יונה", "ינאי", "נאה")
    private val PRESSES = listOf("הקישו", "קישו", "הקישי", "לחצו", "להקיש")
    /** Two letters from «הקישו», and a word of its own after «please»: ask, listen, look for, put… */
    private val OTHER_ASKS = setOf("בקשו", "הקדישו", "הקשיבו", "דרשו", "חפשו", "הישארו", "המשיכו", "השאירו", "הגיעו", "חדשו", "הקשו",
        "הלבישו", "הרישמו", "פרשו", "גרשו", "כבשו", "לבשו", "רכשו", "הפרישו", "הדגישו",
        "להגיש", "להקיף",
        "עכשיו", "שוב")

    /** `please` and `press`, two words before a button's number, are «אנא הקישו» as heard. */
    private fun pleasePress(please: String, press: String): Boolean {
        if (please in NOT_PLEASE || please.removePrefix("ו") in NOT_PLEASE || press in DIGITS || press in OTHER_ASKS || press in VERBS) return false
        val lead = skeleton(please)
        val said = skeleton(press)
        if (SKELETON_PLEASE.matches(lead) && (if ('ק' in lead) SKELETON_REST else SKELETON_PRESS).matches(said)) return true
        // after a clear «please»: a letter off, or two while the ש inside is heard («אנא קחו 2», take two, is not a button)
        if (please !in PLEASE && please != "אנא" && please != "נא") return false
        val off = PRESSES.minOf { edits(press, it) }
        return off <= 1 || off == 2 && press.length >= 4 && press.indexOf('ש') > 0
    }

    /** Letters added, lost, changed or swapped with the next one. */
    internal fun edits(a: String, b: String): Int {
        val d = Array(a.length + 1) { i -> IntArray(b.length + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
        for (i in 1..a.length) for (j in 1..b.length) {
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    private fun core(word: String) = word.trim { it in EDGE }
    private fun tail(word: String) = word.substring(word.trimEnd { it in EDGE }.length)
    private fun number(word: String) = core(word) in NUMBERS || TWO_DIGITS.matches(core(word))

    fun fix(text: String): String {
        val words = HEARD.fold(text) { t, (re, to) -> re.replace(t, to) }.split(" ")
        val out = words.toMutableList()
        for ((i, word) in words.withIndex()) {
            val core = core(word)
            // «אנא קישוק כוכב שלוש»: the star without its end
            val beforeNumber = i + 1 < words.size && (number(words[i + 1]) || core(words[i + 1]) == "כוכב")
            val before = if (i > 0 && tail(words[i - 1]).let { it.isEmpty() || it == "," }) core(words[i - 1]) else ""
            val joined = JOINED.matchEntire(core)
            var press = core == "הקישו"
            if (core in PRESS || core in NEAR && beforeNumber) {
                out[i] = "הקישו" + if (beforeNumber) "" else tail(word)
                press = true
            } else if (joined != null && joined.groupValues[1].let { it in PRESS || it in NEAR } && number(joined.groupValues[2])) {
                out[i] = "הקישו-${joined.groupValues[2]}" + tail(word)
                press = true
            } else if (core in GLUED) {
                out[i] = "הקישו-" + GLUED.getValue(core) + tail(word)
                press = true
            } else if (gluedByEar(core) != null) {
                out[i] = "הקישו-" + gluedByEar(core) + tail(word)
                press = true
            } else if (SIX.matches(core)) {
                out[i] = "הקישו-שש" + tail(word)
                press = true
            } else if (core == "להקי" && beforeNumber) {
                out[i] = "להקיש"
            } else if (beforeNumber && i > 0 && core(words[i - 1]) in (SPLIT[core] ?: emptySet())) {
                out[i - 1] = "אנא"
                out[i] = "הקישו"
            } else if (core in SPLIT_GLUED && i > 0 && core(words[i - 1]) in SPLIT.getValue("ישו")) {
                out[i - 1] = "אנא"
                out[i] = "הקישו-" + SPLIT_GLUED.getValue(core) + tail(word)
            }
            else if (!press && beforeNumber && before.isNotEmpty() && pleasePress(before, core)) {
                out[i - 1] = "אנא"
                out[i] = "הקישו"
            } else if (!press && beforeNumber && ONE_WORD.matches(core) && SKELETON_ONE.matches(skeleton(core))) {
                out[i] = "הקישו"
            } else if (!press && core !in GLUED) GLUED.keys.firstOrNull { core.endsWith(it) && SKELETON_PLEASE.matches(skeleton(core.removeSuffix(it))) }?.let {
                out[i] = "הקישו-" + GLUED.getValue(it) + tail(word)
            }
            FOR[core]?.let { (to, next) ->
                if (i + 1 < words.size && core(words[i + 1]) == next) out[i] = word.replace(core, to)
            }
            if (press && i > 0 && core(words[i - 1]) in PLEASE && out[i - 1] == words[i - 1]) {
                out[i - 1] = "אנא" + tail(words[i - 1])
            }
        }
        for (i in out.indices) {
            val word = out[i]
            val core = core(word)
            if (i > 0 && core in DIGITS && core(out[i - 1]) in VERBS) {
                out[i] = word.replace(core, DIGITS.getValue(core))
            } else if (i > 1 && core in DIGITS && core(out[i - 1]) in STAR && core(out[i - 2]) in VERBS) {
                out[i] = word.replace(core, DIGITS.getValue(core))   // «הקישו כוכבית אחת»: the button is *1
            } else if (i > 0 && core == "כוכב" && core(out[i - 1]) in VERBS) {
                out[i] = word.replace(core, "כוכבית")   // «אנא הקישוב כוכב»: a phone menu
            } else if (core.startsWith("הקישו-") && core.substring(6) in DIGITS) {
                out[i] = word.replace(core, "הקישו-" + DIGITS.getValue(core.substring(6)))
            }
        }
        return out.joinToString(" ")
    }

    /** «בכל עת ניתן להקיש כוכבית לחזרה לתפריט ראשי או…» («at any time you may press…»): the button is said before what it is for. */
    private val SUBJECT_AFTER = Regex("^(?:בכל (?:עת|שלב|רגע|זמן),? )?(?:ניתן|אפשר|תוכלו|ביכולתכם) (?:להקיש|ללחוץ) ")

    /** So far only that and its number; the items after it are buttons as ever. */
    private fun openerOnly(said: List<String>) = SUBJECT_AFTER.find(said.joinToString(" "))?.let { it.value.trim().split(" ").size == said.size - 1 } == true

    /** The button of that opener («תוכלו להקיש 0 למענה אנושי…»), or null. */
    fun opener(words: List<String>): Char? {
        val said = fix(words.joinToString(" "))
        return SUBJECT_AFTER.find(said)?.let { said.substring(it.range.last + 1).split(" ") }?.takeIf { it.size > 1 }?.let { digit(it[0]) }
    }

    /** Whether the last of these words is the number of a menu button, with its subject before it. */
    fun button(words: List<String>): Boolean {
        var said = fix(words.joinToString(" ")).split(" ")
        if (openerOnly(said)) return false
        // «… הקישו כוכבית 1»: the star and its digit
        if (said.size >= 4 && number(said.last()) && core(said[said.size - 2]) in STAR && core(said[said.size - 3]) in VERBS) said = said.dropLast(1)
        if (said.size >= 3 && number(said.last()) && core(said[said.size - 2]) in VERBS) {
            return said.subList(0, said.size - 2).any { core(it) !in setOf("אנא", "יש", "נא") }
        }
        val joined = Regex("הקישו-(\\S+)").matchEntire(core(said.last()))
        return joined != null && number(joined.groupValues[1]) && said.size >= 2
    }

    /** These words end with «הקישו כוכבית» and nothing after it: its digit may still follow («הקישו כוכבית 1»). */
    fun starOpen(words: List<String>): Boolean {
        val said = fix(words.joinToString(" ")).split(" ")
        if (openerOnly(said)) return false
        return said.size >= 2 && core(said.last()) in STAR && tail(said.last()).isEmpty() && core(said[said.size - 2]) in VERBS
    }

    /** These words are only a button, «אנא הקישו 6,»: its subject was said before it, so it ends its card. */
    fun buttonAlone(words: List<String>): Boolean {
        val said = fix(words.joinToString(" ")).split(" ").filter { it.isNotEmpty() }.dropWhile { core(it) in setOf("אנא", "נא") }
        if (said.isEmpty() || tail(said.last()).isEmpty() || !number(said.last())) return false
        if (said.size == 1) return core(said[0]).startsWith("הקישו-")
        return core(said[0]) in VERBS && said.drop(1).all(::number) && said.size <= 3
    }

    /** Whether a word may begin «אנא הקישו N»: «please» or «press», as heard. */
    fun lead(word: String): Boolean {
        val core = core(word)
        if (core in LEAD || SIX.matches(core)) return true
        if (core !in NOT_PLEASE && core.length >= 2 && (SKELETON_PLEASE.matches(skeleton(core)) || ONE_WORD.matches(core) && SKELETON_ONE.matches(skeleton(core)))) return true
        val first = JOINED.matchEntire(core)?.groupValues?.get(1) ?: return false
        return first in PRESS || first in NEAR || first in VERBS
    }

    /** Whether these words already say «press» (after [fix]). */
    fun hasPress(words: List<String>): Boolean =
        fix(words.joinToString(" ")).split(" ").any { core(it) in VERBS || core(it).startsWith("הקישו-") }

    /** Whether a word is a button's number: a digit, «כוכבית» or «סולמית». */
    fun isNumber(word: String): Boolean = number(word)

    /** Whether a word is a digit as said or written («אחת», «1»). */
    fun digitWord(word: String): Boolean = core(word).let { it in DIGITS || TWO_DIGITS.matches(it) }

    /** Whether this word (after [fix]) says «press»: «הקישו», «לחצו», «בחרו»… */
    fun isVerb(word: String): Boolean = core(word) in VERBS

    /** The button of a number word after [fix]: '0'..'9', '*', '#', or null: «12» is not one key. */
    fun digit(word: String): Char? {
        val w = core(word).substringAfter("הקישו-")
        if (TWO_DIGITS.matches(w)) return w.singleOrNull()
        return when (w) {
            "כוכבית" -> '*'
            "סולמית" -> '#'
            else -> DIGITS[w]?.first()
        }
    }

    /** `said` (after [fix]) has «כוכבית 1» at [star]: two keys, so no one button. */
    fun starAndDigit(said: List<String>, star: Int): Boolean =
        star in said.indices && core(said[star]) in STAR && star + 1 < said.size && tail(said[star]).isEmpty() && digitWord(said[star + 1])

    /**
     * The button said first, its subject after: «הקישו 1 למוקד המידע». The index of the number word after [fix],
     * or -1. Only at the start (after «אנא»), with at least one word of subject after it.
     */
    fun buttonFirst(words: List<String>): Int {
        val said = fix(words.joinToString(" ")).split(" ")
        var i = 0
        while (i < said.size && core(said[i]) in setOf("אנא", "נא", "ו", "או")) i++
        if (i < said.size && core(said[i]).startsWith("הקישו-") && digit(said[i]) != null) return if (i + 1 < said.size) i else -1
        if (i + 2 < said.size && core(said[i]) in VERBS && digit(said[i + 1]) != null && !starAndDigit(said, i + 1)) return i + 1
        return -1
    }

    /** Whether this Hebrew ends right before a button number («…, אנא הקישו»). */
    fun numberAwaited(text: String): Boolean = core(fix(text).split(" ").last()) in VERBS
}
