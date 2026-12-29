package app.tirgumlive.live

import tirgum.core.yearAfter

/**
 * Words the translator gets wrong even when they are heard right (0.25.1: a dictionary of what is translated
 * wrong). Each one goes to the translator as a mark it keeps as is, and the mark becomes the Russian after it. A mark
 * lost on the way: the phrase is translated as it was, without the terms.
 *
 * The first kind of dictionary, what the recognizer mishears, is [LiveText.heardFix] and [MenuWords]. Entries here only
 * from a mistake seen in a call, with a test on its phrase.
 */
object Terms {
    /** [forms]: the ways its Russian may stand in a sentence. */
    class Term(val he: Regex, val ru: String, val forms: List<String> = listOf(ru))

    /** Where a sentence starts: the whole phrases of a menu are taken only there. */
    private const val START = "(?<=^|[.!?]\\s)"

    /** After a menu item: its «press N», or nothing, when [TranslatorText.withPress] has the item translated without its lost button. */
    private const val ALONE = "(?=,? לחצו|[,.]?$)"

    private const val AT_HOUR = "(?=(?: [\\p{L}'׳]+){0,4} (?:ב-?[0-9]{1,2}(?::[0-9]{2})?(?![0-9:/-]|[.][0-9])|בשעה(?!\\p{L})))(?! של)"

