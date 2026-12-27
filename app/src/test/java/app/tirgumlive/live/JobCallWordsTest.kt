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
            "אני ממשקלת תעסוקה בחיפה" to "אני מלשכת התעסוקה בחיפה",
            "זומנתי לרעיון עבודה" to "זומנתי לראיון עבודה",
            "מה עם הרעיון עבודה?" to "מה עם ראיון עבודה?",
            "הוא יצר התחתח הקשר?" to "הוא יצר איתך קשר?",
            "מחר הם יצרו התחתח הקשר" to "מחר הם ייצרו איתך קשר",
            "מחר הם העיצרו איתי קשר" to "מחר הם ייצרו איתי קשר",
        )
        same("יש לי רעיון לעבודה", "הרעיון, עבודה מהבית", "המשקולת על השולחן", "סכך על הסוכה", "הם יצרו איתך קשר", "הם לא יצרו איתי קשר")
    }

    /** Heard with a «not» that may not have been said: left as it is. */
    @Test fun aNotIsLeftAlone() = same("אין יוצרים איתי קשר", "אין קשר איתך")

    @Test fun whereItStands() {
        check(
            "אני אבדוק איפה זה עומד ואחזור אליך" to "אני אבדוק מה הסטטוס ואחזור אליך",
            "רציתי לדעת איפה הדבר עומד." to "רציתי לדעת מה הסטטוס.",
            "תבדקי לי איפה הבקשה שלי עומדת?" to "תבדקי לי מה הסטטוס של הבקשה שלי?",
        )
        same("אני אבדוק איפה זה עומד בחדר", "איפה הארון עומד?", "איפה זה עומד?")
    }

    @Test fun okaySoTheyWillCall() {
        check("אוקיי, אז הן יתקשרו אליך" to "אוקיי, הן יתקשרו אליך")
        same("אוקיי, אז אני אבוא", "אוקיי, אז מה עכשיו?", "טוב, אז הוא יבוא")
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
