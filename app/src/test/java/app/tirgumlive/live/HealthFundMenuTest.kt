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
                "Компании группы: Ассута, Маккаби Дент, Маккаби Тивъи или Бейт Балев",
        )) assertEquals(he, listOf(ru), terms(he))
    }

    /** A call of 21.12 in the recognizer's own words. */
    @Test fun theMenuOf21December() {
        for ((he, ru) in listOf(
            "היא לא הפסקה, לשירות בשפה העברית, אנא קישוחת," to "Круглосуточно",
            "להצטרפות למכבי, לביטוחים המשלימים, אורישות תינוק. אנא הקישוב כוכבית אחת." to
                "Вступление в Маккаби, дополнительное страхование или регистрация ребёнка",
            "אם נוקט זימון תורים, פריסת שירותים ושעות פעילות, ענקי שהוא אחת." to "Запись на приём, перечень услуг и часы работы",
            "לחברות בקבוצה אסותא, מכבי דנט, מכבי טבעי או בית בלב, אנא קישומש," to
                "Компании группы: Ассута, Маккаби Дент, Маккаби Тивъи или Бейт Балев",
            "ומעבר לחברת נטלי, לצורך הזמנת רופא לביקור בית, אנא קישור 6," to "Чтобы вызвать врача на дом через компанию «Натали»",
            "לרכישת ביטוח חו\"ל או קבלת מידע בנושא ביטוח חו\"ל, אנא קישור 7." to "Чтобы купить страховку для поездок за границу или узнать о ней",
        )) assertEquals(he, ru, terms(he).first())
        assertEquals("${m(0)}, לחצו 5.", given("לחברות בקבוצה אסותא, מכבי דנט, מכבי טבעי או בית בלב, אנא קישומש,").first)
        assertEquals("${m(0)}, ${m(1)}, לחצו 1.", given("היא לא הפסקה, לשירות בשפה העברית, אנא קישוחת,").first)
        // a break is a break
        for (he in listOf("היא לא הפסקה לדבר.", "אם נוקט צעדים, זה יעזור.")) assertEquals(he, he, LiveText.heardFix(he))
    }

    @Test fun everyNumberGluedToPress() {
        for ((word, digit) in listOf("קישואפס" to 0, "קישוחת" to 1, "הקישותיים" to 2, "קישולוש" to 3, "הקישוארבע" to 4, "קישומש" to 5,
            "הקישומש" to 5, "קישוחמש" to 5, "קישושש" to 6, "קישושבע" to 7, "הקישושמונה" to 8, "קישותשע" to 9)) {
            assertEquals(word, "אנא הקישו-$digit,", MenuWords.fix("אנא $word,"))
            assertEquals(word, true, MenuWords.button("למוקד המידע, אנא $word,".split(" ")))
        }
    }

    @Test fun aListOfServices() {
        assertEquals(listOf("по вопросам: открытие медицинской карты", "продление постоянного рецепта", "статус направления", "заказ лекарств в Маккаби Фарм"),
            terms("לפעולות עצמאיות בנושא פתית כרטיס, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארמהמה, אנארקי שהוא 8").sortedBy {
                listOf("по", "пр", "ст", "за").indexOf(it.take(2)) })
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
