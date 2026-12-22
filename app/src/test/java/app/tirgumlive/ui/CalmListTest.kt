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
}
