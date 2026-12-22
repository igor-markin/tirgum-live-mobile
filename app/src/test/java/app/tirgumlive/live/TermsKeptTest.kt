package app.tirgumlive.live

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

/** The rules that spoiled a right translation (a check of 22.12): names as marks, centuries, ordinals, genders. */
class TermsKeptTest {
    private val asked = mutableListOf<String>()

    @Before fun load() = SharedTerms.load(File("src/main/assets/tirgum-core/terms.tsv").readText())
    @After fun unload() = SharedTerms.unload()

    /** A translator that gives [answers] in turn. */
    private fun translate(he: String, vararg answers: String): Pair<String, Boolean> {
        asked.clear()
        return Terms.translate(he) { asked += it; answers[asked.size - 1] }
    }

    /** «Я родился в Хайфе году»: a name the translator knows stays as it wrote it. */
    @Test fun aNameWrittenRightTakesNoMark() {
        assertEquals("Я переехал в Хайфу." to false, translate("עברתי לחיפה.", "Я переехал в Хайфу."))
        assertEquals(listOf("עברתי לחיפה."), asked)
    }

    @Test fun aNameWrittenWrongGoesAsAMark() {
        val m = Terms.markOf(0)
        assertEquals("Я живу в Петах-Тикве." to false, translate("אני גר בפתח תקווה.", "Я живу в Хоуп.", "Я живу в $m."))
        assertEquals(2, asked.size)
        assertEquals("Я живу в Хоуп." to true, translate("אני גר בפתח תקווה.", "Я живу в Хоуп.", "Я живу там."))
    }

    /** A menu's phrase and a name that has no cases: one call, with marks. */
    @Test fun aTermOfOneFormGoesAsAMarkAtOnce() {
        val m = Terms.markOf(0)
        assertEquals("Чтобы вернуться в предыдущее меню, нажмите 9." to false, translate("לחזרה לתפריט קודם, לחצו 9.", "$m, нажмите 9."))
        assertEquals(listOf("$m, לחצו 9."), asked)
        assertEquals("Я звонил в Маккаби." to false, translate("התקשרתי למכבי.", "Я звонил в $m."))
        assertEquals(1, asked.size)
        // the mark is lost: the text without it
        assertEquals("Я звонил в Макаби." to true, translate("התקשרתי למכבי.", "Я звонил.", "Я звонил в Макаби."))
        assertEquals("התקשרתי למכבי.", asked[1])
    }

    @Test fun aMarkIsNeverAYear() {
        val m = Terms.markOf(0)
        assertEquals("Я родился в Хайфе.", translate("נולדתי בחיפה.", "Я родился.", "Я родился в $m году.").first)
        assertEquals("Я жил в Хайфе годами.", translate("נולדתי בחיפה.", "Я родился.", "Я жил в $m годами.").first)
    }

    @Test fun noTermsOneCall() {
        assertEquals("Привет" to false, translate("שלום", "Привет"))
        assertEquals(1, asked.size)
    }

    @Test fun aCenturyIsNotAHundred() {
        assertEquals("זה התחיל במאה ה-15.", TranslatorText.hebrew("זה התחיל במאה ה-15."))
        assertEquals("לפחות במאה ה -17", TranslatorText.hebrew("לפחות במאה ה -17"))
        assertEquals("במאה השנים האחרונות", TranslatorText.hebrew("במאה השנים האחרונות"))
        assertEquals("יש 100 עובדים", TranslatorText.hebrew("יש מאה עובדים"))
    }

    @Test fun anOrdinalStaysWhole() {
        assertEquals("במקום האחד עשר", TranslatorText.hebrew("במקום האחד עשר"))
        assertEquals("במקום השישה עשר", TranslatorText.hebrew("במקום השישה עשר"))
        assertEquals("יש 16 ילדים", TranslatorText.hebrew("יש שישה עשר ילדים"))
    }

    private fun gender(ru: String, speaker: String?, addressee: String? = null, singular: Boolean = false) =
        Gender.fix(ru.split(" "), speaker, addressee, singular).joinToString(" ")

    @Test fun theWholeSentenceHasOneGender() {
        assertEquals("Я была в филиале вчера и не получила ответа, я очень разочарована.",
            gender("Я был в филиале вчера и не получил ответа, я очень разочарован.", "f"))
        assertEquals("Я же говорила, что не уверена, что смогу.", gender("Я же говорил, что не уверен, что смогу.", "f"))
        assertEquals("Ты уверена, что ввела правильный номер?", gender("Вы уверены, что ввели правильный номер?", null, "f", true))
        assertEquals("ты был очень мил.", gender("вы были очень милы.", null, "m", true))
    }

    /** Somebody else's verbs stay. */
    @Test fun anotherSubjectKeepsItsGender() {
        assertEquals("Я сказала, что он ушёл", gender("Я сказал, что он ушёл", "f"))
        assertEquals("Я пришла и он ушёл", gender("Я пришёл и он ушёл", "f"))
        assertEquals("Я слышала, что Миша пришёл", gender("Я слышал, что Миша пришёл", "f"))
        assertEquals("Я слышала, что пришёл Миша", gender("Я слышал, что пришёл Миша", "f"))
        assertEquals("Я спросила, врач принял", gender("Я спросил, врач принял", "f"))
    }
}
