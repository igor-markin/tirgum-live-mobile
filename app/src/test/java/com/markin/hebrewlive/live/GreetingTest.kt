package com.markin.hebrewlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test fun nameThenShalom() = assertEquals("לוטם דנט, שלום המרפאות סגורות", LiveText.greetingComma("לוטם דנט שלום המרפאות סגורות"))
    @Test fun alreadyMarked() = assertEquals("לוטם דנט, שלום", LiveText.greetingComma("לוטם דנט, שלום"))
    @Test fun shalomFirst() = assertEquals("שלום מה שלומך", LiveText.greetingComma("שלום מה שלומך"))
    @Test fun farIntoTheSentence() = assertEquals("אני רוצה לדבר איתך על שלום עכשיו",
        LiveText.greetingComma("אני רוצה לדבר איתך על שלום עכשיו"))

    // «לוטם, שלום, אני דנה.»
    private fun greeted(he: String, ru: String) = LiveText.greetingWords(he, ru.split(" ")).joinToString(" ")

    @Test fun peaceBecomesHello() = assertEquals("Лотем, здравствуйте, я Дана.", greeted("לוטם, שלום, אני דנה.", "Лотем, мир, я Дана."))
    @Test fun goodbyeBecomesHello() =
        assertEquals("Лотем, здравствуйте, я Дана.", greeted("לוטם, שלום, אני דנה.", "Лотем, до свидания, я Дана."))
    @Test fun kazakhBecomesHello() =
        assertEquals("Лотем, здравствуйте, это Я.", greeted("לוטם, שלום, אני דנה.", "Лотем, Сәлем, это Я."))
    @Test fun capitalGoodbye() = assertEquals("Здравствуйте, это Дана.", greeted("שלום, אני דנה.", "До свидания, это Дана."))
    @Test fun realGoodbyeStays() =
        assertEquals("Спасибо, до свидания.", greeted("תודה שלום ולהתראות", "Спасибо, до свидания."))
    @Test fun helloStays() = assertEquals("Лотем, здравствуйте.", greeted("לוטם שלום", "Лотем, здравствуйте."))
    @Test fun shalomLateIsNotLookedAt() =
        assertEquals("Я хочу поговорить с тобой о мире, мир.", greeted("אני רוצה לדבר איתך על שלום עכשיו", "Я хочу поговорить с тобой о мире, мир."))

    /** Call a phone menu. */
    @Test fun privet() {
        assertEquals("Лотемдент, здравствуйте, поликлиника и контактный центр закрыты.",
            greeted("לוטם דנט שלום, המרפאות והמוקד סגורים כעת", "Лотемдент, привет, поликлиника и контактный центр закрыты."))
        assertEquals("Здравствуйте и добро пожаловать в Лотемдент.",
            greeted("שלום וברוכים הבאים ללוטם דנט", "Приветствие и добро пожаловать в Лотемдент."))
        assertEquals("Привет", greeted("מה נשמע", "Привет"))
    }

    /** «הקישו חמיש» (a phone menu): the recognizer's «חמיש» is five; live it came out «нажмите здесь». */
    @Test fun fiveMisheard() = assertEquals('5', MenuWords.digit("חמיש."))

    @Test fun heardInMenus() {
        assertEquals("מכבי דנט שלום, המוקד סגור כעת.", LiveText.heardFix("מכבי דהיית שלום, המוקד סגור כעת."))
        assertEquals("מכבי דנט שלום, המרפאות", LiveText.heardFix("מכבי דן שלום, המרפאות"))
        assertEquals("הינם בימים א' עד ה' בין", LiveText.heardFix("הינם בימין א' עד ה' בין"))
        assertEquals("פנה בימין ואז", LiveText.heardFix("פנה בימין ואז"))
        assertEquals("למכשיר הנייד הקישו חמש.", LiveText.heardFix("למכשיר הנייד הקישו חמיש."))
    }
}
