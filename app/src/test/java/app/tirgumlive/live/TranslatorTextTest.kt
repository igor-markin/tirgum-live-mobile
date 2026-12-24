package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** Numbers and menus as the small models understand them (0.20.0, cases of the 20 phrases of 05.12). */
class TranslatorTextTest {
    private fun he(s: String) = TranslatorText.hebrew(s)

    @Test fun menuPressAndOneItemASentence() = assertEquals(
        "לביטוח נסיעות לחו\"ל לחצו 4. לביטוחי חיים ובריאות לחצו 5. לביטוח משכנתה לחצו 6.",
        he("לביטוח נסיעות לחו\"ל יש להקיש ארבעה, לביטוחי חיים ובריאות יש להקיש חמש, לביטוח משכנתה יש להקיש שש."))

    @Test fun pressJoined() = assertEquals("לחצו 4 לשירות", he("הקישו-4 לשירות"))

    @Test fun rangeAndMisheardTwelve() = assertEquals(
        "וביום שישי בין 8 ל-12 בצהריים.", he("וביום שישי בין שמונה לשתם עשרה בצהריים."))

    @Test fun yearInWords() = assertEquals("המלחמה מסתיימת ב-88, העניין", he("המלחמה מסתיימת בשמונים ושמונה, העניין"))

    @Test fun halfPast() = assertEquals("התור שלך ביום שני בשעה 10:30", he("התור שלך ביום שני בשעה עשר וחצי"))

    @Test fun compounds() {
        assertEquals("עלה 325 שקלים", he("עלה שלוש מאות עשרים וחמישה שקלים"))
        assertEquals("5200", he("חמשת אלפים ומאתיים"))
        assertEquals("12 חודשים ושתי שנים", he("שנים עשר חודשים ושתי שנים"))
    }

    /** A unit alone, Monday, a town, «the century» stay words. */
    @Test fun leftAlone() {
        for (s in listOf("יש לי שלושה ילדים ואחד מהם בבית", "המאה ה-20 ובאר שבע", "ביום שני בבוקר", "אני בא אחד אחד"))
            assertEquals(s, he(s))
    }

    /** Counting (measured on a Pixel: «Один, два, …, девять, 10»): a list is digits throughout. */
    @Test fun list() {
        assertEquals("1, 2, 3, 4, 5, 6, 7, 8, 9, 10", he("אחת, שתיים, שלוש, ארבע, חמש, שש, שבע, שמונה, תשע, עשר"))
        assertEquals("יש לי שלושה ילדים, אחד בבית", he("יש לי שלושה ילדים, אחד בבית"))
    }

    @Test fun russian() {
        assertEquals("Стоимость 150 шекелей, нажмите 9, Google", TranslatorText.russian("Стоимость 150 НИШ, нажмите Nine, Google"))
        assertEquals("Press Nine", TranslatorText.russian("Press Nine"))
    }

    private val one = listOf("אחת" to "אחד", "שתיים" to "שניים", "שלוש" to "שלושה", "ארבע" to "ארבעה", "חמש" to "חמישה", "שש" to "שישה",
        "שבע" to "שבעה", "שמונה" to "שמונה", "תשע" to "תשעה")
    private val tens = listOf("עשרים", "שלושים", "ארבעים", "חמישים", "שישים", "שבעים", "שמונים", "תשעים")
    private val thousands = listOf("אלף", "אלפיים", "שלושת אלפים", "ארבעת אלפים", "חמשת אלפים", "ששת אלפים", "שבעת אלפים", "שמונת אלפים", "תשעת אלפים")

    /** 1–99, as said: «שלוש עשרה», «שלושה עשר», «עשרים ושלוש». */
    private fun below100(n: Int, masculine: Boolean): String {
        fun unit(k: Int) = one[k - 1].let { if (masculine) it.second else it.first }
        val ten = if (masculine) "עשר" else "עשרה"
        return when {
            n < 10 -> unit(n)
            n == 10 -> if (masculine) "עשרה" else "עשר"
            n == 12 -> (if (masculine) "שנים" else "שתים") + " " + ten
            n < 20 -> unit(n - 10) + " " + ten
            n % 10 == 0 -> tens[n / 10 - 2]
            else -> tens[n / 10 - 2] + " ו" + unit(n % 10)
        }
    }

