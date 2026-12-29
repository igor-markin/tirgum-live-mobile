package app.tirgumlive.live

/**
 * Text rules of the append-only screen, ported from the desktop's append_live.py, clause_mt.py and
 * cli.py. Each comment keeps the desktop's reason, with the recording it was found on.
 */
object LiveText {
    val CLAUSE = Regex("[.,?!…:;][\"»”)]*$")
    val SENTENCE = Regex("[.?!…][\"»”)]*$")
    val PUNCTUATION = Regex("[.,?!…:;]+")
    /** Not a dash: «— 80» starts a word group. */
    val PUNCTUATION_WORD = Regex("[.,?!…:;»\"”)\\]]+")
    private val QUOTE_DOT = Regex("(?<!\\.)\\.(»+)(\\.?)$")
    const val EDGE = ".,?!…:;«»\"”()[]—–-"

    /**
     * False for Hebrew with no word to translate: only single letters and marks («ת», «ם.»), the tail of a
     * word cut at a pause. The translator made up words for them; such a card shows its Hebrew without a
     * translation. A number alone («2») is a word.
     */
    fun hasWords(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        .any { w -> w.count { it.isLetter() } >= 2 || w.any { it.isDigit() } }

    /**
     * New translation words allowed when nothing heard follows (a pause, a quiet): what the Hebrew can need,
     * too few to finish the speaker's sentence for them.
     */
    fun newWordsCap(hebrewWords: Int) = 2 * hebrewWords + 2

    /** A closed card's text as context for the next one, with a sentence end. */
    fun asEnded(text: String): String {
        val t = text.trimEnd()
        return if (t.isEmpty() || SENTENCE.containsMatchIn(t)) t else t.trimEnd(',', ';', ':', '—', '–', '-', ' ') + "."
    }

    /** True when a translation has a letter or digit: an empty one gives the next card no context. */
    fun saysSomething(text: String) = text.any { it.isLetterOrDigit() }

    /** The model ended its sentence with far fewer words than the Hebrew it would cover. */
    fun endedEarly(added: List<String>, hebrewWords: Int) = hebrewWords >= 3 && 2 * added.size < hebrewWords

    /** Two words or more, one of them of three letters or a number: words the speaker said, not a fragment. */
    fun speech(text: String): Boolean {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return words.size >= 2 && words.any { w -> w.count { it.isLetter() } >= 3 || w.any { it.isDigit() } }
    }

    /** A shown word that only opens something («, „, ", ( or a dash): the sentence cannot end right after it. */
    fun opening(word: String?) = !word.isNullOrEmpty() && word.none { it.isLetterOrDigit() } && word.last() in "«„\"“(—–-"

    /**
     * A closed card's translation with its «» paired; a sentence's full stop goes after its closing quote,
     * as Russian puts it («нажмите «3.».» → «нажмите «3».»).
     */
    fun balanceQuotes(input: List<String>): List<String> {
        var depth = 0
        var words = input.map { word ->
            val kept = StringBuilder()
            for (ch in word) {
                if (ch == '«') depth++
                else if (ch == '»') {
                    if (depth == 0) continue
                    depth--
                }
                kept.append(ch)
            }
            kept.toString()
        }.filter { it.isNotEmpty() }.toMutableList()
        if (depth > 0 && words.isNotEmpty()) {
            val last = words.last()
            val body = last.trimEnd('.', '?', '!', '…')
            words[words.size - 1] = body + "»".repeat(depth) + last.substring(body.length)
        }
        for (i in words.indices) {
            val word = words[i]
            val inside = QUOTE_DOT.find(word) ?: continue
            if (inside.groupValues[2].isNotEmpty() || i == words.size - 1 || words[i + 1].take(1).let { it.isNotEmpty() && it[0].isUpperCase() }) {
                words[i] = word.substring(0, inside.range.first) + inside.groupValues[1] + "."
            }
        }
        return words
    }

    /** Hebrew letters: a translation into Russian has none. */
    private val HEBREW = Regex("[\\u0590-\\u05FF]")
    fun hasHebrew(text: String) = HEBREW.containsMatchIn(text)

    /** Two translations that differ only in case, spaces and marks around the words. */
    fun sameText(a: String, b: String): Boolean {
        fun norm(t: String) = t.lowercase().split(Regex("\\s+")).map { it.trim { c -> c in EDGE } }.filter { it.isNotEmpty() }
        return norm(a) == norm(b)
    }

    /**
     * «מכבי דנט שלום, …»: a name and then שלום at the start of a phrase is a greeting («"Маккаби Дент",
     * здравствуйте»), not part of the name («Шломо»). A comma before it says so to the translator (both models,
     * a phone menu). Only within the first [GREETING_AT] words and when the word before has no mark.
     */
    private const val FIND_OUT = "[ושל]{0,2}(?:אבדוק|נבדוק|תבדוק|תבדקי|תבדקו|יבדקו|בדוק|בודקת?|בודקים|אברר|נברר|ברר|מבררת?|דעת|ראות|אראה|נראה)"
    /** The end of the clause, or a word that says when: not «איפה זה עומד בחדר». */
    private const val NO_PLACE = "[,.?!]|$| ו| עכשיו| כרגע| היום"

    /**
     * The recognizer's known slips, fixed for the translator only; the shown Hebrew stays as heard. A real word is replaced
     * only next to the words it is said with in that place.
     */
    private val HEARD_AS = listOf(
        Regex("(?<=(?:^|\\s)למוקד )(?:הניידה|הנידע)(?!\\p{L})") to "המידע",
        Regex("(?<=(?:^|\\s))(?:פתית|פחת) כרטיס(?!\\p{L})") to "פתיחת כרטיס",
        Regex("(?<=(?:^|\\s))(?:[לו]הזמן התרופות|להזמנות תרופות) במשלוח(?!\\p{L})") to "להזמנת תרופות במשלוח",
        // the same menu on 21.12: «היא לא הפסקה, לשירות בשפה» («Это не перерыв»), «אורישות תינוק» («увлажнения ребенка»),
        // «אם נוקט זימון תורים» («Если вы берете запись»)
        Regex("(?<=^|[.!?]\\s)היא לא הפסקה(?=,? ל?שירות בשפה(?!\\p{L}))") to "ללא הפסקה",
        Regex("(?<=(?:^|\\s))(?:אורישות|או רישות|ורישות) תינוק(?!\\p{L})") to "או רישום תינוק",
        Regex("(?<=(?:^|\\s))אם נוקט זימון תורים(?!\\p{L})") to "למוקד זימון תורים",
        Regex("(?<=(?:^|\\s))[בו]מעבר לחברת נטלי(?!\\p{L})") to "למעבר לחברת נטלי",
        Regex("(?<=(?:^|\\s))[בו]חברות בקבוצה אסותא(?!\\p{L})") to "לחברות בקבוצה אסותא",
        Regex("(?<=(?:^|\\s)[ובלמהשכ]{0,2})מכבי פעם(?!\\p{L})") to "מכבי פארם",
        // an office, 23.12: «מוריד חשבון» («загрузитель аккаунта»), an accountant; «רק כתבת ילדים» («детские репортёры»), the child allowance
        Regex("(?<=(?:^|\\s))מוריד חשבון(?!\\p{L})") to "רואה חשבון",
        Regex("(?<=(?:^|\\s)רק )כתבת ילדים(?!\\p{L})") to "קצבת ילדים",
        // 16 hours of saved recordings against a larger recognizer (23.12): the slips that came back in several calls. None of
        // these patterns is in 213,083 correct Hebrew sentences (Tatoeba)
        Regex("(?<!\\p{L})לניתוף(?!\\p{L})") to "לניתוב",
        Regex("(?<!\\p{L})(ב?המתנה) של נציג(?!\\p{L})") to "$1 לנציג",
        Regex("(?<!\\p{L})[למ]מעבר נציג(?!\\p{L})") to "למעבר לנציג",
        Regex("(?<!\\p{L})(ו?ביטול(?: מועד)?) תואר(?!\\p{L})") to "$1 תור",
        Regex("(?<!\\p{L})צ[פב]ייה ב[תט]ורי[ןם](?!\\p{L})") to "צפייה בתורים",
        Regex("(?<!\\p{L})לחזרה לתסריט(?!\\p{L})") to "לחזרה לתפריט",
        // «your column»: a queue and a column sound the same; only with a day or an hour
        Regex("(?<=^|[.!?] )הטור (?=של(?:ך|כם|י) (?:היום|מחר|מחרתיים|ביום|בשעה|לרופאה?)(?!\\p{L}))") to "התור ",
        // «У меня завтра колонка врача» (a Pixel, 29.12): before a doctor or an examination, and after booking or cancelling
        Regex("(?<!\\p{L})([ושכ]{0,2}[הבלמ]?)טור(ים)?(?= (?:של\\p{L}+ )?ל(?:רופא(?:ה|ת|ים)?|דוקטור|ד[\"״]ר|מרפאה|מרפאת|מומחה|בדיקה|בדיקת|בדיקות)(?!\\p{L}))") to "$1תור$2",
        Regex("(?<!\\p{L})(ו?(?:קבעתי|קבענו|קבעת|לקבוע|תקבע|תקבעי|לבטל|ביטלתי|להזמין|הזמנתי|לזמן|להזיז|לדחות|להקדים)(?: (?:לי|לך|לו|לה|לנו|לכם|את))? ה?)טור(?=[,.?!]|$| ל| ב| מחר| חדש| אחר)") to "$1תור",
        // a call, 29.12: the victims of hostile acts as «of a box» and «of a limb», and the area code of a phone with a point in it
        Regex("(?<!\\p{L})(נפגעי פעולות) (?:תיבה|איבר)(?!\\p{L})") to "$1 איבה",
        Regex("(?<![0-9.,-])0\\.([2-9])-(?=[0-9]{3})") to "0$1-",
        Regex("(?<!\\p{L})מכדי(?= שירותי בריאות(?!\\p{L}))") to "מכבי",
        Regex("(?<!\\p{L})([ולב]?מכבי) דנ[דץ](?!\\p{L})") to "$1 דנט",
        Regex("(?<!\\p{L})(ה?קוד) עימות(?!\\p{L})") to "$1 אימות",
        Regex("(?<!\\p{L})לאמור(?= בית ה?השקעות(?!\\p{L}))") to "למור",
        Regex("(?<!\\p{L})שנייה(?= למרפאה(?!\\p{L}))") to "פנייה",
        Regex("(?<!\\p{L})בהצטרפות(?= למכבי,? לביטוחים(?!\\p{L}))") to "להצטרפות",
        Regex("(?<!\\p{L})מונטורים(?=,? פריסת(?!\\p{L}))") to "זימון תורים",
        // a call, 23.12: «רגע, שנייה,» («во-вторых»), «מפתח C++» («ключ C++»), «דיב-אופס» («Диб-упс»), Tirat Carmel heard as «reading»,
        // the city of Modiin («разведка тебе близка»)
        Regex("(?<!\\p{L})(רגע,?) שנייה(?=[,.?]|$)") to "$1 שנייה אחת",
        Regex("(?<!\\p{L})מפתח (?=(?:AS ?400|SAP|C\\+\\+|C#|HTML|Java\\w*|Python|React|Angular|Node|PHP|Android|iOS|Web|BI|RPG|RPA)(?![A-Za-z]))") to "מתכנת ",
        Regex("(?<!\\p{L})מפתח סאפ(?!\\p{L})") to "מתכנת SAP",
        Regex("(?<!\\p{L})(ה?מפתח|מתכנת) (?=(?:ווב|פייתון|אנדרואיד|פול[ -]סט[או]ק)(?!\\p{L}))") to "מתכנת ",
        Regex("(?<!\\p{L})([ובלמה]?)(?:דיב|דייב|דב)[ -]?אופס(?!\\p{L})") to "$1דבאופס",
        Regex("(?<!\\p{L})([ובלמ]?)קריאת הכרמל(?!\\p{L})") to "$1טירת הכרמל",
        Regex("(?<!\\p{L})מודיעין קרוב(?!\\p{L})") to "העיר מודיעין קרובה",
        // the greeting of a call, 22.12: «הלו» heard as «walk» and as the surname Halevi («Халеви, здравствуйте»); the second only as a whole phrase
        Regex("^הלוך(?=,? [^.?!]*מה (?:נשמע|שלומך|קורה|המצב)(?!\\p{L}))") to "הלו",
        Regex("^הלוי(?=, שלום[.!]?$)") to "הלו",
        // a call to a city's hotline, 26.12: «you sent» as the name Elazar, «לרטרינר» («Ретринеру»), «ווקשה» («жестко»), «מכונית של נטושה» (the car was lost), and
        // «משעול», a lane, as «from Saul» and as a plain
        Regex("(?<!\\p{L})([ושכ]{0,2}[הבלמ]?)רטרינר(ית|ים)?(?!\\p{L})") to "$1ווטרינר$2",
        Regex("(?<!\\p{L})אלעזר(?= ל(?:נו|י) (?:תמונ|סרטו|הודע))") to "שלחת",
        Regex("(?<!\\p{L})ווקשה(?!\\p{L})") to "בבקשה",
        Regex("(?<!\\p{L})([ושכ]{0,2}[הבלמ]?מכונית) של נטושה(?!\\p{L})") to "$1 נטושה",
        Regex("(?<!\\p{L})(ו?ב)משאול(?!\\p{L})") to "$1משעול",
        Streets.PLAIN to "$1משעול",
        // «ומה זה השני, …?» («А что другой, …»)
        Regex("(?<!\\p{L})(ו?מה) זה השני(?=[,.?]|$)") to "$1 זה הדבר השני",
        // a call about a job, 27.12: «will call» heard as «will have trouble» («у меня будут проблемы с ними»), the employment bureau as «a weight on the
        // sukkah», a job interview as an idea, «contact with you» as a word that does not exist
        Regex("(?<!\\p{L})([ושכ]{0,2}[אתינמ])תקשה(?= (?:אליי?|אליי?ך|אליו|אליה|אלינו|אליכם|אליכן|אליהם|אליהן)(?!\\p{L}))") to "$1תקשר",
        Regex("(?<!\\p{L})[למ]{0,2}משקלת (?:על הסוכה|ה?תעסוקה)(?!\\p{L})") to "מלשכת התעסוקה",
        Regex("(?<!\\p{L})([ובל]?)ה?רעיון עבודה(?!\\p{L})") to "$1ראיון עבודה",
        // «they will contact you»: three larger recognizers hear the future here
        Regex("(?<!\\p{L})(?:יצרו|ייצרו) התחתח ה?קשר(?!\\p{L})") to "ייצרו איתך קשר",
        Regex("(?<!\\p{L})ה[עי]יצרו(?= אית\\p{L}+ קשר(?!\\p{L}))") to "ייצרו",
        Regex("(?<!\\p{L})התחתח ה?קשר(?!\\p{L})") to "איתך קשר",
        // heard right, but the small model takes the words one by one. «I will check where it stands» («Посмотрим, где это будет»): only after a
        // verb of finding out, and not when a place follows
        Regex("(?<!\\p{L})($FIND_OUT(?: (?:לך|לכם|לי|לנו|איתם|מולם))?) איפה (?:זה|הדבר|העניין) עומד(?=$NO_PLACE)") to "$1 מה הסטטוס",
        Regex("(?<!\\p{L})($FIND_OUT(?: (?:לך|לכם|לי|לנו|איתם|מולם))?) איפה (הבקשה|הפנייה|ההזמנה|הטיפול|התיק)( של\\p{L}+)? עומדת?(?=$NO_PLACE)") to "$1 מה הסטטוס של $2$3",
        // «okay, so they will call» through English is «so that they call» («Хорошо, чтобы они позвонили тебе»)
        Regex("(?<=^|[.!?]\\s)אוקיי, אז (?=(?:הם|הן|הוא|היא) )") to "אוקיי, ",
        // «good day» said as a goodbye («Добрый день, спасибо»)
        Regex("(?<=^|[,.!?] |(?<!\\p{L})(?:תודה|רבה|ביי|להתראות) )(ו?)יום טוב(?: (?:לך|לכם))?(?=[,.!]|$)") to "$1שיהיה יום טוב",
        // «Ты написал мне»: the letter was lost
        Regex("(?<!\\p{L})(שלח(?:ת|ה|ו)? (?:לי|לנו)) מייל(?!\\p{L})") to "$1 אימייל",
        // words of offices and forms, heard as others that sound alike; each checked against sound with a larger recognizer
        Regex("(?<!\\p{L})([ולבמ]?)ה?רעיונות עבודה(?!\\p{L})") to "$1ראיונות עבודה",
        Regex("^שמעים מאוד(?!\\p{L})") to "נעים מאוד",
        Regex("(?<!\\p{L})(ש?)מפקינים(?!\\p{L})") to "$1מפקידים",
        Regex("(?<!\\p{L})רשבה(?= ל(?:י|ך|נו|כם)(?!\\p{L}))") to "רשמה",
        Regex("(?<!\\p{L})ל?רגיל לגלוטן(?!\\p{L})") to "אלרגי לגלוטן",
        Regex("(?<!\\p{L})(ה?קבלות של) (?:הצלע|הציוניה|הצליאר)(?!\\p{L})") to "$1 הצליאק",
        Regex("(?<!\\p{L})(עושים) חבר(?=[,.?!]|$)") to "$1 החזר",
        Regex("(?<!\\p{L})(עוש(?:ה|ים) חישוב) בטעות(?!\\p{L})") to "$1 זכאות",
        Regex("(?<!\\p{L})((?:לכתוב|תכתוב|תכתבי|לשלוח|תשלח|תשלחי) ל(?:י|נו)) באים(?=[,.?!]|$)") to "$1 במייל",
        Regex("(?<!\\p{L})סיכום מדי רפואי(?!\\p{L})") to "סיכום מידע רפואי",
        // after an age, «ובין» is «ובן»: one more child, not «between»
        Regex("(?<!\\p{L})(ב[ןת]) (\\p{L}+|[0-9]+) ובין (?=(?:שנה|שנתיים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר|אחת|שתים|שתיים|[0-9]+)(?!\\p{L}))") to "$1 $2 ו$1 ",
        // a number the recognizer wrote in two pieces: «2 022», «3 00»
        Regex("(?<![0-9][ :.,/-]?|שעה )([1-9][0-9]{0,2}) (0[0-9]{2})(?![0-9]| [0-9])") to "$1$2",
        // «300» in two pieces, but «from 9 00 to 17 00» is a time
        Regex("(?<![0-9][ :.,/-]?|שעה )([1-9]) 00(?= (?:שקל|שקלים|ש\"ח|דולר|יורו|גרם|מטר|איש|אנשים|אלף)(?!\\p{L}))") to "$100",
        Regex("(?<=(?<!\\p{L})(?:[ובמלש]{1,2}-?|ו?עד |ו?עד ה-?))([01]?[0-9]|2[0-3]) 00(?![0-9]| [0-9])") to "$1:00",
        Regex("(?<![0-9][ :.,/-]?|שעה )([1-9][0-9]{0,2}) 00(?![0-9]| [0-9]| (?:בבוקר|בצהריים|בערב|בלילה|עד)(?!\\p{L}))") to "$100",
        // heard right, but the small model takes the words one by one. «I will have you sign papers»
        Regex("(?<!\\p{L})([וש]?)אחתים או?ת(ך|כם|כן) (?:ל|על )ה?(?=(?:מסמכים|טפסים|ניירות)(?!\\p{L}))") to "$1אתן ל$2 לחתום על ",
        Regex("(?<!\\p{L})([וש]?)אחתים או?ת(ך|כם|כן)(?!\\p{L})") to "$1אתן ל$2 לחתום",
        Regex("(?<!\\p{L})([וש]?)נחתים או?ת(ך|כם|כן) (?:ל|על )ה?(?=(?:מסמכים|טפסים|ניירות)(?!\\p{L}))") to "$1ניתן ל$2 לחתום על ",
        Regex("(?<!\\p{L})([וש]?)נחתים או?ת(ך|כם|כן)(?!\\p{L})") to "$1ניתן ל$2 לחתום",
        Regex("(?<!\\p{L})שאני צריכה? להחתים(?!\\p{L})") to "שצריך לחתום",
        // the language school of new immigrants («Студия?»): the dictionary has it with its «Hebrew»; not a television studio
        Regex("(?<=^|[.?!] )(ו?אולפן)(?=\\?)") to "$1 עברית",
        Regex("(?<!\\p{L})((?:לומדת?|לומדים|למדתי|למדת|למדנו|ללמוד|סיימתי|סיימת|סיימנו|עושה|עושים|עשיתי|עשית) ב?אולפן)(?=[,.?!]|$)") to "$1 עברית",
        // moving to Israel is «going up»; not a bus one gets on
        Regex("(?<!\\p{L})(ו?)מאיפה עלית (?=(?:אתה|את) ו)") to "$1מאיזו מדינה הגעתם ",
        Regex("(?<!\\p{L})(ו?)מאיפה עלית(ם|ן)?(?=[,.?!]|$| לישראל| לארץ)") to "$1מאיזו מדינה הגעת$2",
        Regex("(?<!\\p{L})(ו?)לעשות עלייה(?!\\p{L})") to "$1לעלות לישראל",
        Regex("(?<!\\p{L})(ו?)עשינו עלייה(?!\\p{L})") to "$1עלינו לישראל",
        Regex("(?<!\\p{L})(ו?)עשי(תי|ת|תם) עלייה(?!\\p{L})") to "$1עלי$2 לישראל",
        // set phrases: by age, on the receipt, «I will tell you that», «with your permission»
        Regex("(?<!\\p{L})לפי הגילאים(?!\\p{L})") to "לפי הגיל",
        Regex("(?<!\\p{L})([ול]?(?:תסמן|תסמני|תסמנו|סמן))( לי)? בקבלה(?!\\p{L})") to "$1$2 על הקבלה",
        Regex("(?<!\\p{L})(אגיד (?:לך|לכם)) שתדעו? ש(?=\\p{L})") to "$1 ש",
        Regex("(?<=\\p{L})(?<!(?<!\\p{L})(?:ש|ו|ה)?(?:יש|אין|היה|היו|נמצא|נמצאת|נמצאים)) ברשותך,? (?=\\p{L})") to ", אם אפשר, ",
        // «okay?» after what was said, not a question of how one is («Все в порядке?»)
        Regex("(?<=\\p{L}[.!] )(?<!אוקיי[.!] )בסדר\\?") to "טוב?",
        // a phrase of one word: «Ницце» and «Справа»
        Regex("^אחלה(?=[.,!]?$)") to "מצוין",
        Regex("^נכון$") to "נכון.",
    )

    fun heardFix(text: String): String = HEARD_AS.fold(text) { t, (re, to) -> re.replace(t, to) }

    /** Words the small model writes for a greeting שלום: «мир», and the Kazakh «сәлем» / «салем» of the final pass;
     *  «привет» and the noun «приветствие» (a phone menu: «Маккабидент, привет», «Приветствие и добро пожаловать»). */
    private val PEACE = Regex("^(?:[Мм]ир|[Сс][әа]л[еэа]м|[Пп]ривет|[Пп]риветствие)(\\p{P}*)$")
    private val GOOD = Regex("^[Дд]о$")
    private val BYE = Regex("^свидания(\\p{P}*)$")
    /** Hebrew that does say goodbye: then «до свидания» is right. */
    private val FAREWELL = Regex("(?<![\\p{L}])[ול]?(?:להתראות|ביי)(?![\\p{L}])")

    /**
     * «מכבי שלום, אני איה» is a greeting, but the small model writes «Maccabi, мир» even after the comma (Pixel
     * 28.11), and on 0.16.2 «Маккаби, до свидания, я Ая» live and «Маккаби, Сәлем, это Я» in the final pass
     * When the Hebrew greets within its first words, the first of these becomes «здравствуйте».
     */
    fun greetingWords(hebrew: String, words: List<String>): List<String> {
        val he = hebrew.split(' ')
        val at = he.indexOfFirst { it.trim { c -> c in EDGE } == "שלום" }
        // «ביטוח לאומי מרכז מידע טלפוני, שלום.»: a long name of an office, then the greeting
        val afterName = at > 0 && at == he.lastIndex && he[at - 1].endsWith(",") && !hebrew.contains("תודה")
        if (at < 0 || at > GREETING_AT && !afterName) return words
        val peace = words.indexOfFirst { PEACE.matches(it) }
        val bye = if (FAREWELL.containsMatchIn(hebrew)) -1
            else (0 until words.size - 1).firstOrNull { GOOD.matches(words[it]) && BYE.matches(words[it + 1]) } ?: -1
        val i = listOf(peace, bye).filter { it >= 0 }.minOrNull() ?: return words
        val capital = i == 0 || SENTENCE.containsMatchIn(words[i - 1])
        val first = if (capital) "Здравствуйте" else "здравствуйте"
        val out = words.toMutableList()
        if (i == bye) {
            out[i] = first + BYE.matchEntire(words[i + 1])!!.groupValues[1]
            out.removeAt(i + 1)
        } else out[i] = first + PEACE.matchEntire(words[i])!!.groupValues[1]
        return out
    }

    fun greetingComma(text: String): String {
        val words = text.split(' ')
        val at = words.indexOfFirst { it.trimEnd(*EDGE.toCharArray()) == "שלום" }
        if (at < 1 || at > GREETING_AT) return text
        val before = words[at - 1]
        if (before.isEmpty() || before.last() in EDGE || before.removePrefix("ו") == "מה") return text
        return words.mapIndexed { i, w -> if (i == at - 1) "$w," else w }.joinToString(" ")
    }
    const val GREETING_AT = 4
    /** The model talking about the task instead of translating (journal 20261127-195725, E2B on a broken word). */
    private val META = Regex(
        "(?iu)(уточните,?\\s+пожалуйста,?\\s+что|что\\s+именно\\s+(вы\\s+)?(хотите|нужно)\\s+перевести|переводится\\s+как|" +
            "фраза\\s*[\"«„]|\\(\\s*уточнение|не\\s+могу\\s+перевести|пожалуйста,\\s+предоставьте)")

    /**
     * How many of the `new` words to keep when they stop being a translation: a word with Hebrew letters, or the
     * model's words about the task («Уточните, пожалуйста, что именно вы хотите перевести», «… переводится как»).
     * null when all are kept. A meta phrase the `forced` words already hold is not looked at again.
     */
    fun meta(forced: List<String>, new: List<String>, hebrewOk: Boolean = false): Int? {
        val hebrew = if (hebrewOk) null else new.indexOfFirst { HEBREW.containsMatchIn(it) }.takeIf { it >= 0 }
        val shown = forced.joinToString(" ")
        val whole = if (shown.isEmpty()) new.joinToString(" ") else (listOf(shown) + new).joinToString(" ")
        val skip = if (shown.isEmpty()) 0 else shown.length + 1
        val found = META.findAll(whole).map { it.range.first }.firstOrNull { it >= skip - 1 }
        val said = found?.let { at -> maxOf(0, whole.substring(skip.coerceAtMost(at), at).split(' ').count { it.isNotEmpty() }) }
        return listOfNotNull(hebrew, said).minOrNull()
    }

    /** Hebrew digit words, the recognizer's clipped forms too («לוש», «מונה» when the start was lost). */
    private val DIGIT_WORDS: Map<String, Char> = buildMap {
        listOf("אפס", "אחד אחת", "שתיים שניים שתים", "שלוש שלושה לוש", "ארבע ארבעה", "חמש חמישה חמיש",
            "שש שישה", "שבע שבעה", "שמונה מונה", "תשע תשעה").forEachIndexed { v, ws -> for (w in ws.split(" ")) put(w, '0' + v) }
    }

    /**
     * A card that is only digit words, three or more («שלוש ארבע, שש, שמונה…»): the same digits, with the Hebrew's
     * commas, for the screen. Null when any word is not a digit: such text goes to the model.
     */
    fun dictatedDigits(text: String): String? {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.size < 3) return null
        val out = mutableListOf<String>()
        for (t in tokens) {
            val core = t.trim { !it.isLetter() }
            val d = DIGIT_WORDS[core] ?: return null
            val tail = t.substring(t.indexOf(core) + core.length).filter { it == ',' || it == '.' || it == '?' }
            out += d + tail
        }
        return out.joinToString(" ")
    }
}
