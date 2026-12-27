package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** A call about a job, 27.12: a promise to call came out as trouble. The phrases here are made up. */
class JobCallWordsTest {
    private fun check(vararg pairs: Pair<String, String>) {
        for ((heard, said) in pairs) assertEquals(said, LiveText.heardFix(heard))
    }

    private fun same(vararg texts: String) {
        for (t in texts) assertEquals(t, LiveText.heardFix(t))
    }

    @Test fun aCallIsNotTrouble() {
        check(
            "אני אתקשה אליך מחר בבוקר" to "אני אתקשר אליך מחר בבוקר",
            "תתקשה אליי, בסדר?" to "תתקשר אליי, בסדר?",
            "הוא אמר שיתקשה אלינו" to "הוא אמר שיתקשר אלינו",
        )
        same("אני אתקשה להגיע מחר", "הוא מתקשה בלימודים", "היא התקשתה לענות")
    }

    @Test fun theBureauTheInterviewAndTheContact() {
        check(
            "מדברים למשקלת על הסוכה" to "מדברים מלשכת התעסוקה",
            "זומנתי לרעיון עבודה" to "זומנתי לראיון עבודה",
            "מה עם הרעיון עבודה?" to "מה עם ראיון עבודה?",
            "הוא יצר התחתח הקשר?" to "הוא יצר איתך קשר?",
        )
        same("יש לי רעיון לעבודה", "הרעיון, עבודה מהבית", "המשקולת על השולחן", "סכך על הסוכה")
    }

    /** A «not» that was heard is never lost, and one that may be hidden in a spoiled word is not made up. */
    @Test fun aNotStays() {
        check("אין יוצרים איתי קשר" to "הם לא יוצרים איתי קשר", "אין יוצרים קשר איתנו" to "הם לא יוצרים קשר איתנו")
        same("אין קשר איתך", "אין יוצרים כאלה", "הם העיצרו איתי קשר")
    }

    @Test fun whereItStands() {
        check(
            "אני אבדוק איפה זה עומד ואחזור אליך" to "אני אבדוק מה הסטטוס ואחזור אליך",
            "רציתי לדעת איפה הדבר עומד." to "רציתי לדעת מה הסטטוס.",
            "תבדקי לי איפה הבקשה שלי עומדת?" to "תבדקי לי מה הסטטוס של הבקשה שלי?",
        )
        same("אני אבדוק איפה זה עומד בחדר", "איפה הארון עומד?", "איפה זה עומד?")
    }

    @Test fun aGoodDayIsAGoodbye() {
        check(
            "יום טוב, להתראות." to "שיהיה יום טוב, להתראות.",
            "תודה רבה, יום טוב לך." to "תודה רבה, שיהיה יום טוב.",
            "תודה ויום טוב" to "תודה ושיהיה יום טוב",
        )
        same("היה לי יום טוב.", "שיהיה לך יום טוב.", "יום טוב לטיול", "המשך יום טוב")
    }

    @Test fun aLetterIsSent() {
        check("שלחת לנו מייל אתמול?" to "שלחת לנו אימייל אתמול?")
        same("זה מייל וחצי מכאן")
    }
}
