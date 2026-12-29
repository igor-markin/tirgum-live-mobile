package app.tirgumlive.live

/**
 * What Bergamot is given and what it gives back, for numbers and phone menus (0.20.0): number words become digits, «להקיש/הקישו N» becomes «нажмите N».
 *
 * Bergamot translates through English with small models: «יש להקיש ארבעה» came back «должно быть оправдано четырьмя»,
 * «בין שמונה לשתם עשרה» «между восемью и девятым из десяти дней», «בשמונים ושמונה» «на восемьдесят восемь»; with
 * «לחצו 4», «בין 8 ל-12», «ב-88» it gives «нажмите 4», «между 8 и 12», «на 88» (bergamot 0.4.5, the phone's models,
 * 06.12). [hebrew] rewrites only the text the translator gets: the shown Hebrew and the word counts of the live screen
 * stay. [russian] mends what comes back: «НИШ» for שקלים, a number left in English («нажмите Nine»).
 */
object TranslatorText {
    private const val EDGE = ".,?!…:;\"'״׳()"
    private const val PREFIXES = "ובלמהשכ"

    private val UNITS: Map<String, Int> = buildMap {
        listOf("אפס", "אחד אחת", "שניים שתיים שתים", "שלוש שלושה שלושת", "ארבע ארבעה ארבעת", "חמש חמישה חמשת חמישת",
            "שש שישה ששת", "שבע שבעה שבעת", "שמונה שמונת", "תשע תשעה תשעת")
            .forEachIndexed { v, words -> for (w in words.split(" ")) put(w, v) }
    }
    /** «שני», «שתי», «שנים» (two) only before «עשר/עשרה»: alone they are also Monday, «second» and «years». */
    private val TWO_BEFORE = setOf("שני", "שתי", "שנים")
    private val TEN = setOf("עשר", "עשרה")
    private val TENS = mapOf("עשרים" to 20, "שלושים" to 30, "ארבעים" to 40, "חמישים" to 50, "שישים" to 60, "ששים" to 60,
        "שבעים" to 70, "שמונים" to 80, "תשעים" to 90)
    private val HUNDREDS = mapOf("מאה" to 100, "מאתיים" to 200)
    /** «שלוש מאות», «חמשת אלפים»: the unit before multiplies. */
    private const val HUNDREDS_OF = "מאות"
    private val THOUSAND = setOf("אלף", "אלפים")
    private const val TWO_THOUSAND = "אלפיים"
    /** «עשרת אלפים», ten thousand; «עשרת הימים» stays words. */
    private const val TEN_OF = "עשרת"
    /** After these a number is the hour, and «ועשרים» after it the minutes: «בשעה עשר ועשרים» is 10:20, not 30. */
    private val HOUR = setOf("שעה", "השעה", "בשעה", "לשעה", "משעה", "מהשעה", "שהשעה", "והשעה", "ובשעה")
    private val HOUR_FILLER = setOf("היא", "עכשיו", "כעת", "כבר")
    private val CLOCK = Regex("[0-9]{1,2}:[0-9]{2}")
    /** The recognizer often writes the digits itself: «בשעה 11 ו-30» (a Pixel, 24.12: came back «11 и 30»). */
    private val HOUR_DIGITS = Regex("([$PREFIXES]{1,2}-)?([0-9]{1,2})")
    private val MINUTE_DIGITS = Regex("ו-?([0-9]{1,2})")
    /** «11 ו-30 בבוקר»: a time without «בשעה» too. */
    private val DAY_PART = setOf("בבוקר", "בצהריים", "בצהרים", "בערב", "בלילה")

