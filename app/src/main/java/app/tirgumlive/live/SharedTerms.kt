package app.tirgumlive.live

import tirgum.core.Index
import tirgum.core.formAfter
import tirgum.core.normalize

/**
 * The dictionary shared with Tirgum for Android and Tirgum for Chrome (igor-markin/tirgum-core, spec/MATCHING.md). It
 * works inside [Terms]: the older entries go first, then the shared terms are looked for in what is left.
 *
 * A term of scope `inline-forced` goes on as a mark ([Terms.markOf]) and becomes its Russian after the translation, in the
 * case the Russian word before the mark asks for («от налоговой», «в Хайфе»). A term of scope `inline-english` is replaced
 * by its English in place. A prefix letter before the term stays apart from the mark («מ 9301»); ה goes with the term.
 * Terms that are only `whole` (menu labels) or `whole+hint` are not used here.
 */
object SharedTerms {
    @Volatile private var index: Index? = null

    /**
     * A mark's entry in the Russian list: this letter, `q` (the mark stands alone in quotes) or `p`, and the Hebrew of the
     * term; [resolve] makes the Russian of it once the translation is there.
     */
    private const val PLACE = '\u0002'

    fun quoted(entry: String) = entry.length > 1 && entry[0] == PLACE && entry[1] == 'q'

    /** The dictionary file (assets/tirgum-core/terms.tsv), the app's own (assets/terms-app.tsv: papers, taxes, benefits) and the [Streets]. Without them the app works as before. */
    fun load(tsv: String, own: String = "") {
        // the app's own rows after the shared ones, which win; [own] has the same columns
        index = Index(tsv.trimEnd('\n') + "\n" + own.substringAfter('\n', "").trimEnd('\n') + "\n" + Streets.rows)
    }

    /**
     * Everyday words that are spelled like a term, or like a term after a prefix letter: «לפגוש» to meet (ל + bumper), «מותק» sweetie,
     * «מקבלות» they get, «מחברות» from companies, «מבזק» a news flash, «שותק» silent, «הזיני» type in.
     */
    private val EVERYDAY = setOf("לפגוש", "מותק", "מקבלות", "מחברות", "מבזק", "שותק", "הזיני")
    /** Health funds whose names are adjectives too: «שאלה כללית» a general question, «הרדמה כללית». */
    private val FUNDS = setOf("כללית", "לאומית", "מאוחדת")
    private val FUND_NEAR = Regex("(?<!\\p{L})[ובלמשהכ]{0,3}(?:קופת|קופות|קופה|קופ\"ח|חולים|מכבי|מרפאת|מרפאות|סניף|מבוטח|מבוטחת|של|את|עם|אצל)(?!\\p{L})")
    /** «הפנייה» is a doctor's referral or an inquiry («your inquiry was received»). */
    private val REFERRAL = setOf("הפניה", "הפנייה")
    private val DOCTOR_NEAR = Regex("רופא|רפוא|מומחה|בדיק|מרפא|צילום|קופ[תה]|חולים|מרשם|טופס 17|אולטרה|אורתופד|נוירולוג|גינקולוג|קרדיולוג|פיזיותרפ|ניתוח|ל?רנטגן|CT|MRI|תור")
    private val ABOUT_TECH = Regex("[A-Za-z]{3}|קונטיינר|קוברנט|שרת|ענן|דבאופס|קוד|מיקרוסרוויס|פיתוח|תוכנה")

    private fun everyday(text: String, m: tirgum.core.Match): Boolean {
        val word = text.substring(m.s - m.pre.length, m.e)
        val near = text.substring(maxOf(0, m.s - m.pre.length - 40), m.s - m.pre.length)
        return word.trimStart('ו').let { it in EVERYDAY || it.removePrefix("ש") in EVERYDAY } || when (m.he) {
            // a word alone names the fund (the dictionary has these three without prefixes)
            in FUNDS -> text.trim { !it.isLetter() } != word && !FUND_NEAR.containsMatchIn(near)
            in REFERRAL -> !DOCTOR_NEAR.containsMatchIn(text) && INQUIRY.containsMatchIn(text)
            "דוקר" -> !ABOUT_TECH.containsMatchIn(text.removeRange(m.s, m.e))
            else -> false
        }
    }
    private val INQUIRY = Regex("(?<!\\p{L})(?:הפני+ה (?:שלך|שלכם|שלי|שלנו|התקבלה|נסגרה|נפתחה|טופלה|בטיפול)|מספר הפני+ה|סטטוס הפני+ה|נושא הפני+ה)(?!\\p{L})")

    fun isLoaded() = index != null

    /** No dictionary (the tests put the app back as it was). */
    fun unload() {
        index = null
    }

