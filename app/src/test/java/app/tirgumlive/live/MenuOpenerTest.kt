package app.tirgumlive.live

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

/** A menu that begins with «at any time you may press…» keeps the buttons after it, and everyday words are no buttons. Made up phrases. */
class MenuOpenerTest {
    @Before fun load() = SharedTerms.load(File("src/main/assets/tirgum-core/terms.tsv").readText(), File("src/main/assets/terms-app.tsv").readText())
    @After fun unload() = SharedTerms.unload()

    /** The buttons of a menu said word by word, on the strip of the call. */
    private fun buttons(text: String): String {
        val model = object : RawModel {
            override fun chunk(text: String, forced: String, close: Boolean, upto: Int?, from: String, to: String) =
                TranslatorText.hebrew(text).replace("לחצו כוכבית", "нажмите звёздочку").replace("לחצו", "нажмите")
            override fun lastCallInfo(): Map<String, Any?> = emptyMap()
        }
        val cards = LinkedHashSet<Card>()
        var t = 0.0
        val live = AppendLive(ClauseMt(model) {}, object : AppendLive.Listener {
            override fun onCard(card: Card) { synchronized(cards) { cards += card } }
            override fun trace(event: String, fields: Map<String, Any?>) {}
        }, join = AppendLive.CALL_JOIN, hold = AppendLive.JOIN_HOLD, now = { t })
        val tokens = mutableListOf<String>(); val times = mutableListOf<Float>()
        for (w in text.split(" ")) {
            t += .4; tokens += "▁$w"; times += t.toFloat()
            live.setClock(t); live.collect(tokens.toTypedArray(), times.toFloatArray(), 0.0, true, logProbs = FloatArray(tokens.size) { -.5f })
        }
        live.finish("test", 5000); live.shutdown()
        val menu = IvrMenu()
        for (c in synchronized(cards) { cards.sortedBy { it.id } }) menu.update(c.id, c.words.map { it.text }, c.russianText(), 0.0)
        return menu.list.map { it.digit }.sorted().joinToString("")
    }

    @Test fun theItemsAfterTheOpener() {
        assertEquals("*123", buttons("בכל עת ניתן להקיש כוכבית לחזרה לתפריט הראשי לשירות לקוחות הקישו 1 למוקד טכני הקישו 2 למכירות הקישו 3"))
        assertEquals("012", buttons("תוכלו להקיש 0 למענה אנושי בכל שלב לבירור חשבון הקישו 1 לדיווח על תקלה הקישו 2"))
        assertEquals("12", buttons("אפשר ללחוץ 1 למכירות. למוקד הטכני הקישו 2"))
    }

    @Test fun everydayWordsAreNoButtons() {
        for (s in listOf("תביא לי נא שתיים, בבקשה", "תן לי נא אחד. תודה", "אנא 5,000 שקל עד מחר", "נא 1.5 קילו עגבניות", "נעלה איש אחד לבמה", "אנחנו נעלה כאיש אחד", "נעלי איש 42"))
            assertEquals(s, MenuWords.fix(s))
        assertEquals("מידע בנושא ביטוח, אנא הקישו 7, לפעולות נוספות", MenuWords.fix("מידע בנושא ביטוח, אנא שבע, לפעולות נוספות"))
        assertEquals("לשעות קבלת קהל, נא להקיש 3", MenuWords.fix("לשעות קבלת קהל, נעלה את איש שלוש"))
    }

    @Test fun theArabicPhraseTakesNoItemAfterIt() {
        val (marked, _) = Terms.mark("ללורהת אל-ערבייה, ארג'ה עד 2, לשירות בעברית לחצו 1.")
        assertEquals("${Terms.markOf(0)} 2, לשירות בעברית לחצו 1.", marked)
    }
}
