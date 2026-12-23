package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** What the recognizer writes for the words of a phone menu. */
class MenuMishearingsTest {
    @Test fun pleasePressHeardAsAnnaPressed() {
        assertEquals("אנא הקישו 4, והזמנת", MenuWords.fix("אנה הקיש ארבעה, והזמנת"))
    }

    @Test fun pressAndOneAsOneWord() {
        assertEquals("אנא הקישו-1, ללכד", MenuWords.fix("אנה הקישוחת, ללכד"))
    }

    @Test fun pharmacyName() {
        assertEquals("והזמנת תרופות ממכבי פארם, אנא", LiveText.heardFix("והזמנת תרופות ממכבי פעם, אנא"))
        assertEquals("תרופות מכבי פארם אנא", LiveText.heardFix("תרופות מכבי פעם אנא"))
    }

    @Test fun forHeardAsAnotherPrefix() {
        assertEquals("לשירות בשפה העברית, אנא הקישו 1,", MenuWords.fix("בשירות בשפה העברית, אנא קישור אחת,"))
        assertEquals("לשירות בשפה העברית, אנא הקישו-1,", MenuWords.fix("ושירות בשפה העברית, אנא קישוחת,"))
        assertEquals("לפעולות עצמאיות ללא צורך", MenuWords.fix("כפעולות עצמאיות ללא צורך"))
        // only before the menu's next word
        assertEquals("ושירות לקוחות מעולה", MenuWords.fix("ושירות לקוחות מעולה"))
        assertEquals("היה בשירות צבאי", MenuWords.fix("היה בשירות צבאי"))
        assertEquals("כפעולות של", MenuWords.fix("כפעולות של"))
    }

    @Test fun clinicMenu() {
        assertEquals("לקבל את קישור להורדת האפליקציה אנא הקישו 0.", MenuWords.fix("לקבל את קישור להורדת האפליקציה ה-K שהוא 0."))
        assertEquals("אנא הקישו 1 למוקד", MenuWords.fix("ענקי שהוא אחת למוקד"))
        assertEquals("לקבלת שירות בוואטסאפ אנא הקישו-1", MenuWords.fix("לקבלת שירות בוואטסאפ הענק ישועת"))
        // «שהוא» is a word: only after these and before a number
        assertEquals("לחזרה לתסריט שהוא סולמית", MenuWords.fix("לחזרה לתסריט שהוא סולמית"))
        assertEquals("ענקי שהוא גדול", MenuWords.fix("ענקי שהוא גדול"))
    }

    @Test fun greetingIsNotPeace() {
        assertEquals(listOf("Лотем,", "здравствуйте,", "я", "Дана."),
            LiveText.greetingWords("לוטם, שלום, אני דנה.", listOf("Лотем,", "мир,", "я", "Дана.")))
        assertEquals(listOf("мир"), LiveText.greetingWords("מכבי בן-שלום, המרפאות סגורות", listOf("мир")))
    }

    /** The slips that came back in several of the saved calls. */
    @Test fun wordsHeardWrongInSeveralCalls() {
        for ((heard, said) in listOf(
            "לשירותכם, מערכת לניתוף שיחות." to "לשירותכם, מערכת לניתוב שיחות.",
            "ללא צורך בהמתנה של נציג, בנושא" to "ללא צורך בהמתנה לנציג, בנושא",
            "ממעבר נציג אסותא" to "למעבר לנציג אסותא",
            "וביטול תואר, פנייה למרפאה" to "וביטול תור, פנייה למרפאה",
            "וביטול מועד תואר קיים" to "וביטול מועד תור קיים",
            "צבייה בטורין ועוד." to "צפייה בתורים ועוד.",
            "לחזרה לתסריט קודם," to "לחזרה לתפריט קודם,",
            "מבית מכדי שירותי בריאות." to "מבית מכבי שירותי בריאות.",
            "באפליקציית מכבי דנד, תוכלו" to "באפליקציית מכבי דנט, תוכלו",
            "עם קוד עימות." to "עם קוד אימות.",
            "לאמור בית השקעות." to "למור בית השקעות.",
            "שנייה למרפאה, כניסה" to "פנייה למרפאה, כניסה",
            "בהצטרפות למכבי, לביטוחים" to "להצטרפות למכבי, לביטוחים",
            "מונטורים, פריסת שירותים" to "זימון תורים, פריסת שירותים",
        )) assertEquals(said, LiveText.heardFix(heard))
        assertEquals("לפעולות עצמאיות", MenuWords.fix("בפעולות עצמאיות"))
    }

    /** The same words where they are right. */
    @Test fun theSameWordsWhereTheyAreRight() {
        for (he in listOf("הוא קיבל תואר ראשון.", "כתבתי תסריט לסרט.", "לחזור לתסריט הקודם של הסרט", "חכה שנייה, המרפאה סגורה.",
            "אני רוצה לקבל את הקישור", "העימות בין השניים", "המתנה של הנציג", "הוא אמור להגיע", "מעבר נציגים", "בהצטרפות למכבי תקבלו מתנה.", "המצב מכדי לדאוג"))
            assertEquals(he, LiveText.heardFix(he))
        for (he in listOf("הבנק עוסק בפעולות רבות", "בהצטרפות למועדון")) assertEquals(he, MenuWords.fix(he))
    }
}
