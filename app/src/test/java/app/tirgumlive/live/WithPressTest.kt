package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/** A menu option keeps its button when the translator loses it. */
class WithPressTest {
    private fun alone(source: String, ru: String, subject: String) = TranslatorText.withPress(source, ru) { subject }
    private fun same(source: String, ru: String) =
        assertEquals(ru, TranslatorText.withPress(source, ru) { fail("translated «$it» again"); "" })

    @Test fun lostButtonIsWritten() {
        assertEquals("Для заказа, нажмите 3.", alone("להזמנה, לחצו 3.", "Для заказа прессы.", "Для заказа."))
        assertEquals("Для заказа, нажмите звёздочку 1.", alone("להזמנה, לחצו כוכבית 1.", "Для заказа нажмите 1.", "Для заказа"))
        assertEquals("Для заказа, нажмите 3.", alone("להזמנה, לחצו 3.", "Для заказа нажмите 30.", "Для заказа"))
    }

    @Test fun goodAnswerStays() {
        same("להזמנה, לחצו 3.", "Для заказа нажмите 3.")
        same("להזמנה, לחצו כוכבית 1.", "Для заказа нажмите звездочку 1.")
    }

    @Test fun notAMenu() {
        same("הם לחצו 5.", "Они нажали 5.")
        same("אל לחצו 5.", "Не жмите 5.")
        same("לחצו 5.", "Жмите 5.")
        same("יש לי 5.", "У меня есть 5.")
    }

    @Test fun pressBeforeAStar() {
        assertEquals("Нажмите звёздочку 1.", TranslatorText.russian("Пресс звёздочку 1."))
        assertEquals("Пресс звёздный.", TranslatorText.russian("Пресс звёздный."))
    }
}