    val ENTRIES: List<Term> = listOf(
        // A health fund's menu, whole phrases at the start of a sentence: through English they came back as «Нет нон-стоп»,
        // «На горячая линия развитие ребёнка», «дома в сердце», «врача в гости», «Для моего имени»
        Term(Regex(START + "למוקד מכבי ללא הפסקה(?!\\p{L})"), "Круглосуточная горячая линия Маккаби"),
        Term(Regex(START + "(?:בלי ללא|הללו|ללא) הפסקה(?!\\p{L})"), "Круглосуточно"),
        Term(Regex(START + "לשירות בשפה העברית(?!\\p{L})"), "Для обслуживания на иврите"),
        // after the mark of the phrase before it
        Term(Regex("(?<=\\d, )לשירות בשפה העברית(?!\\p{L})"), "для обслуживания на иврите"),
        // «…статус направления и заказать лекарства»: the last of a list is a noun too
        Term(Regex("(?<=(?:^|\\s))(ו)הזמנת תרופות ממכבי (?:פארם|פארמה)(?!\\p{L})"), "заказ лекарств в Маккаби Фарм"),
        Term(Regex(START + "להצטרפות למכבי, לביטוחים המשלימים,? או רישום תינוק(?!\\p{L})"),
            "Вступление в Маккаби, дополнительное страхование или регистрация ребёнка"),
        Term(Regex(START + "לרכישת ביטוח חו[\"״]ל או קבלת מידע בנושא ביטוח חו[\"״]ל(?!\\p{L})"),
            "Чтобы купить страховку для поездок за границу или узнать о ней"),
        Term(Regex(START + "למוקד זימון תורים, פריסת שירותים ושעות פעילות(?!\\p{L})"), "Запись на приём, перечень услуг и часы работы"),
        Term(Regex(START + "למוקד התפתחות הילד(?!\\p{L})"), "По вопросам развития ребёнка"),
        Term(Regex(START + "למוקדי ייעוץ רפואי ומרשמים(?!\\p{L})"), "Медицинские консультации и рецепты"),
        Term(Regex(START + "להזמנת תרופות במשלוח(?!\\p{L})"), "Чтобы заказать доставку лекарств"),
        Term(Regex(START + "לחברות בקבוצה אסותא, מכבי דנט, מכבי טבעי,? או בית בלב(?!\\p{L})"),
            "Компании группы: Ассута, Маккаби Дент, Маккаби Тивъи или Бейт Балев"),
        Term(Regex(START + "למעבר לחברת נטלי,? לצורך הזמנת רופא לביקור בית(?!\\p{L})"), "Чтобы вызвать врача на дом через компанию «Натали»"),
        Term(Regex(START + "לחזרה לתפריט ה?קודם(?!\\p{L})"), "Чтобы вернуться в предыдущее меню"),
        Term(Regex(START + "לשמיעה חוזרת(?!\\p{L})"), "Чтобы прослушать ещё раз"),
        Term(Regex(START + "המערכת ממתינה לבחירתכם(?!\\p{L})"), "Система ждёт вашего выбора"),
        // the National Insurance's menu, a call of 28.12: «К иврите», «заказ разрешений», «До записи на приём для аудитории»
        // the same offer in Arabic, written with Hebrew letters: «ללורהת אל-ערבייה, ארג'ה עד» → «Лорат Аль-Арабия, Арья-Ад»
        Term(Regex(START + "ל\\p{L}+ אל-ערבי+ה,? ארג['׳]ה(?: עד)?(?!\\p{L})"), "Для обслуживания на арабском (фраза на арабском)"),
        Term(Regex(START + "לעברית(?=,? (?:אנא|נא|הקישו|לחצו)(?!\\p{L}))"), "Для обслуживания на иврите"),
        Term(Regex(START + "[ול]?הזמנת אישורים, טפסים וקוד לאינטרנט(?!\\p{L})"), "Заказ справок, бланков и кода для сайта"),
        Term(Regex(START + "(?:ל|[וב](?=[^.!?]*גמלאות$ALONE))תשלום בכרטיסי? אשראי בנושאי? גבי(?:י?ה|עה) [וב]גמלאות(?!\\p{L})"), "Оплата кредитной картой: взносы и пособия"),
        Term(Regex(START + "(?:ל|ב(?=[^.!?]*בסניפים$ALONE))שעות קבלת קהל בסניפים(?!\\p{L})"), "Часы приёма посетителей в отделениях"),
        Term(Regex(START + "לזימון תוא?ר,? ל?קבלת קהל בסניפים(?!\\p{L})"), "Запись на приём в отделении"),
        Term(Regex(START + "למידע כללי בנושא(?!\\p{L})"), "Общая информация по темам:"),
        Term(Regex(START + "בכל עת ניתן (?:להקיש|לחצו) כוכבית,? [ול]חזרה לת[פס]ריט ה?ראשי,? (?:או (?:אפס|0)|רועפת),? לת[פס]ריט ה?קודם(?!\\p{L})"),
            "В любой момент можно нажать звёздочку, чтобы вернуться в главное меню, или 0, чтобы вернуться в предыдущее"),
        // the same menu, a call of 29.12: «Призыв представляет согласие», «Из-за груза запросов», «Для резервной пошлины», «Центр работодателя»
        Term(Regex(START + "למענה בנושא נפגעי פעולות איבה(?!\\p{L})"), "По вопросам пострадавших от враждебных действий"),
        Term(Regex(START + "(?:המשך )?השיחה מהווה הסכמה מצי?דך לשמירת המידע שיי?מסר על ידך בהתאם לדין(?!\\p{L})"),
            "Разговор означает ваше согласие на хранение сообщённых вами сведений по закону"),
        Term(Regex(START + "עקב עומס ה?פניות,? ו?זמן ההמתנה ה?ארוך מהרגיל(?!\\p{L})"), "Из-за большого числа обращений ждать дольше обычного"),
        Term(Regex(START + "ל?מוקד מילואים$ALONE"), "Центр для резервистов (милуим)"),
        Term(Regex(START + "ל?מוקד ביטוח בריאות$ALONE"), "Центр медицинского страхования"),
        Term(Regex(START + "ל?מוקד מעסיקים$ALONE"), "Центр для работодателей"),
        Term(Regex(START + "ל?מוקד מידע אישי$ALONE"), "Центр личной информации"),
        // an appointment with its hour: «Твой поворот сегодня в 11» (a Mac run, 29.12); «your turn to wash the dishes» has no hour
        Term(Regex(START + "התור (?:שלך|שלכם)$AT_HOUR"), "ваша запись"),
        Term(Regex(START + "התור שלי$AT_HOUR"), "моя запись"),
        Term(Regex("(?<=(?:^|\\s))בנושא פתיחת כרטיס(?!\\p{L})(?! אשראי)"), "по вопросам: открытие медицинской карты"),
        Term(Regex("(?<=(?:^|\\s))חידוש מרשם קבוע(?!\\p{L})"), "продление постоянного рецепта"),
        Term(Regex("(?<=(?:^|\\s)בנושא )ביטוח חו[\"״]ל(?!\\p{L})"), "страховки для поездок за границу"),
        // an office, 23.12: «אני אפתח לכם את התיק באותו יום» («я открою твою сумку»): a file that is opened is a case, not a bag
        Term(Regex("(?<=(?:^|\\s)(?:אפתח|נפתח|תפתח|תפתחי|יפתחו|לפתוח|פותח|פותחת|פותחים|פתחתי|פתחנו|פתחו)(?: לכם| לך| לנו| לי)?(?: את)? )ה?תיק(?! גב)(?!\\p{L})"), "дело"),
        Term(Regex("(?<=(?:^|\\s)מספר )ה?תיק(?!\\p{L})"), "дела"),
        // a city's hotline: «פתחתי לך פנייה» («открыла тебе звонок»): what is opened there is a request, not a turn or a call
        Term(Regex("(?<=(?:^|\\s)(?:אפתח|נפתח|תפתח|תפתחי|לפתוח|פותח|פותחת|פותחים|פתחתי|פתחת|פתחנו|פתחו)(?: לכם| לך| לנו| לי)?(?: את)? )ה?(?:פנייה|קריאה)(?!\\p{L})"), "обращение"),
        // the levels of the language school of new immigrants
        Term(Regex("(?<!\\p{L})אולפן א['׳]"), "ульпан алеф"),
        Term(Regex("(?<!\\p{L})אולפן ב['׳]"), "ульпан бет"),
        Term(Regex("(?<!\\p{L})אולפן ג['׳]"), "ульпан гимель"),
        Term(Regex("(?<=^|\\s)נפתחה(?: לך| לכם| לנו)? ה?(?:פנייה|קריאה)(?: חדשה)?(?!\\p{L})"), "обращение открыто"),
    )

