package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** Obscenities of the translator that nobody said. */
class RudeGuardTest {
    private fun same(he: String, ru: String) = assertEquals(ru to 0, RudeGuard.clean(he, ru))

    @Test fun notSaidIsMasked() {
        assertEquals("Для страхования [неразборчиво], нажмите 1." to 1,
            RudeGuard.clean("לביטוחים הנוסלמים, אנא הקישו 1.", "Для страхования шлюх, нажмите 1."))
        assertEquals("[неразборчиво] и [неразборчиво]" to 2, RudeGuard.clean("שלום לכם", "Бляди и хуйня"))
    }

    @Test fun saidStays() {
        same("הוא אמר לה זונה", "Он назвал её шлюхой")
        same("what the fuck", "Какого хуя")
    }

    /** Everyday words with the same letters. */
    @Test fun ordinaryWords() {
        for (ru in listOf("Чем хуже, тем лучше", "Художник похудел", "Тебе нужна учёба", "Сделайте педикюр", "Застрахуйте машину", "Употребляйте воду",
            "Показатель ебитда вырос", "Сукно и сучок", "Лондон", "Педаль", "Мандарины", "Небо и хлеба", "Оскорблять нельзя")) same("שלום", ru)
    }

    /** What people do say to each other is not hidden, though the source has it in a word the list does not know. */
    @Test fun insultsStay() {
        for (ru in listOf("Он идиот", "Какой урод", "Сволочь", "Эта тварь")) same("הוא טיפש", ru)
    }
}
