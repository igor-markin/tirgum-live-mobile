package app.tirgumlive.live

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** A call about papers, 23.12: heard right and translated as «родинка», «сумка», «еда», or hidden as «не иврит». */
class OfficeWordsTest {
    private val own = File("src/main/assets/terms-app.tsv").readText()
    @Before fun load() = SharedTerms.load(File("src/main/assets/tirgum-core/terms.tsv").readText(), own)
    @After fun unload() = SharedTerms.unload()

    /** What stands for the marks of [he] when the translator gives them back in order. */
    private fun terms(he: String): List<String> { val (_, ru) = Terms.mark(he); return ru.map { SharedTerms.resolve(it, "") } }

    @Test fun papersAndBenefits() {
        assertEquals(listOf("документ о налоговой оценке", "вы работаете на себя"), terms("יש דבר כזה שנקרא אישור שומה, אם אתה עצמאי"))
        assertEquals(listOf("алименты"), terms("לא מקבלים מזונות"))
        assertEquals(listOf("квитанции"), terms("ואת הקבלות צריך להביא"))
        assertEquals(listOf("банковские выписки"), terms("צריך דפי חשבון מהבנק"))
        assertEquals("the shared dictionary still works", listOf("пособие", "Битуах Леуми"), terms("קצבה מביטוח לאומי"))
    }

    @Test fun aFileThatIsOpenedIsACase() {
        assertEquals("אני אפתח לכם את ${Terms.markOf(0)} באותו יום" to listOf("дело"), Terms.mark("אני אפתח לכם את התיק באותו יום"))
        assertEquals(listOf("дела"), terms("מה מספר התיק?"))
        for (bag in listOf("יש לי תיק גב חדש", "שכחתי את התיק באוטובוס", "לפתוח תיק גב")) assertEquals(bag, emptyList<String>(), terms(bag))
    }

    @Test fun otherMeaningsAreLeftAlone() {
        for (t in listOf("המדינה עצמאית", "הילד עצמאי", "ועדת קבלה", "מבחני קבלה")) assertEquals(t, emptyList<String>(), terms(t))
    }

    @Test fun misheardWords() {
        assertEquals("אם יש לכם רואה חשבון, הוא יודע", LiveText.heardFix("אם יש לכם מוריד חשבון, הוא יודע"))
        assertEquals("רק קצבת ילדים", LiveText.heardFix("רק כתבת ילדים"))
        assertEquals("ראיתי כתבת ילדים", LiveText.heardFix("ראיתי כתבת ילדים"))
    }

    @Test fun aShortPhraseOfRealWordsIsNotHidden() {
        assertFalse(NotHebrew.judge("כמה זמן אתה בישראל?", 1.0, -1.692))
        assertTrue("a long one the recognizer is not sure of", NotHebrew.judge("עכשיו אולי זה מודל הוא בום", 1.0, -2.0))
        assertTrue("words that do not exist", NotHebrew.judge("פצליץ' נקבידה קט", .3, -1.2))
    }

    /** Words of offices, health funds, landlords and deliveries that the translator got wrong inside whole sentences (checked by topic, 23.12). */
    @Test fun wordsByTopic() {
        for ((he, ru) in listOf(
            "התיק עבר להוצאה לפועל" to "служба взыскания долгов", "דיברתי עם רופא ילדים" to "педиатр", "צריך תרגום נוטריוני" to "нотариальный перевод",
            "יש עיקול על החשבון שלך" to "арест имущества", "צריך לעשות סי טי" to "КТ", "חתמתם על הסכם ממון?" to "брачный договор",
            "החבילה בנקודת איסוף" to "пункт выдачи", "השליח בדרך אליך" to "курьер", "תיסע למיון" to "в приёмный покой",
            "הפוליסה הסתיימה" to "страховой полис", "כמה עולה הצהרון?" to "продлёнка", "הבקשה בטיפול" to "заявка в обработке",
        )) assertEquals(he, listOf(ru), terms(he))
    }

    /** Hi-tech, job interviews, taxis and deliveries (checked by topic, 23.12). */
    @Test fun wordsOfWorkTaxiAndDelivery() {
        for ((he, ru) in listOf(
            "פתחתי פול ריקווסט" to "пул-реквест", "יש תקופת ניסיון של חצי שנה" to "испытательный срок", "המגייסת תתקשר אליך מחר" to "рекрутер",
            "אתה על מיוט" to "у вас выключен микрофон", "שכר ברוטו או נטו?" to "зарплата до или после вычета налогов", "יש לנו סיבוס" to "Сибус",
            "אפשר בכביש אגרה?" to "платная дорога", "אין לי עודף" to "у меня нет сдачи", "אני אשאיר טיפ לשליח" to "чаевые курьеру",
            "מה הקוד לבניין?" to "код от подъезда", "החבילה במרכז מיון" to "сортировочный центр", "נסיעה טובה!" to "счастливого пути",
        )) assertEquals(he, listOf(ru), terms(he))
        for (t in listOf("החברה מגייסת עובדים", "הוא מגייס כסף", "יש לו עודף משקל", "אני אתן לך טיפ קטן לראיון", "קיבלתי הזמנה לחתונה"))
            assertEquals(t, emptyList<String>(), terms(t))
    }