    /** A single number word is turned into digits only after these: a time, a range, a button. */
    private val CONTEXT = setOf("שעה", "השעה", "בשעה", "לשעה", "משעה", "עד", "בין", "השעות", "בשעות", "משעות", "לחצו",
        "שלוחה", "שלוחת", "קומה", "בקומה", "חדר", "בחדר", "עמדה", "לעמדה", "מספר")
    /** Not a number after these: «יום שני» is Monday, «באר שבע» a town. */
    private val NOT_AFTER = setOf("באר", "מבאר", "לבאר")
    /** A single unit after these is an ordinal or a day («יום שני»); a bigger number is a number: «היום באחת עשרה» today at 11. */
    private val DAY = setOf("יום", "ביום", "ליום", "מיום", "היום", "ימי", "בימי")
    /** An age or «times as much» before «three and a half»: no hour. */
    private val NOT_HOUR = setOf("בן", "בת", "בני", "בנות", "גיל", "בגיל", "מגיל", "לגיל", "פי")
    private val UNITS_ONE = setOf("אחוז", "אלף", "מיליון", "מיליארד", "קילו", "קילוגרם", "קילומטר", "גרם", "מיליגרם", "מ\"ג", "מג", "ק\"ג", "ק\"מ", "ס\"מ",
        "סנטימטר", "מטר", "ליטר", "מ\"ל", "סמ\"ק", "טון", "דונם", "מ\"ר", "שקל", "ש\"ח", "דולר", "יורו", "שנה", "חודש", "שבוע", "יום", "שעה", "דקה", "כדור", "%")
    /** What is counted: a unit's name or any plural. */
    private fun isUnit(word: String) = word in UNITS_ONE || word.length > 3 && (word.endsWith("ים") || word.endsWith("ות")) && word !in setOf("לפחות", "לפנות", "בצהריים", "היום", "צהריים")
    private val DATE = Regex("[0-9]{1,2}|" + UNITS.keys.joinToString("|"))

    /** «יש להקיש», «נא להקיש», «הקישו», «להקיש»: the small model knows only «לחצו» (press). */
    private val PRESS = setOf("הקישו", "להקיש", "הקישי", "הקש")
    private val PRESS_LEAD = setOf("יש", "נא", "אנא")
    private val TWELVE = Regex("(?<![\\p{L}])([ובלמהשכ]{0,2})(שת|שנ)ם(?=\\s+עשרה?(?![\\p{L}]))")

    /** «…ומרשמים. אנא הקישו 4»: the full stop before a menu's «press N» is not the end of its item. */
    private val STOP_BEFORE_PRESS = Regex("(?<=\\p{L})\\.(?=\\s+(?:(?:אנא|נא)\\s+)?(?:הקישו|להקיש|לחצו)(?!\\p{L}))")

    /** «שמונה» is both. */
    private val MASCULINE = "אחד שניים שלושה ארבעה חמישה שישה שבעה תשעה עשרה".split(" ").toSet()

    private data class Word(val lead: String, val core: String, val tail: String)

    private fun split(token: String): Word {
        val start = token.indexOfFirst { it !in EDGE }.let { if (it < 0) token.length else it }
        val end = token.indexOfLast { it !in EDGE } + 1
        return if (start >= end) Word(token, "", "") else Word(token.substring(0, start), token.substring(start, end), token.substring(end))
    }

    /** (prefix letters, the number word's kind and value) or null: «ולשתים» → («ול», unit 2). */
    private fun number(core: String, allowTwoBefore: Boolean): Triple<String, Char, Int>? {
        for (strip in 0..2) {
            if (strip >= core.length) break
            val prefix = core.substring(0, strip)
            if (!prefix.all { it in PREFIXES }) break
            val rest = core.substring(strip)
            val kind: Pair<Char, Int>? = when {
                rest in UNITS -> 'u' to UNITS.getValue(rest)
                allowTwoBefore && rest in TWO_BEFORE -> 'u' to 2
                rest in TEN -> 'x' to 10
                rest in TENS -> 't' to TENS.getValue(rest)
                rest in HUNDREDS -> 'h' to HUNDREDS.getValue(rest)
                rest == HUNDREDS_OF -> 'H' to 100
                rest in THOUSAND -> 'T' to 1000
                rest == TWO_THOUSAND -> 'A' to 2000
                else -> null
            }
            if (kind != null) return Triple(prefix, kind.first, kind.second)
        }
        return null
    }

