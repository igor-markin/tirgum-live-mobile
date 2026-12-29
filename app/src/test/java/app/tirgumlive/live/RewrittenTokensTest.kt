package app.tirgumlive.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** The recognizer rewrites tokens it already gave: no word after them is lost, and none comes twice. */
class RewrittenTokensTest {
    private fun heard(vararg steps: List<Pair<String, Double>>): String {
        val model = object : RawModel {
            override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String) = "текст"
            override fun lastCallInfo(): Map<String, Any?> = emptyMap()
        }
        val cards = LinkedHashSet<Card>()
        var t = 0.0
        val live = AppendLive(ClauseMt(model) {}, object : AppendLive.Listener {
            override fun onCard(card: Card) { synchronized(cards) { cards += card } }
            override fun trace(event: String, fields: Map<String, Any?>) {}
        }, now = { t })
        for (step in steps) {
            t = step.last().second + .1
            live.setClock(t)
            live.collect(step.map { it.first }.toTypedArray(), step.map { it.second.toFloat() }.toFloatArray(), 0.0, true)
        }
        live.finish("test", 5000); live.shutdown()
        return synchronized(cards) { cards.sortedBy { it.id } }.joinToString(" ") { it.hebrewText() }
    }

    private val press = listOf("▁נע" to .4, "▁להקיש" to .8)

    @Test fun aWordThatCameWithTheRewriteIsKept() = assertEquals("נע להקיש תשע בכל עת ניתן",
        heard(press + listOf("▁ת" to 1.2, "ש" to 1.3, "ע" to 1.4), press + listOf("▁9" to 1.2, "." to 1.4, "▁בכל" to 1.8),
            press + listOf("▁9" to 1.2, "." to 1.4, "▁בכל" to 1.8, "▁עת" to 2.1, "▁ניתן" to 2.5)))

    @Test fun aRewriteAloneAddsNothing() = assertEquals("נע להקיש תשע בכל",
        heard(press + listOf("▁ת" to 1.2, "ש" to 1.3, "ע" to 1.4), press + listOf("▁9" to 1.2, "." to 1.4),
            press + listOf("▁9" to 1.2, "." to 1.4, "▁בכל" to 1.8)))

    @Test fun aLaterSpellingOfTheSameWordIsNotTakenTwice() = assertEquals("נע להקיש תשע בכל",
        heard(press + listOf("▁ת" to 1.2, "שע" to 1.3), press + listOf("▁9" to 1.5), press + listOf("▁9" to 1.5, "▁בכל" to 1.9)))

    /** «תודה רבה» over a word already shown: «רבה» alone is not taken, the words after it are. */
    @Test fun noManyWithoutItsThanks() {
        assertEquals("נע להקיש תשע", heard(press + listOf("▁ת" to 1.2, "ש" to 1.3, "ע" to 1.4), press + listOf("▁תודה" to 1.3, "▁ר" to 1.8, "בה" to 1.9)))
        assertEquals("נע להקיש תשע. בכל", heard(press + listOf("▁ת" to 1.2, "ש" to 1.3, "ע" to 1.4, "." to 1.45),
            press + listOf("▁תודה" to 1.3, "▁רבה." to 1.8, "▁בכל" to 2.2)))
        assertEquals("נע להקיש תודה רבה", heard(press + listOf("▁תודה" to 1.3), press + listOf("▁תודה" to 1.3, "▁רבה" to 1.8)))
    }
}
