package app.tirgumlive.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsNode
import app.tirgumlive.History
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The interface in English: no Russian word left on any screen of the public build, and both languages have every text. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w412dp-h915dp-xxhdpi", application = android.app.Application::class)
class EnglishTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun words(n: SemanticsNode): List<String> = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + listOfNotNull(n.config.getOrNull(SemanticsActions.OnClick)?.label) +
        n.children.flatMap { words(it) }

    @Test fun noRussianWordsOnTheScreens() {
        val talk = History.Session("20261221-100000", "call", 0L, 75_000L).apply { lines += History.Line(1, "other", 2.0, "שלום", "Hi", true) }
        fun blank() = AppState().apply { macMode = false; history += talk }
        val states = listOf(
            blank(),
            blank().apply { micAllowed = true; callAccess = CallAccessUi.OFF; phoneReady = true; exactRam = true },
            blank().apply { micAllowed = true; callAccess = CallAccessUi.READY; overlayAllowed = true; callLogAllowed = true; notificationsAllowed = true
                phoneReady = true; exactReady = true; exactRam = true; phoneMode = "exact" },
            blank().apply { session = SessionUi("mic", "Microphone", 0L); cards += CardUi(1, listOf("שלום"), 1, "Hi") },
            blank().apply { session = SessionUi("call", "Call", 0L); cards += CardUi(1, listOf("שלום"), 1, "Hi"); menu += MenuItemUi('1', "", "", true) },
            blank().apply { lastCall = talk.id },
            blank().apply { record = true; recording = true; sounds[talk.id] = 2_100_000_000L; session = SessionUi("mic", "Microphone", 0L) },
        )
        val routes = listOf("home", "live", "menu", "packs", "history", "call:${talk.id}", "settings", "settings/calls", "settings/translation", "settings/log", "setup", "report", "about")
        var now by mutableStateOf(states[0] to routes[0])
        rule.setContent { androidx.compose.runtime.key(now) { TirgumApp(now.first, object : AppActions { override fun ruVoices() = listOf("a", "b") }, now.second) } }
        val left = sortedSetOf<String>()
        for (s in states) for (r in routes) {
            now = s to r
            rule.waitForIdle()
            words(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()).filterTo(left) { t -> t.any { it in 'А'..'я' } }
        }
        assertEquals(sortedSetOf<String>(), left)
    }

    private fun texts(dir: String): Map<String, List<String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml"))
        val out = sortedMapOf<String, List<String>>()
        for (tag in listOf("string", "plurals")) doc.getElementsByTagName(tag).let { l ->
            for (i in 0 until l.length) l.item(i).let { e ->
                out[e.attributes.getNamedItem("name").nodeValue] = Regex("%(\\d\\$)?[sd]").findAll(e.textContent).map { it.value }.toSortedSet().toList()
            }
        }
        return out
    }

    /** The same names in both files, and the same places for what is put into the text. */
    @Test fun bothLanguagesHaveEveryText() = assertEquals(texts("values"), texts("values-ru"))
}
