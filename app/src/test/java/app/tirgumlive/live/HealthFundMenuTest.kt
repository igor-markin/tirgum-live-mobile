package app.tirgumlive.live

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A health fund's phone menu: what the recognizer wrote, what the translator is given and what comes out. */
class HealthFundMenuTest {
    @Before fun load() = SharedTerms.load(File("src/main/assets/tirgum-core/terms.tsv").readText())

    @After fun back() = SharedTerms.unload()

    /** As [ClauseMt] and the engine prepare a phrase. */
    private fun given(he: String) = Terms.mark(TranslatorText.hebrew(MenuWords.fix(LiveText.heardFix(he))))

    private fun terms(he: String) = given(he).second.map { SharedTerms.resolve(it, "") }

    private fun m(i: Int) = Terms.markOf(i)

    @Test fun wholePhrases() {
        for ((he, ru) in listOf(
            "למוקד התפתחות הילד, אנא הקישו 3." to "По вопросам развития ребёнка",
            "להזמן התרופות במשלוח, אנא הקישו 3." to "Чтобы заказать доставку лекарств",
            "במעבר לחברת נטלי, לצורך הזמנת רופא לביקור בית, אנא קישור 6," to "Чтобы вызвать врача на дом через компанию «Натали»",
            "לחזרה לתפריט קודם, אנא הקישו תשע," to "Чтобы вернуться в предыдущее меню",
            "לחזרה לתפריט הקודם, אנא הקישו תשע," to "Чтобы вернуться в предыдущее меню",
            "לשמי החוזרת, אנא הקישו 0." to "Чтобы прослушать ещё раз",
            "בשמיעה חוזרת, אנא הקישו 0." to "Чтобы прослушать ещё раз",
            "המערכת ממתינה לבחירתכם" to "Система ждёт вашего выбора",
            "בחברות בקבוצה אסותא, מכבי דנט, מכבי טבעי, או בית בלב, אנא קישו חמש," to
                "Компании группы: Ассута, Maccabi Dent, Маккаби Тивъи или Бейт Балев",
        )) assertEquals(he, listOf(ru), terms(he))
    }

    @Test fun aListOfServices() {
        assertEquals(listOf("по вопросам: открытие медицинской карты", "продление постоянного рецепта", "статус направления", "Маккаби Фарм"),
            terms("לפעולות עצמאיות בנושא פתית כרטיס, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארמהמה, אנארקי שהוא 8").sortedBy {
                listOf("по", "пр", "ст", "Ма").indexOf(it.take(2)) })
    }

    @Test fun theButtonStaysWithItsItem() {
        assertEquals("${m(0)}, לחצו 4.", given("למוקדי ייעוץ רפואי ומרשמים. נאנה הקיש ארבעה,").first)
        assertEquals("${m(0)}, לחצו ${m(1)} 3.", given("להזמנת תרופות במשלוח, אנא הקישו כוכבית3.").first)
        assertEquals("нажмите звёздочку 3", TranslatorText.russian("нажмите звёздочка 3"))
    }

    @Test fun ordinarySpeechIsLeftAlone() {
        for (he in listOf("אני אעשה הפסקה. אנא חכו.", "העבודה ללא הפסקה מעייפת.", "בהצטרפות למכבי תקבלו מתנה.", "הבת שלי לשמיעה חוזרת."))
            assertEquals(he, he, TranslatorText.hebrew(MenuWords.fix(LiveText.heardFix(he))))
        assertEquals(emptyList<String>(), given("העבודה ללא הפסקה מעייפת.").second)
    }
}
