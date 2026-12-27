package app.tirgumlive.live

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** A call to a city's hotline, 26.12: the address, the vet and the car were lost. The phrases here are made up. */
class HotlineWordsTest {
    @Before fun load() = SharedTerms.load(File("src/main/assets/tirgum-core/terms.tsv").readText(), File("src/main/assets/terms-app.tsv").readText())
    @After fun unload() = SharedTerms.unload()

    private fun terms(he: String): List<String> = Terms.mark(he).second.map { SharedTerms.resolve(it, "") }

    @Test fun misheardWords() {
        for ((heard, said) in listOf(
            "אני אעביר את זה לרטרינר." to "אני אעביר את זה לווטרינר.",
            "הרטרינרית תחזור אליך" to "הווטרינרית תחזור אליך",
            "ווקשה, יום טוב." to "בבקשה, שיהיה יום טוב.",
            "אלעזר לי תמונה של הבור?" to "שלחת לי תמונה של הבור?",
            "ראיתי מכונית של נטושה ליד הגן" to "ראיתי מכונית נטושה ליד הגן",
            "ומה זה השני, זה חדש?" to "ומה זה הדבר השני, זה חדש?",
            "זה במשאול האלון" to "זה במשעול האלון",
            "אנחנו במישור הזית" to "אנחנו במשעול הזית",
        )) assertEquals(said, LiveText.heardFix(heard))
        for (he in listOf("אלעזר לנו חבר טוב", "אלעזר, שלחת תמונות?", "אנחנו גרים במישור החוף", "במישור האישי", "מכונית של נטשה", "מה זה השנייה הזאת", "הווטרינר בא"))
            assertEquals(he, LiveText.heardFix(he))
    }

    @Test fun aStreetKeepsItsName() {
        assertEquals(listOf("улица Мишоль ха-Алон"), terms("איפה זה, במשעול האלון?"))
        assertEquals(listOf("улица Ракефет"), terms("אני ברחוב רקפת 12"))
        assertEquals(listOf("бульвар ха-Декель"), terms("שדרות הדקל"))
        for (t in listOf("עץ האלון נפל", "שמן זית", "ברחוב ליד הבית")) assertEquals(t, emptyList<String>(), terms(t))
        val (_, ru) = Terms.mark("זה ברחוב האלון")
        assertEquals("Это на улице ха-Алон.", Terms.unmark("Это в ${Terms.markOf(0)}.", ru))
        assertEquals("На улице ха-Алон яма.", Terms.unmark("В ${Terms.markOf(0)} яма.", ru))
        assertTrue(Streets.rows.lines().all { r -> r.split('\t').let { it.size == 9 && it[8].split('|').size == 5 } })
    }

    /** A translator that knows the marks but spoils [bad], as Bergamot does. */
    private fun translate(he: String, bad: String, answer: (String) -> String) = Terms.translate(he) { if (bad in it) "19931" else answer(it) }

    @Test fun aSpoiledMarkIsTriedAgain() {
        val m = Terms.markOf(0)
        assertEquals("Это на улице ха-Заит, 5." to false, translate("זה ברחוב הזית 5.", "$m 5") { if (m in it) "Это на $m." else "Это на Олив-стрит, 5." })
        assertEquals("Городская горячая линия, как дела" to false, translate("המוקד העירוני, מה נשמע", "\"") { if (m in it) "$m, как дела" else "Центр города" })
        assertTrue("lost in every way", translate("המוקד העירוני, מה נשמע", m) { "Центр города" }.second)
        assertFalse(translate("אין כאן מונחים", "\"") { "Терминов нет" }.second)
    }

    @Test fun requestsAndRubbish() {
        assertEquals(listOf("обращение", "номер обращения"), terms("פתחתי לך פנייה, מספר הפנייה הוא 4512"))
        assertEquals(listOf("обращение"), terms("אני פותחת קריאה"))
        assertEquals(listOf("обращение открыто"), terms("נפתחה פנייה חדשה"))
        assertEquals(listOf("брошенная машина"), terms("יש רכב נטוש בחניה"))
        assertEquals(listOf("мусорный бак полон", "мусор не вывезли"), terms("הפח מלא, לא פינו את הזבל"))
        assertEquals(listOf("прорыв трубы"), terms("יש פיצוץ בצינור המים"))
        for (t in listOf("יש פנייה ימינה", "קריאה ראשונה", "הוא נפל בפח")) assertEquals(t, emptyList<String>(), terms(t))
    }

    @Test fun whereIsThePlace() {
        assertEquals("Где это, на улице?", TranslatorText.where("איפה זה, ברחוב?", "Где он, на улице?"))
        assertEquals("- Где это?", TranslatorText.where("איפה זה?", "- Где он?"))
        assertEquals("Где он?", TranslatorText.where("איפה הוא?", "Где он?"))
    }
}
