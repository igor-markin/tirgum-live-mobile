package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** The end of the open phrase that only the quicker recognizer has heard yet. */
class TailTest {
    private fun heard(vararg w: Pair<String, Double>) = w.map { Heard(it.first, it.second) }
    private fun after(last: Pair<String, Double>?, quick: List<Heard>, now: Double) =
        Tail.after(last?.let { Heard(it.first, it.second) }, quick, now).joinToString(" ") { it.text }

    private val quick = heard("יש" to 1.0, "שלושה" to 1.4, "דברים" to 1.9, "שמאפיינים" to 2.6)

    @Test fun onlyWhatIsPastTheLastExactWord() {
        assertEquals("דברים שמאפיינים", after("שלושה" to 1.4, quick, 2.8))
        assertEquals("", after("שמאפיינים" to 2.6, quick, 2.8))
        assertEquals("יש שלושה דברים שמאפיינים", after(null, quick, 2.8))
    }

    /** The two put one word's end a little apart. */
    @Test fun theSameWordIsNotSaidTwice() {
        assertEquals("שמאפיינים", after("דברים," to 1.7, quick, 2.8))
        assertEquals("misheard", "שמאפיינים", after("דבריו" to 1.75, quick, 2.8))
        assertEquals("half written", "", after("שמאפ" to 2.3, quick, 2.8))
    }

    @Test fun aWordTheExactOnePassedOverGoes() {
        assertEquals("", after("יש" to 1.0, heard("אה" to 1.5), 3.8))
        assertEquals("אה", after("יש" to 1.0, heard("אה" to 1.5), 2.5))
    }

    @Test fun wordsOfTokens() {
        val w = Tail.words(arrayOf("▁שלו", "ם", ",", "▁מה", "▁", "?"), floatArrayOf(.4f, .6f, .7f, 1f, 1.1f, 1.2f), 10.0)
        assertEquals(listOf("שלום,", "מה", "?").joinToString("|"), w.joinToString("|") { it.text })
        assertEquals(10.64, w[0].end, .001)
    }
}
