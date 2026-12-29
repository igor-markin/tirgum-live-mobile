package app.tirgumlive.live

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Rules that spoiled a right meaning (a review of 29.12): numbers, everyday words, days, and a wrong number shown as ready. The phrases are made up. */
class MeaningKeptTest {
    @Before fun load() = SharedTerms.load(File("src/main/assets/tirgum-core/terms.tsv").readText(), File("src/main/assets/terms-app.tsv").readText())
    @After fun unload() = SharedTerms.unload()

    private fun he(s: String) = TranslatorText.hebrew(LiveText.heardFix(s))
    private fun all(vararg cases: Pair<String, String>) = assertEquals(cases.joinToString("\n") { it.second }, cases.joinToString("\n") { he(it.first) })

    @Test fun aNumberAfterToday() = all(
        "התור שלך היום באחת עשרה" to "התור שלך היום ב-11",
        "הפגישה היום באחת עשרה וחצי" to "הפגישה היום ב-11:30",
        "היום שלוש מאות חמישים שקל" to "היום 350 שקל",
        "היום חמישה עשר לחודש" to "היום 15 לחודש",
        "ביום שני בבוקר" to "ביום שני בבוקר",
        "גר בבאר שבע" to "גר בבאר שבע")

    @Test fun aHalfIsATimeOnlyOfAnHour() = all(
        "שניים וחצי מיליגרם" to "2.5 מיליגרם",
        "שתיים וחצי טבליות" to "2.5 טבליות",
        "שלושה וחצי מיליון" to "3.5 מיליון",
        "חמישה וחצי אחוז" to "5.5 אחוז",
        "דירת שלושה וחצי חדרים" to "דירת 3.5 חדרים",
        "חמש וחצי שעות" to "5.5 שעות",
        "עשר ורבע קילו" to "10.25 קילו",
        "היא בת שלוש וחצי" to "היא בת 3.5",
        "פי שתיים וחצי" to "פי 2.5",
        "נפגש בעשר וחצי מחר" to "נפגש ב-10:30 מחר",
        "בשמונה וחצי" to "ב-8:30",
        "שמונה וחצי." to "8:30.",
        "בארבע וחצי לפנות בוקר" to "ב-4:30 לפנות בוקר",
        "מתשע וחצי עד עשר ורבע" to "מ-9:30 עד 10:15",
        "בשעה עשר וחצי" to "בשעה 10:30")

    @Test fun yearsAreNotTheDigitTwo() {
        assertEquals(null, LiveText.dictatedDigits("שלוש ארבע שנים."))
        assertEquals("3 4 6", LiveText.dictatedDigits("שלוש ארבע שש"))
    }

    @Test fun aYearOfBirthAfterItsMonth() = all(
        "עשרים ושבע לשבע אלף תשע מאות שמונים ואחת" to "27 ל-7 1981",
        "עד שבעת אלפים תשע מאות" to "עד 7900")

    @Test fun hoursInTwoPieces() = all(
        "מ-9 00 עד 17 00" to "מ-9:00 עד 17:00",
        "ב-9 00 בבוקר" to "ב-9:00 בבוקר",
        "זה עולה 3 00 שקל" to "זה עולה 300 שקל",
        "עלה ל-3 00 שקל" to "עלה ל-300 שקל",
        "בשעה 3 00" to "בשעה 3 00")

    @Test fun doYouHaveIsNotWithYourPermission() {
        assertEquals("האם יש ברשותך תעודת זהות?", LiveText.heardFix("האם יש ברשותך תעודת זהות?"))
        assertEquals("אני, אם אפשר, אשאל שאלה", LiveText.heardFix("אני ברשותך, אשאל שאלה"))
    }

    private fun terms(he: String): List<String> = Terms.mark(he).let { (out, ru) -> ru.map { SharedTerms.resolve(it, "") } + if ("Docker" in out) listOf("Docker") else emptyList() }

    @Test fun everydayWordsAreNoTerms() {
        for (s in listOf("אני רוצה לפגוש אותך", "שמח שלפגוש אותך", "מותק", "הן מקבלות", "הנשים שמקבלות", "הצעות מחברות שונות", "מבזק חדשות", "למה אתה שותק",
            "שאלה כללית", "הרדמה כללית", "בחירה לאומית", "הזיני את הקוד", "יש לי כאב דוקר", "הפנייה שלך התקבלה"))
            assertEquals(s, emptyList<String>(), terms(s))
        assertEquals(listOf("больничная касса Клалит"), terms("אני בקופת חולים כללית"))
        assertEquals(listOf("Клалит"), terms("אני מבוטח של כללית"))
        assertEquals(listOf("Клалит"), terms("כללית"))
        assertEquals(listOf("бампер"), terms("הפגוש נשבר"))
        assertEquals(listOf("квитанции"), terms("שמור את הקבלות"))
        assertEquals(listOf("направление"), terms("תביא את ההפניה"))
        assertEquals(listOf("направление", "врач-специалист"), terms("הפנייה שלך לרופא מומחה"))
        assertEquals(listOf("Docker"), terms("מריצים את זה עם דוקר על השרת"))
    }

