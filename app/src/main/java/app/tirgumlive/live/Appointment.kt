package app.tirgumlive.live

/**
 * «תור» is a queue and also an appointment, and the translator writes «очередь» for both: «התור שלך היום ב-11» came out «Ваша очередь
 * сегодня в 11» (a Pixel, 29.12). Where the Hebrew speaks of a time, a doctor or of booking it, and nobody stands in a queue, it is
 * «запись»: the two words have the same gender and the same endings, so nothing around them changes. «היום» alone says nothing: «היום
 * התור שלך לשטוף כלים» (today it is your turn to wash the dishes).
 */
object Appointment {
    private const val START = "(?<!\\p{L})"
    private const val END = "(?!\\p{L})"
    private val SAID = Regex("$START[ושהלמכ]{0,3}תור(?:ים)?$END")
    private val BOOKED = Regex(
        "$START[ובל]{0,2}ב?-?\\d{1,2}:\\d{2}(?!\\d)|${START}ו?ב-?\\d{1,2}(?![\\d:.])|${START}בשעה$END|" +
            "$START[ושהבלמ]{0,3}(?:מחר|מחרתיים|יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי|[א-ו]['׳])|" +
            "רופא(?:ת|ה|ים)?|מרפא(?:ה|ת|ות)|ד[\"״]ר|דוקטור|מומחה|בדיק(?:ה|ת|ות)|" +
            "קבוע|קבעתי|קבענו|קבעת|קבע|קבעו|נקבע|אקבע|תקבע|תקבעי|" +
            "בטל|ביטל(?:תי|נו|ת|ו)?|הזיז|זמן תור|הזמין|הזמנתי|דחות|הקדים|זימון)$END")
    private val QUEUE = Regex("$START[ושה]{0,2}(?:בתור|עומד(?:ת|ים|ות)?|עמד(?:תי|נו|ת|ו)?|לעמוד|מחכ(?:ה|ים|ות)|לחכות|הגיע|ארוך|ארוכים|ראשון ב?תור)$END")
    private val RUSSIAN = Regex("(?iu)(?<![\\p{L}\\p{N}])(?<!в )(?<!свою )(?<!первую )(очеред)(ь|и|ью|ей|ям|ями|ях)(?!\\p{L})")

    /** [ru] with «запись» for «очередь» where [he] speaks of an appointment. */
    fun fix(he: String, ru: String): String =
        // a time is said in words, «באחת עשרה»: looked for as the translator gets it, in figures
        if (!RUSSIAN.containsMatchIn(ru) || !SAID.containsMatchIn(he) || QUEUE.containsMatchIn(he) || !BOOKED.containsMatchIn(TranslatorText.hebrew(he))) ru
        else RUSSIAN.replace(ru) { m -> (if (m.value[0].isUpperCase()) "Запис" else "запис") + m.groupValues[2] }
}