    /** The Hebrew a translator call gets. */
    fun hebrew(text: String): String {
        if (text.isBlank()) return text
        val tokens = TWELVE.replace(STOP_BEFORE_PRESS.replace(text, ",")) { it.groupValues[1] + "שתים" }.split(" ")
        val out = mutableListOf<String>()
        var i = 0
        while (i < tokens.size) {
            val w = split(tokens[i])
            // press: «יש להקיש» → «לחצו», «הקישו-4» → «לחצו 4»
            if (w.core in PRESS_LEAD && i + 1 < tokens.size && split(tokens[i + 1]).core.let { it in PRESS }) {
                out += w.lead + "לחצו" + split(tokens[i + 1]).tail
                i += 2
                continue
            }
            // «אנא הקישו-5» is «אנא הקישו 5»: without its «please» too
            if (w.core in PRESS_LEAD && w.tail.isEmpty() && i + 1 < tokens.size && split(tokens[i + 1]).core.let { it.contains('-') && it.substringBefore('-') in PRESS }) { i++; continue }
            if (w.core in PRESS) { out += w.lead + "לחצו" + w.tail; i++; continue }
            val dash = w.core.indexOf('-')
            if (dash > 0 && w.core.substring(0, dash) in PRESS) {
                out += w.lead + "לחצו"
                out += w.core.substring(dash + 1) + w.tail
                i++
                continue
            }
            val clock = clock(tokens, i, out.lastOrNull()?.let { split(it).core }, hourSaid(out))
            if (clock != null) {
                out += clock.first
                i = clock.second
                continue
            }
            val run = run(tokens, i, out.lastOrNull()?.let { split(it).core }, out.lastOrNull()?.let { split(it).tail.startsWith(",") } == true, hourSaid(out))
            if (run != null) {
                out += run.first
                i = run.second
                continue
            }
            out += tokens[i]
            i++
        }
        // one menu item a sentence: «לחצו 2, להגשת תביעה … לחצו 3» lost its «нажмите 3» as one sentence
        for (k in 1 until out.size) {
            val w = split(out[k])
            if (split(out[k - 1]).core == "לחצו" && w.core.all { it.isDigit() } && w.tail.startsWith(","))
                out[k] = w.lead + w.core + "." + w.tail.drop(1)
        }
        return out.joinToString(" ")
    }

    /** The next number is an hour: «בשעה …», «השעה עכשיו …», «בשעה 8:20 עד …»; not «בין השעה שמונה ועשר», two hours. */
    private fun hourSaid(out: List<String>): Boolean {
        val said = out.takeLast(3).map { split(it).core }
        val at = when {
            said.isEmpty() -> return false
            said.last() in HOUR -> said.lastIndex
            said.size >= 2 && said.last() in HOUR_FILLER && said[said.size - 2] in HOUR -> said.size - 2
            else -> return said.size >= 2 && said.last() == "עד" && CLOCK.matches(said[said.size - 2].substringAfterLast('-'))
        }
        return said.getOrNull(at - 1) != "בין"
    }

    /**
     * An hour in digits with its minutes, digits or words: «בשעה 11 ו-30», «בשעה 11 ושלושים», «11 ו-30 בבוקר» → 11:30. Without either
     * sign of a time «11 ו-30» stays two numbers.
     */
    private fun clock(tokens: List<String>, at: Int, before: String?, hour: Boolean): Pair<String, Int>? {
        val first = split(tokens[at])
        if (first.tail.isNotEmpty()) return null
        val (prefix, digits) = HOUR_DIGITS.matchEntire(first.core)?.destructured ?: return null
        if (digits.toInt() !in 1..23) return null
        val next = split(tokens.getOrNull(at + 1) ?: return null)
        val part = if (next.lead.isEmpty()) mapOf("וחצי" to 30, "ורבע" to 15)[next.core] else null
        val (m, end) = part?.let { it to at + 2 } ?: minutes(tokens, at + 1) ?: return null
        // «ב-8 ו-10 בבוקר» is at 8 and at 10: only minutes that are no hour of the day
        val said = hour || before != "בין" && m > 23 && split(tokens[end - 1]).tail.isEmpty() && tokens.getOrNull(end)?.let { split(it).core } in DAY_PART
        if (!said) return null
        return (first.lead + prefix + digits.toInt() + ":" + m.toString().padStart(2, '0') + split(tokens[end - 1]).tail) to end
    }

