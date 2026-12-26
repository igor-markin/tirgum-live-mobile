package app.tirgumlive.live

/**
 * Streets named after a plant. The translator reads such a name as the plant: «במשעול האלון» («на дубовой дорожке»), «ברחוב האלון»
 * («на Оук-стрит»), and the address is lost. A street's word with a name of [NAMES] is a term whose Russian is the name as it sounds.
 */
object Streets {
    /** The street's word, its Russian in six cases (the nominative first) and what stands before the name. */
    private class Kind(val he: String, val cases: List<String>, val before: String = "")

    private val STREET = listOf("улица", "улицы", "улице", "улицу", "улицей", "улице")
    private val KINDS = listOf(
        Kind("רחוב", STREET),
        // a lane of a neighbourhood: its word is a part of the name
        Kind("משעול", STREET, "Мишоль "),
        Kind("סמטת", listOf("переулок", "переулка", "переулку", "переулок", "переулком", "переулке")),
        Kind("שדרות", listOf("бульвар", "бульвара", "бульвару", "бульвар", "бульваром", "бульваре")),
    )

    private val NAMES = mapOf(
        "אורן" to "Орен", "אלה" to "Эла", "אלון" to "Алон", "ארז" to "Эрез", "אשל" to "Эшель", "ברוש" to "Брош", "גפן" to "Гефен",
        "דובדבן" to "Дувдеван", "דולב" to "Долев", "דקל" to "Декель", "הדס" to "Хадас", "זית" to "Заит", "חבצלת" to "Хавацелет",
        "חרוב" to "Харув", "חרצית" to "Харцит", "יסמין" to "Ясмин", "כלנית" to "Каланит", "לילך" to "Лилах", "לימון" to "Лимон",
        "מורן" to "Моран", "נורית" to "Нурит", "נרקיס" to "Наркис", "סביון" to "Савьон", "סחלב" to "Сахлав", "ערבה" to "Арава",
        "צבעוני" to "Цивони", "צאלון" to "Цеэлон", "רימון" to "Римон", "רקפת" to "Ракефет", "שיטה" to "Шита", "שקד" to "Шакед",
        "תאנה" to "Теэна", "תומר" to "Томер", "תמר" to "Тамар",
    )

    /** The rows of the dictionary ([SharedTerms.load]), with the columns of terms-app.tsv. */
    val rows: String by lazy {
        KINDS.flatMap { k ->
            NAMES.flatMap { (he, ru) ->
                listOf(he to ru, "ה$he" to "ха-$ru").map { (h, r) ->
                    val said = k.cases.map { "$it ${k.before}$r" }
                    listOf("${k.he} $h", said[0], "", "inline-forced", "speech", "places", "streets", "yes", said.drop(1).joinToString("|")).joinToString("\t")
                }
            }
        }.joinToString("\n")
    }

    /** The term [he] of the dictionary is a street of [rows]. */
    fun named(he: String): Boolean = KINDS.any { he.startsWith(it.he + " ") } && he.substringAfter(' ').let { it in NAMES || it.removePrefix("ה") in NAMES }

    /** «משעול» heard as «מישור» (a plain) before a street's name: there is no plain of oaks. */
    val PLAIN = Regex("(?<!\\p{L})(ו?[בלמ])מישור(?= ה?(?:${NAMES.keys.joinToString("|")})(?!\\p{L}))")
}