    private fun said(n: Int, masculine: Boolean): String {
        val parts = mutableListOf<String>()
        if (n >= 1000) parts += thousands[n / 1000 - 1]
        val h = n % 1000 / 100
        if (h > 0) parts += when (h) { 1 -> "מאה"; 2 -> "מאתיים"; else -> one[h - 1].first + " מאות" }
        val rest = n % 100
        if (rest > 0) {
            val joined = rest in 1..10 || rest >= 20 && rest % 10 == 0
            parts += (if (parts.isNotEmpty() && joined) "ו" else "") + below100(rest, masculine)
        }
        return parts.joinToString(" ")
    }

    @Test fun everyNumberTo9999() {
        val wrong = mutableListOf<String>()
        for (n in 10..9999) for (masculine in listOf(true, false)) {
            if (n == 1000) continue   // «אלף» alone stays a word
            val words = said(n, masculine)
            val got = he("זה עולה $words שקלים")
            if (got != "זה עולה $n שקלים") wrong += "$words → $got"
        }
        assertEquals("${wrong.size} wrong: ${wrong.take(5)}", 0, wrong.size)
    }

    @Test fun teensAndTenAfterHundreds() {
        assertEquals("כביש 113", he("כביש מאה ושלוש עשרה"))
        assertEquals("112 שקלים", he("מאה ושנים עשר שקלים"))
        assertEquals("110", he("מאה עשר"))
        assertEquals("10500 שקל", he("עשרת אלפים וחמש מאות שקל"))
        assertEquals("עשרת הימים", he("עשרת הימים"))
    }

    /** Numbers one after another stay apart. */
    @Test fun numbersSideBySide() {
        assertEquals("20 15", he("עשרים חמש עשרה"))
        assertEquals("100 300", he("מאה שלוש מאות"))
        assertEquals("10 ו-20", he("עשר ועשרים"))
        assertEquals("בין השעות 8 ו-10", he("בין השעות שמונה ועשר"))
        assertEquals("בין השעה 8 ו-10", he("בין השעה שמונה ועשר"))
    }

    @Test fun everyMinuteAfterTheHour() {
        val wrong = mutableListOf<String>()
        for (h in 1..12) for (m in 10..59) {
            val got = he("התור בשעה ${below100(h, false)} ו${below100(m, false)} במרפאה")
            if (got != "התור בשעה $h:$m במרפאה") wrong += "$h:$m → $got"
        }
        assertEquals("${wrong.size} wrong: ${wrong.take(5)}", 0, wrong.size)
    }

    @Test fun clock() {
        assertEquals("בשעה 1:20.", he("בשעה אחת ועשרים."))
        assertEquals("בשעה 8:05", he("בשעה שמונה וחמש"))
        assertEquals("בשעה 8:10, תודה", he("בשעה שמונה ועשר דקות, תודה"))
        assertEquals("השעה עכשיו 11:30", he("השעה עכשיו אחת עשרה ושלושים"))
        assertEquals("משעה 8:20 עד 9:40", he("משעה שמונה ועשרים עד תשע וארבעים"))
        assertEquals("בשעה 10 ו-20 איש", he("בשעה עשר, ועשרים איש").replace(",", ""))
    }

    /** The recognizer writes the digits itself (a Pixel, 24.12). */
    @Test fun clockInDigits() {
        assertEquals("המחיר הוא 113 שקלים, הפגישה היא בשעה 11:30.", he("המחיר הוא 113 שקלים, הפגישה היא בשעה 11 ו-30."))
        assertEquals("השעה עכשיו 11:30 113 שקלים", he("השעה עכשיו 11 ו-30 מאה ושלוש עשרה שקלים"))
        assertEquals("השעה עכשיו ב-11:30", he("השעה עכשיו ב-11 ו-30"))
        assertEquals("בשעה 11:30", he("בשעה 11 ו30"))
        assertEquals("בשעה 11:30", he("בשעה 11 ושלושים"))
        assertEquals("בשעה 11:30", he("בשעה אחת עשרה ו-30"))
        assertEquals("השעה עכשיו 8:05, תודה", he("השעה עכשיו 8 ו-5 דקות, תודה"))
        assertEquals("בשעה 10:30", he("בשעה 10 וחצי"))
        assertEquals("משעה 8:20 עד 9:40", he("משעה 8 ו-20 עד 9 ו-40"))
        assertEquals("התור ב-11:30 בבוקר", he("התור ב-11 ו-30 בבוקר"))
        // two numbers stay two numbers
        for (s in listOf("קווים 11 ו-30", "ב-8 ו-10 בבוקר", "בין השעה 8 ו-10", "בין השעות 8 ו-10", "בשעה 8 ו-9", "בשעה 11, ו-30 איש", "בשעה 11:30", "בשעה 11 ו-75", "3 וחצי שנים"))
            assertEquals(s, he(s))
    }
}