    /**
     * [text] with the shared terms replaced. Each mark gets the number [first] + the size of [ru] and its entry is added
     * to [ru]. A text with Hebrew points is left alone (the reader works on the text without them, so positions differ).
     */
    fun mark(text: String, ru: MutableList<String>, first: Int, found: ((List<String>) -> Unit)? = null, houses: Boolean = false): String {
        val idx = index ?: return text
        if (normalize(text).length != text.length) return text
        val plan = idx.plan(text, "speech")
        if (plan.matches.isEmpty()) return text
        val out = StringBuilder()
        var at = 0
        for (m in plan.matches) {
            if (everyday(text, m)) continue
            if (m.scope == "inline-forced" && found != null) { found(forms(m.he) + m.ru); continue }
            // a prefix stays in front as its own word, except ה, which goes with the term (tirgum-core spec/PREFIX-MEASUREMENT.md)
            val keep = if (m.pre.endsWith("ה")) m.pre.dropLast(1) else m.pre
            val from = m.s - m.pre.length
            var end = m.e
            val body = when (m.scope) {
                "inline-forced" -> {
                    // a bare mark at the start of a sentence makes the model read the verb after it as a command:
                    // in quotes the verb stays in the past tense (tirgum-core measurement m7)
                    val initial = keep.isEmpty() && text.substring(0, from).isBlank()
                    // [houses]: the number of a house goes into the mark of its street
                    val house = if (houses && Streets.named(m.he)) HOUSE.find(text.substring(m.e)) else null
                    if (house != null) end = m.e + house.value.length
                    ru += PLACE.toString() + (if (initial) "q" else "p") + m.he + (house?.let { PLACE + it.groupValues[1] } ?: "")
                    val mark = Terms.markOf(first + ru.size - 1)
                    if (initial) "\"$mark\"" else mark
                }
                "inline-english" -> m.en
                else -> null
            } ?: continue
            out.append(text, at, from)
            if (keep.isNotEmpty()) out.append(keep).append(' ')
            out.append(body)
            at = end
        }
        return out.append(text, at, text.length).toString()
    }

    /** The Russian of the term [he] in every case; empty when the dictionary has none. */
    fun forms(he: String): List<String> = index?.termFor(he, "speech")?.let { it.forms + it.ru }.orEmpty().filter(String::isNotEmpty)

    /** The shared terms said in [text] with their Russian, for a model that is told them instead of getting marks. */
    fun pairs(text: String): List<Pair<String, String>> {
        val idx = index ?: return emptyList()
        return idx.plan(text, "speech").matches.filter { it.scope == "inline-forced" && !everyday(text, it) }
            .map { m -> m.he to (idx.termFor(m.he, "speech")?.ru ?: m.ru) }.distinct()
    }

    /** What stands in the Russian for a mark's entry; [before] is the Russian text in front of the mark. */
    fun resolve(entry: String, before: String): String {
        if (entry.isEmpty() || entry[0] != PLACE) return entry
        val he = entry.substring(2).substringBefore(PLACE)
        entry.substring(2).substringAfter(PLACE, "").let { if (it.isNotEmpty()) return resolve(entry.substringBeforeLast(PLACE), before) + ", " + it }
        val t = index?.termFor(he, "speech") ?: return he
        // «у меня неправильный заказ»: what somebody has is named, the shared rule takes «меня» for a title in the genitive
        if (HAS.containsMatchIn(before)) return t.ru
        val form = formAfter(t, before)
        // the shared rule knows prepositions; a verb («принести доверенность», «отправил вам декларацию») and «нет», «номер» ask too
        return if (form != t.ru || t.forms.size != 5) form else when {
            GENITIVE.containsMatchIn(before) -> t.forms[0]
            ACCUSATIVE.containsMatchIn(before) -> t.forms[2]
            else -> form
        }
    }

    private val HOUSE = Regex("^ ([0-9]{1,3})(?![0-9:%]|[.,-][0-9])")

    private val HAS = Regex("(?iu)(?<!\\p{L})у (?:меня|тебя|него|не[её]|нас|вас|них)\\s+$")

    private val GENITIVE = Regex("(?iu)(?<!\\p{L})(?:нет|не хватает|номер|число|копия|копию|лет)\\s+$")

    /** An infinitive, a command, or a verb of giving and getting, with the one it is given to: they stand right before the mark. */
    private val ACCUSATIVE = Regex("(?iu)(?<!\\p{L})(?:(?!(?:быть|стать|есть|пусть|почти|опять|часть|мать|хоть|чуть|сайте) )\\p{L}+(?:ть|ти|чь)|\\p{L}+[ий]те|" +
        "(?:отправил|прислал|послал|получил|подписал|оплатил|прин[её]с|принесл|потерял)[аи]?(?: (?:вам|тебе|мне|нам|ему|ей|им))?)\\s+$")
}