    /** Courts, kindergartens and schools, repairs, cars and banks (checked by topic, 23.12). */
    @Test fun wordsOfCourtSchoolHomeCarAndBank() {
        for ((he, ru) in listOf(
            "יש פסק דין" to "решение суда", "כמה עולה האגרה?" to "пошлина", "הזמנה לדין" to "повестка в суд",
            "שכחת את הקלמר" to "пенал", "החופש הגדול מתחיל ביולי" to "летние каникулы", "דיברתי עם מנהלת הגן" to "заведующая садиком",
            "הניאגרה לא עובדת" to "бачок унитаза", "היינו במפלי הניאגרה" to "Ниагарский водопад", "הכיור סתום" to "раковина",
            "אין לנו חשמל" to "у нас нет электричества", "צריך נגר" to "столяр", "הרכב לא מניע" to "машина не заводится",
            "צריך להחליף מצבר" to "аккумулятор", "איפה תחנת הדלק?" to "заправка", "יש לי פנצ'ר" to "прокол",
            "תשלח לי פרטי חשבון" to "реквизиты счёта", "אין כיסוי ביטוחי" to "нет страхового покрытия", "הריבית עלתה" to "процентная ставка",
        )) assertEquals(he, listOf(ru), terms(he))
        // the uncle is not a boiler, and «גישור» is also how «הקישו» ("press") is misheard
        for (t in listOf("הדוד שלי גר לבד", "החברה מחברת בין אנשים", "אנא גישור שש")) assertEquals(t, emptyList<String>(), terms(t))
    }

    @Test fun theSameWordsInAnotherMeaning() {
        for (t in listOf("הוא שליח של חב\"ד בתאילנד", "מיון ראשוני של מועמדים", "הוא גרר את השולחן", "אני בחוג למתמטיקה באוניברסיטה",
            "אולפן החדשות", "הוצאה לפועל של התוכנית")) assertEquals(t, emptyList<String>(), terms(t))
        assertEquals("implementation of התוכנית", Terms.mark("הוצאה לפועל של התוכנית").first)
    }

    /** The mark of the one term in [he] put into the Russian [ru] in place of «#». */
    private fun said(he: String, ru: String) = Terms.unmark(ru.replace("#", Terms.markOf(0)), Terms.mark("זה $he").second)

    @Test fun theCaseAVerbAsksFor() {
        assertEquals("Нужно принести декларацию о капитале.", said("הצהרת הון", "Нужно принести #."))
        assertEquals("Я отправил вам справку о несудимости.", said("תעודת יושר", "Я отправил вам #."))
        assertEquals("Принесите доверенность.", said("ייפוי כוח", "Принесите #."))
        assertEquals("У него нет завещания.", said("צוואה", "У него нет #."))
        assertEquals("Какой номер страхового полиса?", said("פוליסה", "Какой номер #?"))
        assertEquals("Это должна быть декларация о капитале.", said("הצהרת הון", "Это должна быть #."))
        assertEquals("Пусть педиатр посмотрит.", said("רופא ילדים", "Пусть # посмотрит."))
        assertEquals("Письмо об аресте имущества.", said("עיקול", "Письмо о #."))
        assertEquals("У меня неправильный заказ.", said("הזמנה לא נכונה", "У меня #."))
        assertEquals("Это число заправки.", said("תחנת דלק", "Это число #."))
        assertEquals("Вопрос о пособии.", said("קצבה", "Вопрос о #."))
    }

    /** Five cases after the nominative, or none: a row with a missing one would put a wrong form after a preposition. */
    @Test fun theRowsAreWhole() {
        val rows = own.trimEnd('\n').lines().map { it.split('\t') }
        assertTrue(rows.all { it.size == 9 })
        assertTrue(rows.drop(1).all { r -> r[8].isEmpty() || r[8].split('|').let { f -> f.size == 5 && f.none(String::isBlank) } })
        assertEquals(rows.size, rows.map { it[0] }.distinct().size)
    }

    /** Words of the hi-tech trade and of places, a call of 23.12. */
    @Test fun techTradeAndPlaces() {
        for ((heard, said) in listOf(
            "רגע, שנייה, אני פותחת" to "רגע, שנייה אחת, אני פותחת",
            "חברת מדיקל, מפתח C++." to "חברת מדיקל, מתכנת C++.",
            "יש לי מפתח AS400, נפתח" to "יש לי מתכנת AS400, נפתח",
            "מפתח סאפ." to "מתכנת SAP.",
            "מהנדס פיתוח של דייב-אופס." to "מהנדס פיתוח של דבאופס.",
            "יש עוד אחד בקריאת הכרמל" to "יש עוד אחד בטירת הכרמל",
            "מודיעין קרוב לך או שלא?" to "העיר מודיעין קרובה לך או שלא?",
            "אחלה." to "מצוין.", "נכון" to "נכון.",
        )) assertEquals(said, LiveText.heardFix(heard))
        for (he in listOf("פעם שנייה, אני אומר", "רגע שנייה פעם", "איבדתי את המפתח של הבית", "צריך מפתח API", "המודיעין של הצבא", "קריאת ספר", "אחלה יום", "זה נכון"))
            assertEquals(he, LiveText.heardFix(he))
    }

    /** The greeting of a call, 22.12: heard as a verb and as a surname. */
    @Test fun helloHeardWrong() {
        assertEquals("הלו דנה, מה נשמע?", LiveText.heardFix("הלוך דנה, מה נשמע?"))
        assertEquals("הלו, שלום.", LiveText.heardFix("הלוי, שלום."))
        for (he in listOf("הלוך ושוב", "הלוי, שלום לך", "דוד הלוי, שלום.", "כרטיס הלוך, בבקשה"))
            assertEquals(he, LiveText.heardFix(he))
    }
}