    /** The translator keeps a number as it is: the journal's «mt_term_check» measures which marks survive he→en→ru. */
    fun markOf(i: Int): String = when (markStyle) {
        "xq" -> "XQ" + ('A' + i)
        "zxv" -> "ZXV" + ('A' + i)
        "mox" -> "Mox" + ('a' + i)
        else -> (MARK_BASE + i).toString()
    }
    const val MARK_BASE = 9301

    /**
     * The kind of mark: «num» 9301…, or letters (is the number mark why a city became a year,
     * the mt_ab measurement compares them).
     */
    @Volatile var markStyle = "num"

    /** Off: the dictionary is not used (the measurement of marks). */
    @Volatile var enabled = true

    /**
     * Built-in names that are also everyday words («כללית» "general", «מאוחדת» "united", «לאומית» "national"): a mark
     * would turn «רפואה כללית» into «медицина Клалит». Not forced; the owner's own list may still hold them.
     */
    private val AMBIGUOUS = setOf("כללית", "מאוחדת", "לאומית")

    /**
     * Our own word list on the live translation:
     * the desktop app's vocabulary.json built into the APK, then [Vocabulary.BUILT_IN]. Each entry heard in a phrase
     * goes to the translator as a mark, as [ENTRIES] do: a regex and a list lookup, well under a millisecond.
     */
    @Volatile var vocabulary: Vocabulary = Vocabulary(Vocabulary.BUILT_IN.filter { it.he !in AMBIGUOUS })
        set(v) { field = Vocabulary(v.entries.filter { it.he !in AMBIGUOUS }) }

    /** [ENTRIES] and the [vocabulary] entries heard in `text`, a glued prefix («בחיפה») kept before the mark. */
    fun forText(text: String): List<Term> = ENTRIES + vocabulary.heard(text).map { (he, ru) ->
        Term(Regex("(?<![\\p{L}])([${Vocabulary.PREFIXES}]{0,2})" + Regex.escape(he) + "(?![\\p{L}])"), ru, SharedTerms.forms(he) + ru)
    }

    /**
     * `text` with its terms as marks, and the Russian of each mark in order; the same text when there is none. The
     * phrases of [ENTRIES] go first, then the dictionary shared with the other apps ([SharedTerms]) is looked for in what
     * is left, then the rest of `entries`. With [found] no marks are made: it gets
     * the Russian forms of each term, which stays in Hebrew.
     */
    fun mark(text: String, entries: List<Term> = forText(text), houses: Boolean = false, found: ((List<String>) -> Unit)? = null): Pair<String, List<String>> {
        if (!enabled) return text to emptyList()
        val ru = mutableListOf<String>()
        var out = text
        fun apply(list: List<Term>) {
            for (t in list) if (found != null) { if (t.he.containsMatchIn(out)) found(t.forms) } else out = t.he.replace(out) { m ->
                ru += t.ru
                // «ב-9301»: Hebrew joins a prefix to a number with a hyphen
                val prefix = if (m.groups.size > 1) m.groups[1]?.value.orEmpty() else ""
                (if (prefix.isEmpty()) "" else "$prefix-") + markOf(ru.size - 1)
            }
        }
        // the phrases of [ENTRIES] first (each from a mistake seen in a call, with a test), then the shared dictionary, which
        // keeps the case of a word («от налоговой»), then our own word list, which the shared dictionary already holds
        val (phrases, words) = entries.partition { it in ENTRIES }
        apply(phrases)
        out = SharedTerms.mark(out, ru, 0, found, houses)
        apply(words)
        return out to ru
    }

