package app.tirgumlive.live

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** The kinds of marks. */
class ReviewedPhrases2Test {
    @After fun back() { Terms.markStyle = "num" }

    @Test fun letterMarksComeBack() {
        for (style in listOf("num", "xq", "zxv", "mox")) {
            Terms.markStyle = style
            val (marked, ru) = Terms.mark("חידוש מרשם קבוע.")
            assertEquals(Terms.markOf(0) + ".", marked)
            assertEquals("продление постоянного рецепта.", Terms.unmark(Terms.markOf(0) + ".", ru))
        }
    }
}
