package app.tirgumlive.live

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
            "לשמיעה חוזרת, אנא הקישו 0." to "Чтобы прослушать ещё раз",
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
            terms("לפעולות עצמאיות בנושא פתית כרטיס, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פעם, אנארקי שהוא 8").sortedBy {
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

    /** The National Insurance's menu says «נא להקיש»; a call of 28.12 in the recognizer's own words. */
    @Test fun theNationalInsurance() {
        for ((he, ru) in listOf(
            "לעברית, נא להקיש אחת." to "Для обслуживания на иврите",
            "והזמנת אישורים, טפסים וקוד לאינטרנט, נעלה את איש אחת." to "Заказ справок, бланков и кода для сайта",
            "ללורהת אל-ערבייה, ארג'ה עד" to "Для обслуживания на арабском (фраза на арабском)",
            "לתשלום בכרטיסי אשראי בנושאי גבייה וגמלאות, נעלי עקיש 2." to "Оплата кредитной картой: взносы и пособия",
            "לשעות קבלת קהל בסניפים, נא להקיש שלוש," to "Часы приёма посетителей в отделениях",
            "לזימון תור לקבלת קהל בסניפים. נא להקיש ארבע." to "Запись на приём в отделении",
            "למידה כללי בנושא מענק ילדים, קצבת ילדים וגיל פרישה. נא להקיש חמש" to "Общая информация по темам:",
            "בכל עת ניתן להקיש כוכבית לחזרה לתפריט ראשי או אפס לתפריט קודם." to
                "В любой момент можно нажать звёздочку, чтобы вернуться в главное меню, или 0, чтобы вернуться в предыдущее",
        )) assertEquals(he, ru, terms(he).firstOrNull())
        assertEquals("${m(0)}, לחצו 1.", given("והזמנת אישורים, טפסים וקוד לאינטרנט, נעלה את איש אחת.").first)
        assertEquals("${m(0)}, לחצו 2.", given("לתשלום בכרטיסי אשראי בנושאי גבייה וגמלאות, נעלי עקיש 2.").first)
        // the second call
        assertEquals("${m(0)}, לחצו 1.", given("להזמנת אישורים, טפסים וקוד לאינטרנט, נעליה כאיש אחת.").first)
        assertEquals("${m(0)}, לחצו 2.", given("לתשלום בכרטיסי אשראי בנושאי גבייה וגמלאות, נעלה הקיש 2.").first)
        assertEquals("${m(0)}, לחצו 3", given("לשעות קבלת קהל בסניפים, נעלי הקיש 3").first)
        assertEquals("${m(0)}.", given("בכל עת ניתן להקיש כוכבית לחזרה לתפריט ראשי או אפס לתפריט קודם.").first)
        for (he in listOf("נעלי ספורט 2 זוגות", "נעלה את איש הקשר", "למידה כללית")) assertEquals(he, MenuWords.fix(he))
    }

    /** The National Insurance again, 29.12 16:29, in the recognizer's own words. */
    @Test fun theNationalInsuranceOf29December() {
        for ((he, ru, key) in listOf(
            Triple("למוקד מילואים נא להקיש שמונה,", "Центр для резервистов (милуим)", 8),
            Triple("למוקד מילואים נא להקיף שמונה,", "Центр для резервистов (милуим)", 8),
            Triple("בתשלום בכרטיסי אשראי בנושא גביעה בגמלאות, נא להקיש 2", "Оплата кредитной картой: взносы и пособия", 2),
            Triple("ותשלום בכרטיסי אשראי בנושא גבייה בגמלאות, נא להקיש 2", "Оплата кредитной картой: взносы и пособия", 2),
            Triple("בשעות קבלת קהל בסניפים, נא לה קיש 3", "Часы приёма посетителей в отделениях", 3),
            Triple("בשעות קבלת קהל בסניפים, נא להקיז' 3.", "Часы приёма посетителей в отделениях", 3),
            Triple("לזימון תואר, קבלת קהל בסניפים, נא להקיש, 4", "Запись на приём в отделении", 4),
            Triple("מוקד ביטוח בריאות נע להקיש שש.", "Центр медицинского страхования", 6),
            Triple("מוקד מעסיקים, נע להקיש, שבע,", "Центр для работодателей", 7),
            Triple("מוקד מעסיקים, נע להקיש, 7,", "Центр для работодателей", 7),
            Triple("מוקד מידע אישי, נע להקיש, 9", "Центр личной информации", 9),
        )) {
            assertEquals(he, listOf(ru), terms(he))
            assertTrue(he, Regex("${m(0)},? לחצו $key[.,]?").matches(given(he).first))
            assertTrue(he, MenuWords.button(he.split(" ")))
        }
        for ((he, ru) in listOf(
            "למענה בנושא נפגעי פעולות תיבה, יש לפנות למספר 0.2-626-999." to "По вопросам пострадавших от враждебных действий",
            "למענה בנושא נפגעי פעולות איבר, יש לפנות למספר 0.2-626-999." to "По вопросам пострадавших от враждебных действий",
            "השיחה מהווה הסכמה מצידך לשמירת המידע שימסר על ידך בהתאם לדין." to
                "Разговор означает ваше согласие на хранение сообщённых вами сведений по закону",
            "עקב עומס פניות וזמן ההמתנה הארוך מהרגיל." to "Из-за большого числа обращений ждать дольше обычного",
            "בכל עת ניתן להקיש כוכבית וחזרה לתסריט ראשי, או אפס לתסריט קודם." to
                "В любой момент можно нажать звёздочку, чтобы вернуться в главное меню, или 0, чтобы вернуться в предыдущее",
        )) assertEquals(he, listOf(ru), terms(he))
        assertEquals("בעברית? נא להקיש 1.", MenuWords.fix("בעברית? נא להגיש 1."))
        assertEquals(listOf("Национальное", "страхование,", "здравствуйте."),
            LiveText.greetingWords("ביטוח לאומי מרכז מידע טלפוני, שלום.", listOf("Национальное", "страхование,", "привет.")))
    }

    /** The translator lost «press 8», and the item is then translated without it ([TranslatorText.withPress]). */
    @Test fun anItemWhoseButtonWasLost() {
        for ((he, ru) in listOf(
            "למוקד מילואים נא להקיש שמונה," to "Центр для резервистов (милуим), нажмите 8.",
            "מוקד ביטוח בריאות נע להקיש שש." to "Центр медицинского страхования, нажмите 6.",
            "מוקד מעסיקים, נע להקיש, שבע," to "Центр для работодателей, нажмите 7.",
            "מוקד מידע אישי, נע להקיש, 9" to "Центр личной информации, нажмите 9.",
            "בשעות קבלת קהל בסניפים, נא לה קיש 3" to "Часы приёма посетителей в отделениях, нажмите 3.",
            "בתשלום בכרטיסי אשראי בנושא גביעה בגמלאות, נא להקיש 2" to "Оплата кредитной картой: взносы и пособия, нажмите 2.",
        )) {
            val source = TranslatorText.hebrew(MenuWords.fix(LiveText.heardFix(he)))
            assertEquals(he, ru, TranslatorText.withPress(source, "В Резервный центр") { Terms.translate(it) { marked -> marked }.first })
        }
    }

    @Test fun wordsLikeThatMenuStay() {
        for (he in listOf("נא להגיש 3 טפסים", "נא להקיף 2 תשובות", "הוא נע 7 מטר")) assertEquals(he, MenuWords.fix(he))
        for (he in listOf("בשעות קבלת קהל בסניפים אפשר להיכנס.", "ותשלום בכרטיס אשראי אפשרי.", "מוקד מעסיקים סגור היום."))
            assertEquals(he, emptyList<String>(), given(he).second)
        val words = listOf("Спасибо", "вам", "всем,", "привет.")
        assertEquals(words, LiveText.greetingWords("אז אני רוצה להגיד תודה לכולם, שלום.", words))
    }

    /** The recognizer lost a digit of the phone: it is marked, not guessed. */
    @Test fun aPhoneWithoutADigit() {
        assertEquals("למספר 02-626-999.", LiveText.heardFix("למספר 0.2-626-999."))
        assertEquals("0.2-0.5", LiveText.heardFix("0.2-0.5"))
        for (he in listOf("למספר 02-626-999.", "050-123-456", "054-12345678")) assertTrue(he, NumberGuard.brokenPhone(he))
        for (he in listOf("למספר 02-626-9999.", "050-1234567", "0501234567", "תעודת זהות 052345678", "077-123-4567", "02-05-2026", "02-05-26", "בין 08-10", "1-800-123-456", "6050*", "מחיר 0.25"))
            assertEquals(he, false, NumberGuard.brokenPhone(he))
    }

    /** The menu of a health fund as another recognizer wrote it (docs/tinyasr.md): the rules know its spellings too. */
    @Test fun moreSpellingsOfPressAreUnderstood() {
        val said = listOf("אנא הקישוב כוכבית אחת." to '1', "אנא קישו אחת." to '1', "אנא הקישו 2." to '2', "אנא הקישו 8" to '8', "אנא קיש הוא שלוש," to '3',
            "הקיש ארבע," to '4', "אנא הקישואו כוכבית 3." to '3', "אנא קישוב חמש," to '5', "אנא קישוק שש" to '6', "אנא קישוק 7" to '7',
            "אנא קישוש 8" to '8', "אנא עקישו תשע." to '9', "אנא קישו אפס." to '0')
        val missed = said.filterNot { (he, _) -> MenuWords.button(("למוקד המידע $he").split(" ")) }.map { it.first }
        assertEquals(emptyList<String>(), missed)
        for ((he, key) in said) assertEquals(he, key, MenuWords.digit(MenuWords.fix("למוקד המידע $he").split(" ").last()))
    }

    /** A call, 28.12 16:43: the 7 and the 9 were not understood, so two items came as one card. */
    @Test fun aButtonWithoutItsPressAndOneGluedToIt() {
        assertEquals("לרכישת ביטוח חו״ל, אנא הקישו 7, לפעולות עצמאיות", MenuWords.fix("לרכישת ביטוח חו״ל, אנא שבע, לפעולות עצמאיות"))
        assertTrue(MenuWords.button("לרכישת ביטוח חו״ל, אנא שבע,".split(" ")))
        assertEquals("please five minutes", "אנא חמש דקות", MenuWords.fix("אנא חמש דקות"))
        assertEquals("לחזרה לתסריט קודם, אנא הקישו-9 לשמיעה חוזרת", MenuWords.fix("לחזרה לתסריט קודם, אנא הקישוטשה לשמיעה חוזרת"))
        assertTrue(MenuWords.button("לחזרה לתסריט קודם, אנא הקישוטשה".split(" ")))
        assertEquals("קישוטים יפים וקישורים", MenuWords.fix("קישוטים יפים וקישורים"))
        assertEquals("נא להקיש שנית, למוקד", MenuWords.fix("נא לעקישנית, למוקד"))
    }
}
