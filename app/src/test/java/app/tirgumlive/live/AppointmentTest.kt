package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** «תור» as an appointment is «запись», as a queue or a turn it stays «очередь». */
class AppointmentTest {
    @Test fun anAppointment() {
        for ((he, was, now) in listOf(
            Triple("התור שלך היום באחת עשרה", "Ваша очередь сегодня в 11", "Ваша запись сегодня в 11"),
            Triple("התור שלך היום ב-11", "Ваша очередь сегодня в 11", "Ваша запись сегодня в 11"),
            Triple("התור שלך ביום שני בשעה 10:30", "Ваша очередь в понедельник в 10:30.", "Ваша запись в понедельник в 10:30."),
            Triple("יש לי תור לרופא מחר", "У меня очередь к врачу завтра", "У меня запись к врачу завтра"),
            Triple("אני רוצה לבטל את התור", "Я хочу отменить очередь", "Я хочу отменить запись"),
            Triple("אין תורים פנויים לרופאת עור", "Нет свободных очередей к дерматологу", "Нет свободных записей к дерматологу"),
        )) assertEquals(he, now, Appointment.fix(he, was))
    }

    @Test fun aQueueOrATurn() {
        for ((he, ru) in listOf(
            "אני עומד בתור לרופא" to "Я стою в очереди к врачу",
            "יש תור ארוך במרפאה" to "В поликлинике длинная очередь",
            "הגיע התור שלך" to "Подошла ваша очередь",
            "היום התור שלך לשטוף כלים" to "Сегодня твоя очередь мыть посуду",
            "קודם כל תקבע תור" to "В первую очередь назначьте время",
            "מחר נלך לשם" to "Завтра очередь за нами",
        )) assertEquals(he, ru, Appointment.fix(he, ru))
    }

    /** «Твой поворот сегодня в 11»: the translator is given the appointment as a mark. */
    @Test fun anAppointmentIsNoBend() {
        fun marks(he: String) = Terms.mark(TranslatorText.hebrew(LiveText.heardFix(he))).second
        for (he in listOf("התור שלך היום באחת עשרה", "התור שלך היום באחת עשרה.", "התור שלכם ביום שני בשעה 10:30", "הטור שלך היום באחת עשרה."))
            assertEquals(he, listOf("ваша запись"), marks(he))
        assertEquals(listOf("моя запись"), marks("התור שלי מחר ב-9."))
        for (he in listOf("היום התור שלך לשטוף כלים", "התור שלך לשטוף כלים.", "הגיע התור שלך.", "הטור שלך בעיתון יפה."))
            assertEquals(he, emptyList<String>(), marks(he))
        assertEquals("הטור שלך בעיתון יפה.", LiveText.heardFix("הטור שלך בעיתון יפה."))
    }

    @Test fun theDayAfterTheMarkIsNoNewSentence() {
        val m = Terms.markOf(0)
        assertEquals("ваша запись сегодня в 11", Terms.unmark("$m Сегодня в 11", listOf("ваша запись")))
        assertEquals("ваша запись. Сегодня в 11", Terms.unmark("$m. Сегодня в 11", listOf("ваша запись")))
        assertEquals("ваша запись Наташе", Terms.unmark("$m Наташе", listOf("ваша запись")))
    }

    /** «У меня завтра колонка врача»: a column that sounds the same (a Pixel, 29.12). */
    @Test fun aColumnForADoctor() {
        for ((he, now) in listOf(
            "יש לי טור לרופא מחר." to "יש לי תור לרופא מחר.",
            "הטור שלי לרופאת עור" to "התור שלי לרופאת עור",
            "אין טורים לבדיקת דם" to "אין תורים לבדיקת דם",
            "אני רוצה לקבוע טור." to "אני רוצה לקבוע תור.",
            "אפשר לבטל את הטור?" to "אפשר לבטל את התור?",
        )) assertEquals(he, now, LiveText.heardFix(he))
        for (he in listOf("יש לי טור בעיתון", "הטור השלישי בטבלה", "קבענו טורים בטבלה", "עמדנו בטור ארוך"))
            assertEquals(he, he, LiveText.heardFix(he))
    }

    /** The drafts and the final text both go through [ClauseMt]. */
    @Test fun theTranslatorGivesIt() {
        val mt = ClauseMt(object : RawModel {
            override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String) = "Ваша очередь сегодня в 11"
            override fun lastCallInfo() = emptyMap<String, Any?>()
        }) {}
        assertEquals("Ваша запись сегодня в 11", mt.generate("התור שלך היום באחת עשרה", "", emptyList(), close = true).words.joinToString(" "))
        assertEquals("Ваша запись сегодня в 11", mt.polish("התור שלך היום באחת עשרה", "Ваша очередь сегодня в 11"))
    }
}