    /** The minutes from `tokens[at]`, «ועשרים», «ועשרים וחמש», «וחמש דקות», «ו-30», and the index after them («דקות» too), or null. */
    private fun minutes(tokens: List<String>, at: Int): Pair<Int, Int>? {
        val first = split(tokens.getOrNull(at) ?: return null)
        fun end(j: Int) = if (split(tokens[j - 1]).tail.isEmpty() && tokens.getOrNull(j)?.let { split(it) }?.let { it.lead.isEmpty() && it.core == "דקות" } == true) j + 1 else j
        MINUTE_DIGITS.matchEntire(first.core)?.takeIf { first.lead.isEmpty() }?.let {
            val m = it.groupValues[1].toInt()
            val end = end(at + 1)
            // as with words: «בשעה 8 ו-9» may be two hours
            return if (m in 10..59 || m == 5 || m in 1..9 && end > at + 1) m to end else null
        }
        val nextIsTen = first.tail.isEmpty() && tokens.getOrNull(at + 1)?.let { split(it) }?.let { it.lead.isEmpty() && it.core in TEN } == true
        val n = number(first.core, allowTwoBefore = nextIsTen) ?: return null
        if (n.first != "ו" || first.lead.isNotEmpty()) return null
        var value = n.third
        var j = at + 1
        when (n.second) {
            't' -> if (first.tail.isEmpty()) tokens.getOrNull(j)?.let { split(it) }?.let { w ->
                val unit = number(w.core, false)
                if (w.lead.isEmpty() && unit != null && unit.second == 'u' && unit.third > 0 && unit.first in setOf("", "ו")) { value += unit.third; j++ }
            }
            'x' -> {}
            'u' -> if (nextIsTen) { value += 10; j++ }
                // «בשעה שמונה ותשע» may be two hours: a bare unit is minutes only as five or before «דקות»
                else if (value != 5 && !(first.tail.isEmpty() && tokens.getOrNull(j)?.let { split(it).core } == "דקות")) return null
            else -> return null
        }
        return if (value in 1..59) value to end(j) else null
    }

