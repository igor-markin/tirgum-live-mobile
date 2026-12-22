package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** The log review: a fix on the exact phrase of the journal, and that the words around it stay. */
class ReviewedPhrasesTest {
    private fun menu(he: String) = MenuWords.fix(he)

    @Test fun p3() {
        assertEquals("לקבל את קישור להורדת האפליקציה הקישו 0.", menu("לקבל את קישור להורדת האפליקציה הקיש הוא אפס."))
        assertEquals("הוא הקיש הוא לא", menu("הוא הקיש הוא לא"))
    }
}