    /**
     * [text] translated by [raw] with its terms. First without marks: when the translator writes every term right itself, its case and
     * preposition are better («переехал в Хайфу», with a mark «перешёл на Хайфе»). Else all go as marks. A term of one form (a menu's
     * whole phrase, «Маккаби») gains nothing from that and the translator seldom writes it: marks at once, one call. True: a mark was lost,
     * and this is the translation without them.
     */
    fun translate(text: String, raw: (String) -> String): Pair<String, Boolean> {
        val terms = mutableListOf<List<String>>()
        val bare = mark(text) { terms += it }.first
        val fixed = terms.any { it.distinct().size == 1 }
        val plain = if (fixed) null else raw(bare)
        if (plain != null && terms.all { forms -> forms.any { says(plain, it) } }) return plain to false
        val (marked, ru) = mark(text)
        // the quotes round a first mark can spoil its number («"9301", שלום» came back as 19931), and so can the number of a house after it
        // («9301 5»)
        val said = unmark(raw(marked), ru)
            ?: marked.replace(QUOTED_MARK, "$1").takeIf { it != marked }?.let { unmark(raw(it), ru) }
            ?: mark(text, houses = true).takeIf { it.first != marked }?.let { (again, all) -> unmark(raw(again), all) }
        return said?.let { it.replaceFirstChar(Char::uppercaseChar) to false } ?: ((plain ?: raw(bare)) to true)
    }

    private val QUOTED_MARK = Regex("^\"([A-Za-z0-9]+)\"")

    private fun says(text: String, term: String) =
        Regex("(?iu)(?<![\\p{L}\\p{N}])" + Regex.escape(term) + "(?![\\p{L}\\p{N}])").containsMatchIn(text)

    /** «в улице ха-Алон»: a street takes «на» ([Streets]). */
    private val ON_STREET = Regex("^(?:улиц|бульвар)")
    private val IN_ALONE = Regex("(?<!\\p{L})[Вв] $")
    private val DAY_AFTER = Regex("^ (?:Сегодня|Завтра|Послезавтра|В|На)(?!\\p{L})")
    private val O_ALONE = Regex("(?<!\\p{L})([оО]) $")

    /** The translation with each mark as its Russian; null when a mark is missing or doubled. */
    fun unmark(out: String, ru: List<String>): String? {
        var s = out
        for ((i, r) in ru.withIndex()) {
            val m = Regex("(?<![A-Za-z0-9])" + markOf(i) + "(?![A-Za-z0-9])")
            if (m.findAll(s).count() != 1) return null
            // an entry of the shared dictionary becomes the form the word before it asks for; quotes we put round it go
            if (SharedTerms.quoted(r)) {
                val q = Regex("[\"«“„”]" + markOf(i) + "[\"»”“„]").find(s)
                if (q != null) { s = s.replaceRange(q.range, SharedTerms.resolve(r, s.substring(0, q.range.first))); continue }
            }
            val at = m.find(s)!!.range
            // «в 9301 году»: a mark after «в» is read as a year, a term never is one
            val word = SharedTerms.resolve(r, s.substring(0, at.first))
            // «письмо о аресте»: before a vowel «о» is «об»
            val before = s.substring(0, at.first).let { if (word.first() in "аиоуэАИОУЭ") it.replace(O_ALONE, "$1б ") else it }
                .let { if (ON_STREET.containsMatchIn(word)) it.replace(IN_ALONE) { m -> if (m.value[0] == 'В') "На " else "на " } else it }
            s = before + word + s.substring(at.last + 1).let { it.drop(yearAfter(it)) }
                // «Ваша запись Сегодня в 11»: after a mark at the start the models begin the sentence anew
                .let { if (word.endsWith("запись")) it.replace(DAY_AFTER) { m -> m.value.lowercase() } else it }
        }
        return s
    }
}