    /**
     * A number said in words from `tokens[at]`: its digits (with the prefix letters, «ב-88») and the index after it,
     * or null when it stays words.
     */
    private fun run(tokens: List<String>, at: Int, before: String?, afterComma: Boolean = false, hour: Boolean = false): Pair<String, Int>? {
        val first = split(tokens[at])
        if (before != null && before in NOT_AFTER) return null
        val head = number(first.core, allowTwoBefore = at + 1 < tokens.size && number(split(tokens[at + 1]).core, false)
            ?.let { it.first.isEmpty() && it.second == 'x' } == true)
            ?: first.core.takeIf { it.removePrefix("ו") == TEN_OF && first.tail.isEmpty() && at + 1 < tokens.size && split(tokens[at + 1]).core == "אלפים" }
                ?.let { Triple(it.removeSuffix(TEN_OF), 'x', 10) }
            ?: return null
        if (head.first.contains('ה')) return null   // «השלושה» the three, «המאה ה-20» the century
        // «במאה ה-17» in the 17th century, not «in 100»; «במאה השנים האחרונות» stays in words too
        if (head.second == 'h' && head.third == 100 && first.tail.isEmpty() && at + 1 < tokens.size && split(tokens[at + 1]).core.startsWith("ה")) return null
        // «האחד עשר» the eleventh: its «עשר» is not a ten
        if (head.second == 'x' && before != null && number(before, true).let { it != null && it.second == 'u' && it.first.contains('ה') }) return null
        var total = 0L
        var current = 0L
        var words = 0
        var tail = first.tail
        var j = at
        var lastKind = ' '
        while (j < tokens.size) {
            val w = split(tokens[j])
            // the number word after this one, when nothing parts them
            val next = tokens.getOrNull(j + 1)?.takeIf { w.tail.isEmpty() }?.let { split(it) }?.takeIf { it.lead.isEmpty() }
                ?.let { number(it.core, false) }?.takeIf { it.first.isEmpty() }
            val n = if (j == at) head else number(w.core, allowTwoBefore = next?.second == 'x')?.takeIf { it.first.isEmpty() || it.first == "ו" }
            if (n == null) break
            if (j > at && (tail.isNotEmpty() || w.lead.isNotEmpty())) break   // a comma ends the number
            val v = n.third.toLong()
            when (n.second) {
                'u' -> {
                    if (lastKind == 'u' || lastKind == 'x' || v == 0L && j > at) break
                    // the unit begins a number of its own: «עשרים חמש עשרה» 20 15, «מאה שלוש מאות» 100 300, «אלפיים שלושת אלפים»
                    if (next?.second == 'x' && current % 100 != 0L || next?.second == 'H' && current != 0L || next?.second == 'T' && total != 0L) break
                    current += v
                }
                'x' -> when (lastKind) {
                    // 11–19 after hundreds too: «מאה שלוש עשרה»; «חמש ועשר» is 5 and 10
                    'u' -> if (current % 100 in 1L..9L && n.first.isEmpty()) current += 10 else break
                    ' ', 'h', 'H', 'T', 'A' -> current += 10   // «מאה ועשר»
                    else -> break
                }
                't' -> { if (lastKind == 'u' || lastKind == 't' || lastKind == 'x') break; current += v }
                'h' -> { if (lastKind != ' ' && lastKind != 'T' && lastKind != 'A') break; current += v }
                'H' -> { if (lastKind != 'u' || current !in 1L..9L) break; current *= 100 }
                'T' -> {
                    // «אלפים וחמש מאות» after a word that is not a number here: not 1500
                    if (total != 0L || current == 0L && w.core.endsWith("אלפים")) break
                    // «עשרים ושבע לשבע אלף תשע מאות שמונים ואחת»: 27.7.1981, the month is not in the thousands
                    if (w.core == "אלף" && current in 1L..12L && head.first.endsWith("ל") && before != null && DATE.matches(before.substringAfterLast('-')) &&
                        next?.second == 'u' && next.third == 9 && split(tokens.getOrNull(j + 2).orEmpty()).core == HUNDREDS_OF) break
                    total += (if (current == 0L) 1 else current) * 1000
                    current = 0
                }
                'A' -> { if (lastKind != ' ') break; total += 2000 }
            }
            lastKind = n.second
            tail = w.tail
            words++
            j++
        }
        if (words == 0) return null
        val value = total + current
        val prefix = head.first
        val single = words == 1
        // time: «עשר וחצי» → 10:30, «שמונה ורבע» → 8:15
        var clock: String? = null
        if (j < tokens.size && tail.isEmpty() && value in 0..24) {
            val next = split(tokens[j])
            if (next.lead.isEmpty() && next.core == "וחצי") clock = "$value:30"
            if (next.lead.isEmpty() && next.core == "ורבע") clock = "$value:15"
            if (clock != null) {
                tail = next.tail; j++
                // a time: after «at the hour», or a feminine number (hours are) with no unit after it; else an amount: 2.5 mg, 3.5 million
                val after = tokens.getOrNull(j)?.takeIf { tail.isEmpty() }?.let { split(it).core }
                val feminine = first.core.removePrefix(prefix) !in MASCULINE
                if (!hour && !(feminine && before !in NOT_HOUR && (after == null || !isUnit(after)))) clock = value.toString() + if (next.core == "וחצי") ".5" else ".25"
            }
            else if (hour && value in 1..23) minutes(tokens, j)?.let { (m, end) ->
                clock = "$value:" + m.toString().padStart(2, '0')
                tail = split(tokens[end - 1]).tail
                j = end
            }
        }
        if (clock == null && single) {
            val kind = head.second
            // a list «אחת, שתיים, שלוש»: all digits, not «Один, два, …, 10» (measured on a Pixel)
            val list = afterComma && before.orEmpty().let { it.isNotEmpty() && it.all(Char::isDigit) } ||
                tail.startsWith(",") && j < tokens.size && number(split(tokens[j]).core, false)
                    ?.let { (it.first.isEmpty() || it.first == "ו") && it.second in "uxt" } != null
            val contextual = list || before != null && (before in CONTEXT || prefix.endsWith("ל") || prefix.endsWith("מ"))
            if (first.core == "אלף" || kind == 'H' || kind == 'T' && value == 1000L) return null
            if (kind == 'u' && (!contextual || before in DAY)) return null
            if (kind == 'u' && value == 1L && !list && before != "לחצו" && before !in setOf("שעה", "בשעה", "השעה")) return null
        }
        val digits = clock ?: value.toString()
        val lead = first.lead + if (prefix.isEmpty()) "" else "$prefix-"
        return (lead + digits + tail) to j
    }

