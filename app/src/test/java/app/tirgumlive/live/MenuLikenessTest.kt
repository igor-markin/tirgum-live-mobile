package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Please press N» and a health fund's options told by likeness, and what must not be taken for them. */
class MenuLikenessTest {
    private fun fix(he: String) = MenuPhrases.fix(MenuWords.fix(he))
    private fun same(he: String) = assertEquals(he, fix(he))

    @Test fun pleasePressInNewSpellings() {
        for (heard in listOf("ענק יישוב 2", "אנארקישוב 2", "אנא קישוק 2", "אנא הקשיו 2", "נא קישור 2"))
            assertTrue("$heard → ${fix(heard)}", fix(heard).endsWith("הקישו 2"))
        assertEquals("אנא הקישו כוכבית 3", fix("אנא קישוק כוכב שלוש"))
    }

    /** Pairs of ordinary words (Common Voice sentences) that the likeness took for «please press». */
    @Test fun ordinarySpeechBeforeANumber() {
        for (he in listOf("ואני עכשיו 2", "והנה עכשיו 2", "נוגע שוב 2", "אנכי אשית 2", "נועה קשר 2", "אנא קחו 2", "אנא בקשו 2", "אנא המשיכו 2", "אני אקיש 2"))
            same(he)
    }

    @Test fun ordinaryWordsDoNotLead() {
        for (w in listOf("אני", "הנה", "נוגע", "נועה", "שלום", "תודה")) assertFalse(w, MenuWords.lead(w))
    }

    @Test fun optionSpelledRight() {
        assertEquals("להצטרפות למכבי, לביטוחים המשלימים, או רישום תינוק, אנא הקישו 1.", fix("להצטרפות למכבי, לביטוחים הנוסלמים, או רישום תינוק, אנא הקישו 1."))
        assertEquals("חדש. למוקד התפתחות הילד, אנא הקישו 3", fix("חדש. למוקד התפתחות הילב, אנא הקישו 3"))
    }

    /** Menus of other places: the options stay as heard. */
    @Test fun otherMenus() {
        for (he in listOf(
            "למוקד המכירות, אנא הקישו 2.", "למוקד הזמנות, אנא הקישו 1.", "לחזרה לתפריט ראשי, אנא הקישו 9.", "למוקד החירום, אנא הקישו 1.",
            "לבירור יתרה בחשבון, אנא הקישו 1.", "לשירות לקוחות, אנא הקישו 2.", "לתמיכה טכנית, אנא הקישו 3.", "לחסימת כרטיס אשראי, אנא הקישו 4.",
            "להזמנת תור לרופא, אנא הקישו 1.", "להזמנת משלוח, אנא הקישו 2.", "לרכישת ביטוח רכב, אנא הקישו 3.", "לביטוח בריאות, אנא הקישו 4.",
            "לדיווח על תקלה, אנא הקישו 5.", "למעבר לנציג, אנא הקישו 0.", "לשמיעת ההודעה, אנא הקישו 8.",
        )) same(he)
    }

    @Test fun onlyBeforeAButton() {
        assertEquals("דיברתי על התפתחות הילב", fix("דיברתי על התפתחות הילב"))
        assertNull(MenuPhrases.closest("מה שלומך היום"))
    }

    /** A call of 22.12: the button was lost, or «answer» was left before it. */
    @Test fun pressWithThatHe() {
        val self = "לפעולות עצמאיות, ללא צורך בהמתנה לנציג, בנושא פתיחת כרטיס, אישורי מחלה, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארמה"
        assertEquals("למוקד המידע, אנא הקישו 2.", fix("למוקד המידע, ענה ה-K שהוא 2."))
        assertEquals("$self, אנא הקישו 8.", fix("לפעולות עצמאיות ללא צורך בהמתנה לנציג בנושא פתיחת כרטיס, קישורי מחלה, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארם, אנא כיי שהוא 8."))
        assertEquals("$self, אנא הקישו 8", fix("לפעולות עצמאיות ללא צורך בהמתנה של נציג בנושא פתיחת כרטיס, אישורי מחלה, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארם, הלאה כישוש שמונה"))
        same("הלאה, הוא הכי שהוא יכול")
        same("הבן שלי שהוא 8")
    }

    /** The call of 22.12, 17:10: buttons lost or bent. */
    @Test fun pressInTheCallOf1710() {
        val self = "לפעולות עצמאיות, ללא צורך בהמתנה לנציג, בנושא פתיחת כרטיס, אישורי מחלה, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארמה"
        val said = "עצמאיות ללא צורך בהמתנה של נציג בנושא פתיחת כרטיס, אישורי מחלה, חידוש מרשם קבוע, סטטוס התחייבות והזמנת תרופות ממכבי פארם"
        assertEquals("$self, הקישו 8 חדש.", fix("כפעולות $said, הנארקישוב שמונה חדש."))
        assertEquals("$self, אנא הקישו 8.", fix("לפעולות $said, הלאה, כי שוב 8."))
        assertEquals("$self, אנא הקישו 8.", fix("לפעולות $said, הנר קישו שמונה."))
        assertEquals("והזמנת תרופות ממכבי פארמה, אנא הקישו 8 חדש,", fix("והזמנת תרופות ממכבי פארמה, הנה רק אישור שמונה חדש,"))
        assertEquals("למעבר לחברת נטלי, לצורך הזמנת רופא לביקור בית. אנא הקישו 6,", fix("ומעבר לחברת נטלי, לצורך הזמנת רופא לביקור בית. אנא, כי 6,"))
        assertEquals("לחזרה לתפריט קודם, אנא הקישו 9,", fix("לחזרה לתפריט קודם, אנא קישוטי שעה,"))
        assertEquals("נא להקיש שנית, למוקד", fix("נא להקי שנית, למוקד"))
        for (he in listOf("הלאה, כי שוב הוא בא", "אנא קישוטי שעון", "הנה אישור 8")) same(he)
    }

    /** The call of 22.12, 18:25. */
    @Test fun pressInTheCallOf1825() {
        assertEquals("לשירות בשפה העברית, אנא הקישו.", fix("בשירות בשפה העברית, אנא קישור."))
        assertEquals("לפעולות עצמאיות ללא צורך בהמתנה לנציג", fix("כפעולות עצמאיות ללא צורך דם טענה לנציג"))
        assertEquals("וברוכים הבאים לשירות בשפה העברית, אנא הקישו 1,", fix("וברוכים הבאים לשירות בשפה העברית, אנא תשוחת,"))
        assertEquals("נא להקיש שנית, למוקד", fix("נא להקישנית, למוקד"))
    }

    /** The call of 22.12, 17:51. */
    @Test fun pressInTheCallOf1751() {
        assertEquals("למוקד המידע, אנא הקישו 2,", fix("למוקד המידע, אנה כישו שתי,"))
        assertEquals("חדש. למוקד התפתחות הילד, אנא הקישו 3", fix("חדש, למוקד התפתחות הילד, אנא הקישו 3"))
        assertTrue(fix("אנא הקישו שתי ספרות").endsWith("הקישו שתי ספרות"))
    }
}
