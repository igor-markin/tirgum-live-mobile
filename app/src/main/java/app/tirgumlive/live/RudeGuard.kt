package app.tirgumlive.live

/**
 * Swear words the speaker did not say. A word the recognizer misheard came out of the translator as an obscenity
 * («לביטוחים הנוסלמים», supplementary insurance, went «страхования шлюх»). A rude Russian word stays only when the source has a
 * rude word too; else [UNCLEAR] stands in its place. Obscenities only: «идиот», «урод» are things people say, and stay.
 */
object RudeGuard {
    const val UNCLEAR = "[неразборчиво]"

    /** Whole Russian words, by their beginnings; with «-» at the end only these exact forms. */
    private val RUSSIAN = Regex("(?iu)(?<![\\p{L}\\p{N}])(?:" + listOf(
        "шлюх\\p{L}*", "шлюш\\p{L}*", "проститут\\p{L}*", "потаскух\\p{L}*", "потаскуш\\p{L}*", "шалав\\p{L}*", "бля", "бляд\\p{L}*", "блят\\p{L}*",
        "(?:на|по|ни|до|от|за|о)?ху[йяеёию]\\p{L}{0,8}", "(?:рас|с|в|на|за|о|от|под|при|про|ис)?пизд\\p{L}*", "(?:за|у|вы|на|от|до|подъ|въ|разъ|съ|долбо|по|про)?[её]б(?!итд)(?:а|у|л|н|о|и|ё|ыр)\\p{L}*",
        "сук(?:а|и|у|ой|е|ам|ами|ах)", "сучк\\p{L}*", "суч(?:ий|ья|ье|ьи|ьего|ьей)", "муда(?:к|ч)\\p{L}*", "мудил\\p{L}*", "говн\\p{L}*", "дерьм\\p{L}*",
        "жоп\\p{L}*", "[гк][ао]ндон\\p{L}*", "п[еи]д[оа]р(?!к)\\p{L}*", "педик(?:а|и|ов|у|ом|ам|ами|е)?", "ублюд\\p{L}*",
        "дрочи\\p{L}*", "трах(?:а|н)\\p{L}*",
    ).joinToString("|") + ")(?![\\p{L}\\p{N}])")

    /** The same in Hebrew, with its prefixes, and in English. */
    private val SAID = Regex("(?iu)(?<!\\p{L})(?:[ובלמהשכ]{0,3}(?:זונ[הו]\\p{L}*|שרמוט\\p{L}*|פרוצ\\p{L}*|זנות|זין|זיין|לזיין|תזד\\p{L}*|מזד\\p{L}*|להזד\\p{L}*|מזוי\\p{L}*|כוס(?:אמק|אומו|\\s?אמ)\\p{L}*|חרא|תחת|" +
        "מניאק\\p{L}*|ממזר\\p{L}*|כלב[הת]\\p{L}*|הומו\\p{L}*|קונדומ?\\p{L}*)|" +
        "fuck\\w*|shit\\w*|bitch\\w*|whore\\w*|slut\\w*|prostitut\\w*|asshole\\w*|ass|bastard\\w*|crap|cunt\\w*|dick)(?!\\p{L})")

    /** [ru] without the rude words that [source] has no counterpart of, and how many were taken out. */
    fun clean(source: String, ru: String): Pair<String, Int> {
        val found = RUSSIAN.findAll(ru).count()
        if (found == 0 || SAID.containsMatchIn(source)) return ru to 0
        return RUSSIAN.replace(ru, Regex.escapeReplacement(UNCLEAR)) to found
    }
}
