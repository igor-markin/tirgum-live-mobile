package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The dictionary of 0.25.1: what the recognizer heard in a phone menu, and terms. */
class MenuTermsTest {
    private fun fix(he: String) = MenuWords.fix(LiveText.heardFix(he))

    /** 18:47, card 6, as recognized: «водитель Иисус», «удовольствие». */
    @Test fun driverJesus() {
        assertEquals("לקבלת שירות בוואטסאפ אנא הקישו 1, להשמעה וביטול מועד תור קיים, אנא הקישו 2,",
            fix("לקבלת שירות בוואטסאפ ההנהג ישו אחת, להשמעה וביטול מועד תור קיים, ההנאה קישו 2,"))
        assertEquals("להשמעה וביטול מועד תור קיים, אנא הקישו 2.", fix("להשמעה וביטול מועד תור קיים, ההנאה הקישו 2."))
    }

    /** The other ways of «אנא הקישו» in the same calls (16:46, 18:25 and the replay on the Mac): fixed before 0.25.1. */
    @Test fun pleasePressAsHeard() {
        assertEquals("לשירותי עזרה ראשונה, אנא הקישו 3,", fix("לשירותי עזרה ראשונה, הענה קישו 3,"))
        assertEquals("למעבר לנציג שירות אנא הקישו 4,", fix("למעבר לנציג שירות אנא קישו ארבעה,"))
        assertEquals("לקבלת שירות בוואטסאפ אנא הקישו 1", fix("לקבלת שירות בוואטסאפ הענק ישו אחת"))
        assertEquals("למעבר לנציג אסותא אנא הקישו 5", fix("למעבר לנציג אסותא אנה קישו חמיש"))
    }

    /** Not a menu: the words stay. */
    @Test fun notAMenu() {
        assertEquals("ההנהג ישו נסע", fix("ההנהג ישו נסע"))
        assertEquals("ההנאה הגדולה", fix("ההנאה הגדולה"))
        assertEquals("אנה הלכה הביתה", fix("אנה הלכה הביתה"))
    }

    @Test fun termsMarkAndUnmark() {
        val terms = listOf(Terms.Term(Regex("לוטם דנט"), "Лотем Дент"))
        val (marked, ru) = Terms.mark("ברוכים הבאים ללוטם דנט", terms)
        assertEquals("ברוכים הבאים ל9301", marked)
        assertEquals("Добро пожаловать в Лотем Дент", Terms.unmark("Добро пожаловать в 9301", ru))
        assertNull(Terms.unmark("Добро пожаловать", ru))
        assertNull(Terms.unmark("9301 и 9301", ru))
        assertEquals("שלום" to emptyList<String>(), Terms.mark("שלום"))
    }

    /** 0.25.2 said «…ортодонтия щелкните 7»: a menu's press is «нажмите». */
    @Test fun clickIsPress() {
        assertEquals("Чтобы перейти к представителю по теме ортодонтии нажмите 7.",
            TranslatorText.russian("Чтобы перейти к представителю по теме ортодонтии щелкните 7."))
        assertEquals("Нажмите 2.", TranslatorText.russian("Щёлкните 2."))
        assertEquals("Щелкните по ссылке.", TranslatorText.russian("Щелкните по ссылке."))
    }
}
