package app.tirgumlive.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import app.tirgumlive.MacLink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** Cards rise calmly: a phrase stays in the card it was said in, nothing jumps, one finished card is bright. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "ru-rRU-w412dp-h915dp-xxhdpi", application = android.app.Application::class)
class CalmListTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @After fun quiet() = say("", "")

    /** What the recognizer hears now; only [MacLink] itself may set it in the app. */
    private fun say(he: String, ru: String) {
        for ((name, v) in listOf("setPartial" to he, "setPartialRu" to ru))
            MacLink::class.java.getDeclaredMethod(name, String::class.java).apply { isAccessible = true }.invoke(MacLink, v)
    }

    @Test fun aPhraseTakesOverTheOpenCard() {
        val keys = CalmKeys()
        val open = keys.open
        assertEquals(listOf(open), keys.take(listOf(1), true))
        assertNotEquals(open, keys.open)
        assertEquals(listOf(open), keys.take(listOf(1), true))      // and keeps it
    }
    @Test fun onlyTheNewestOfSeveralTakesIt() {
        val keys = CalmKeys()
        val open = keys.open
        assertEquals(listOf("c1", "c2", open), keys.take(listOf(1, 2, 3), true))
    }
    @Test fun withoutAnOpenCardNothingIsTakenOver() {
        val keys = CalmKeys()
        val open = keys.open
        assertEquals(listOf("c1"), keys.take(listOf(1), false))
        assertEquals(open, keys.open)
    }

    @Test fun palerWithDistanceButNeverGone() {
        assertEquals(1f, brightness(true, 0f), 0f)
        val far = listOf(0f, .1f, .3f, .55f, 1f, 5f).map { brightness(false, it) }
        assertEquals(NEXT, far.first(), .001f)
        assertEquals(far.sortedDescending(), far)
        assertEquals(PALEST, far.last(), 0f)
    }
    @Test fun theFirstAndTheLastCardCanBeBrightToo() {
        assertEquals(500f, focusLine(1000f, 5000f, 5000f), 0f)
        assertEquals(0f, focusLine(1000f, 0f, 5000f), 0f)
        assertEquals(1000f, focusLine(1000f, 5000f, 0f), 0f)
    }

    private fun card(id: Int, text: String = "Фраза номер $id", final: Boolean = true) =
        CardUi(id, listOf("משפט", "$id"), 2, text, side = "mic", final = final)

    private fun show(count: Int): AppState {
        val state = AppState().apply {
            micAllowed = true; phoneReady = true
            session = SessionUi("mic", "Микрофон", 0, "микрофон")
            for (i in 1..count) cards += card(i)
        }
        rule.setContent { CompositionLocalProvider(LocalForceDark provides false) { TirgumApp(state, object : AppActions {}, "home") } }
        rule.waitForIdle()
        return state
    }
    private fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    @Test fun cardsRiseWithoutAJump() {
        val state = show(4)
        val before = top("Фраза номер 4")
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { state.cards += card(5) }
        val tops = mutableListOf(before)
        repeat(120) { rule.mainClock.advanceTimeByFrame(); tops += top("Фраза номер 4") }
        val steps = tops.zipWithNext { a, b -> a - b }
        val way = before - tops.last()
        println("way $way, largest step ${steps.max()}, first ${steps.take(8)}")
        assertTrue("rises: $way", way > 100)
        assertTrue("never down: ${steps.min()}", steps.min() >= -1.5f)
        assertTrue("no jump: ${steps.max()} of $way", steps.max() < way * .12f)
    }

    @Test fun theOpenCardStaysInPlaceWhenItBecomesAPhrase() {
        say("משפט 5", "Фраза пять")
        val state = show(4)
        val before = top("Фраза пять")
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { say("", ""); state.cards += card(5, "Фраза пять") }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        val after = rule.onAllNodesWithText("Фраза пять").fetchSemanticsNodes().map { it.positionInRoot.y }
        assertTrue("$before -> $after", after.isNotEmpty() && after.all { abs(it - before) < 20 })
    }

    @Test fun readingBackAndToTheLastPhrase() {
        val state = show(20)
        rule.onNodeWithText("Фраза номер 20").assertExists()
        rule.onNode(hasScrollAction()).performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onAllNodesWithText("Фраза номер 20").assertCountEquals(0)
        val where = rule.onAllNodesWithText("Фраза номер", substring = true).fetchSemanticsNodes().map { it.positionInRoot.y }
        rule.runOnUiThread { state.cards += card(21) }      // a new phrase does not move what is being read
        rule.waitForIdle()
        assertEquals(where, rule.onAllNodesWithText("Фраза номер", substring = true).fetchSemanticsNodes().map { it.positionInRoot.y })
        rule.onNodeWithText("К последней фразе", substring = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Фраза номер 21").assertExists()
    }

    /**
     * A call as it comes: the words of a phrase one by one, its draft, its final text, the next phrase at once or after a pause. After each
     * phrase the open card is whole on the screen, just above the buttons (22.12: after a few phrases it stayed below the edge).
     */
    @Test fun theOpenCardIsAlwaysInSight() {
        val state = AppState().apply { micAllowed = true; phoneReady = true; session = SessionUi("call", "*3555", 0, "звонок") }
        rule.setContent { CompositionLocalProvider(LocalForceDark provides false) { TirgumApp(state, object : AppActions {}, "live") } }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        fun frames(n: Int) {
            // the clock stands: what was changed is told to the screen by hand
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            repeat(n) { rule.mainClock.advanceTimeByFrame() }
        }
        val lost = mutableListOf<String>()
        fun look(where: String) {
            val floor = rule.onNodeWithText("Завершить").fetchSemanticsNode().positionInRoot.y
            // the open card is the only one that says «черновик» without a time
            val open = rule.onAllNodesWithText("⋯ черновик").fetchSemanticsNodes().map { it.positionInRoot.y + it.size.height }
            if (open.isEmpty() || open.max() > floor) lost += "$where: $open of $floor"
        }
        for (id in 1..12) {
            val words = List(3 + id * 5 % 14) { "слово$it" }
            for (n in 1..words.size) {
                rule.runOnUiThread { say(List(n) { "מילה" }.joinToString(" "), words.take(maxOf(0, n - 2)).joinToString(" ")) }
                frames(3 + n % 9)
            }
            frames(60); look("phrase $id said")      // a new line opens smoothly
            val ru = words.joinToString(" ")
            rule.runOnUiThread { state.cards += card(id, ru, final = false); if (id % 3 != 0) say("", "") }
            frames(if (id % 2 == 0) 2 else 30)
            rule.runOnUiThread { state.cards[state.cards.lastIndex] = card(id, "$ru и ещё немного слов в конце"); if (id % 3 == 0) say("הבא", "") }
            frames(if (id % 4 == 0) 4 else 70)
            if (id % 4 != 0) look("phrase $id done")
            if (id % 5 == 0) { rule.runOnUiThread { state.cards.removeAt(state.cards.lastIndex) }; frames(70); look("phrase $id dropped") }
        }
        frames(120); look("end")
        assertTrue(lost.joinToString("\n"), lost.isEmpty())
    }

    /** The words of the phrase being said, however many, move nothing: the finished cards and the open card itself stay where they are. */
    @Test fun aLongDraftMovesNothing() {
        say("מילה", "")
        val state = show(4)
        val above = top("Фраза номер 4")
        val label = rule.onNodeWithText("⋯ черновик").fetchSemanticsNode().positionInRoot.y
        for (n in listOf(2, 6, 12, 20, 35, 60)) {
            rule.runOnUiThread { say(List(n) { "מילה$it" }.joinToString(" "), List(n) { "слово$it" }.joinToString(" ")) }
            rule.waitForIdle()
            assertEquals("$n words", above, top("Фраза номер 4"), .5f)
            assertEquals("$n words", label, rule.onNodeWithText("⋯ черновик").fetchSemanticsNode().positionInRoot.y, .5f)
            rule.onNodeWithText("слово${n - 1}", substring = true).assertExists()       // the newest word is there
        }
        rule.onNodeWithText("слово0 ", substring = true).assertDoesNotExist()
        System.getProperty("screens.out")?.let { dir ->
            val v = rule.activity.window.decorView
            val b = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            java.io.File(dir, "draft-long.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