    private val ENGLISH = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve").withIndex().associate { (i, w) -> w to i.toString() }
    private val LATIN = Regex("(?<![\\p{L}])[A-Za-z]+(?![\\p{L}])")
    private val NIS = Regex("(?<![\\p{L}])(НИШ|NIS|ILS)(?![\\p{L}])")
    /** «нажмите звёздочка 3» → «нажмите звёздочку 3». */
    private val STAR_CASE = Regex("(?<=[Нн]ажмите )зв[её]здочка(?!\\p{L})")
    /** A menu's «press N» said as «щелкните N» (a call, 0.25.2's «…ортодонтия щелкните 7»). */
    private val CLICK = Regex("(?<![\\p{L}])([Щщ])[её]лкните(?=\\s+[0-9*#])")

    /**
     * «Press N» that en→ru 3.0 leaves a noun: «9301 Press 2.» → «Пресс 2.», the draft's «Пресса 2» (a call
     * 15:28, OPUS-MT big then en→ru 3.0).
     */
    private val PRESS_RU = Regex("(?<![\\p{L}])(?:([Пп])ресс[аеуы]?|([Нн])ажат[оаы]?|[Pp]ress)(?=\\s+(?:(?:зв[её]здочк|реш[её]тк)[ауи]\\s*(?:[0-9]+)?|[0-9*#]+)\\s*(?:[.,;!?]|$))")

    /** The name Maccabi Dent the models leave in Latin letters («Maccabee Dent»): in Cyrillic, as the dictionary's other clinics. */
    private val DENT =
        Regex("(?<![\\p{L}])(?:Maccab(?:ee|i)|Маккаби)\\s+(?:Dent|Dant|Дент)(?![\\p{L}])")

    /** «הם לחצו 5» (they pressed 5) tells of a press, it does not ask for one. */
    private val WHO_PRESSED = Regex("(?:^|\\s)(?:הם|הן|אתם|אתן|אנשים|כולם|כבר|לא|אל|ש?הם)$")
    private val PRESS_LAST = Regex("^(.*\\p{L}.*?)[,.;:]?\\s+לחצו (כוכבית |סולמית )?([0-9]{1,2})[.,]?$")

    /**
     * A menu option whose «press N» the models lost or bent ([ru] has no «нажмите N»): its subject is translated alone and
     * the button is written here. [source] is what [hebrew] gave.
     */
    fun withPress(source: String, ru: String, translate: (String) -> String): String {
        val m = PRESS_LAST.matchEntire(source.trim()) ?: return ru
        val (subject, sign, n) = m.destructured
        if (WHO_PRESSED.containsMatchIn(subject)) return ru
        if (Regex("(?iu)нажмите\\s+(?:на\\s+)?(?:" + (if (sign.isEmpty()) "" else "(?:зв[её]здочку|реш[её]тку)\\s+") + ")" + n + "(?![0-9])").containsMatchIn(ru)) return ru
        val key = when (sign.trim()) { "כוכבית" -> "звёздочку "; "סולמית" -> "решётку "; else -> "" }
        return translate(subject).trim().trimEnd('.', ',', ';', ':', ' ') + ", нажмите $key$n."
    }

    private val WHERE_IS_IT = Regex("(?<!\\p{L})איפה זה(?=[,.?!]| ב|$)")
    private val WHERE_IS_HE = Regex("(?<!\\p{L})([Гг]де) (?:он|она|оно)(?!\\p{L})")

    /** «איפה זה?» asks for a place: through English («where is it») it came back «Где он?». */
    fun where(hebrew: String, ru: String): String =
        if (WHERE_IS_IT.containsMatchIn(hebrew)) WHERE_IS_HE.replace(ru, "$1 это") else ru

    /** The Russian a translator call gives back. */
    fun russian(text: String): String {
        if (text.isBlank()) return text
        var out = NIS.replace(text, "шекелей")
        out = CLICK.replace(out) { m -> if (m.groupValues[1] == "Щ") "Нажмите" else "нажмите" }
        out = PRESS_RU.replace(out) { m ->
            // a capital only where a sentence starts: «пожалуйста Пресса 2» → «пожалуйста нажмите 2»
            val before = out.substring(0, m.range.first).trimEnd()
            if (before.isEmpty() || before.last() in ".!?") "Нажмите" else "нажмите"
        }
        out = STAR_CASE.replace(out, "звёздочку")
        out = DENT.replace(out, "Маккаби Дент")
        if (out.count { it in 'а'..'я' || it in 'А'..'Я' } > 0)
            out = LATIN.replace(out) { m -> ENGLISH[m.value.lowercase()] ?: m.value }
        return out
    }
}