    @Test fun aRightDayStays() {
        for ((he, ru) in listOf(
            "היום הראשון שיש לי זה ברביעי" to "Первый день, который у меня есть, это среда",
            "ביום השני לטיפול תבוא בשלישי" to "На второй день лечения приходите во вторник",
            "ניפגש בערב שבת" to "Встретимся вечером в пятницу",
        )) {
            assertEquals(ru, WeekdayGuard.fix(he, ru).first)
            assertEquals("$he: the draft is not cut", null, WeekdayGuard.unheard(he, "", ru.split(" ")))
        }
        assertEquals("Приходите во вторник", WeekdayGuard.fix("תבוא ביום שלישי", "Приходите в среду").first)
        assertEquals("Приходите в субботу", WeekdayGuard.fix("תבוא בשבת", "Приходите в пятницу").first)
    }

    /** [he] through the whole of [AppendLive], translated as [ru]. */
    private fun card(he: String, ru: String): Card {
        val model = object : RawModel {
            override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String) =
                ru.split(" ").drop(forced.split(" ").count { it.isNotEmpty() }).joinToString(" ")
            override fun lastCallInfo(): Map<String, Any?> = emptyMap()
        }
        val cards = LinkedHashSet<Card>()
        val words = he.split(" ")
        val live = AppendLive(ClauseMt(model) {}, object : AppendLive.Listener {
            override fun onCard(card: Card) { synchronized(cards) { cards += card } }
            override fun trace(event: String, fields: Map<String, Any?>) {}
        }, now = { words.size * .4 + .5 })
        live.setClock(words.size * .4 + .5)
        live.collect(words.map { "▁$it" }.toTypedArray(), FloatArray(words.size) { it * .4f }, 0.0, true, final = true, reason = "silence", pause = true)
        live.finish("test", 10_000)
        live.shutdown()
        return synchronized(cards) { cards.single() }
    }

    @Test fun anotherNumberIsSaid() {
        assertTrue(card("המחיר הוא 49 שקל.", "Цена 90 шекелей.").doubt().phrase)
        assertFalse(card("המחיר הוא 49 שקל.", "Цена 49 шекелей.").doubt().phrase)
        assertTrue("a lost number", card("המחיר הוא 49 שקל.", "Цена в шекелях.").doubt().phrase)
    }

    @Test fun theSameNumberSaidOtherwise() {
        for ((he, ru) in listOf(
            "בעשרה לתשע" to "Без десяти девять", "בעשרה לתשע" to "В 8:50", "ברבע לחמש" to "Без четверти пять", "ברבע לחמש" to "В 4:45",
            "שעה וחצי" to "1,5 часа", "שעה וחצי" to "Полтора часа", "שניים וחצי מיליגרם" to "2,5 миллиграмма", "שניים וחצי מיליגרם" to "Два с половиной миллиграмма",
            "חמשת אלפים שקל" to "5 000 шекелей", "חמשת אלפים שקל" to "5 тысяч шекелей", "מיליון שקל" to "1 000 000 шекелей",
            "בשעה שמונה בערב" to "В 20:00", "בשעה שמונה בערב" to "В восемь вечера", "לחצו 9" to "Нажмите девять", "050 123 45 67" to "050-123-4567",
            "שלושה ילדים" to "3 ребёнка", "שנתיים" to "2 года", "פעם אחת" to "Один раз", "מ-9 00 עד 17 00" to "С 9:00 до 17:00", "עשר ורבע קילו" to "10,25 кг",
            "27 ל-7" to "27 июля", "27 ל-7" to "27.07", "27 ל-7" to "27.7", "ב-15 לחודש" to "Пятнадцатого числа"))
            assertFalse("$he — $ru: ${he(he)}", NumberGuard.differs(he(he), ru))
        for ((he, ru) in listOf("שלוש מאות חמישים שקל" to "300 шекелей", "בשעה שמונה" to "В 9", "לחצו 9" to "Нажмите 6", "שניים וחצי מיליגרם" to "25 миллиграммов"))
            assertTrue("$he — $ru", NumberGuard.differs(he(he), ru))
    }
}
