package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** both models wrote «понедельник» for ראשון (a phone menu). The guard puts the day back. */
class WeekdaySundayTest {
    private fun fixed(he: String, ru: String) = WeekdayGuard.fix(he, ru).first

    @Test fun sundayAsMonday() =
        assertEquals("Клиники открыты в воскресенье с 8:00.", fixed("המרפאות פתוחות ביום ראשון משמונה בבוקר", "Клиники открыты в понедельник с 8:00."))

    @Test fun rangeFromSunday() =
        assertEquals("с воскресенья по четверг", fixed("בימים ראשון עד חמישי", "с понедельника по четверг"))

    @Test fun letterRangeFromSunday() =
        assertEquals("с воскресенья по четверг", fixed("בימים א' עד ה'", "с понедельника по четверг"))

    @Test fun rightDayStays() =
        assertEquals("в воскресенье", fixed("ביום ראשון", "в воскресенье"))

    @Test fun firstWithoutDayIsNoDay() =
        assertEquals("первый в очереди", fixed("ראשון בתור", "первый в очереди"))

    /** The same days in another order are the translator's word order, not a wrong day. */
    @Test fun sameDaysInAnotherOrderStay() {
        val (ru, issues) = WeekdayGuard.fix("ביום שני ולא ביום שלישי", "Не во вторник, а в понедельник")
        assertEquals("Не во вторник, а в понедельник", ru)
        assertEquals(listOf(WeekdayGuard.ORDER), issues.map { it.kind })
    }

    @Test fun oneWrongDayOfTwoIsStillPutRight() =
        assertEquals("в понедельник, а не во вторник", fixed("ביום שני ולא ביום שלישי", "в понедельник, а не в четверг"))
}
