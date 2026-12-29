package app.tirgumlive.ui

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.test.core.app.ApplicationProvider
import app.tirgumlive.History
import app.tirgumlive.Lang
import app.tirgumlive.R
import app.tirgumlive.tr
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** A window in the app's language, as [app.tirgumlive.MainActivity] is. */
class LanguageActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))
}

/**
 * The interface on a phone set to English: Russian unless the user chose English, with no word of the other language left on any
 * screen of the public build; and both languages have every text.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w412dp-h915dp-xxhdpi", application = android.app.Application::class)
class LanguageTest {
    @get:Rule val rule = createEmptyComposeRule()

    private fun words(n: SemanticsNode): List<String> = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + listOfNotNull(n.config.getOrNull(SemanticsActions.OnClick)?.label) +
        n.children.flatMap { words(it) }

    @Test fun noRussianWordsInEnglish() {
        // the language's own name stays as it is written in it
        assertEquals(sortedSetOf<String>(), onScreens("en").filterTo(sortedSetOf()) { t -> t.any { it in 'А'..'я' } && "Русский" !in t })
    }

    /** Names that have no Russian form; everything else in Latin letters is a text somebody forgot. */
    private val names = Regex("(?:Загрузки/|папка )Tirgum|Android|Wi.Fi|USB|Hugging Face|Mozilla|Google|GitHub|Apache|MIT|BSD|MPL|Senior AI Engineer|AI Engineer|LinkedIn|Telegram|tinyasr|Hi|English|txt|srt|" +
        "[\\w.-]+@[\\w.-]+|https?://\\S+")

    @Test fun russianOnAnEnglishPhone() {
        val left = onScreens("ru", skip = setOf("about")).filterTo(sortedSetOf()) { t -> Regex("[A-Za-z]{2,}").containsMatchIn(names.replace(t, "")) }
        assertEquals(sortedSetOf<String>(), left)
        assertEquals("Настройки", tr(R.string.settings))
    }

    private fun onScreens(lang: String, skip: Set<String> = emptySet()): Set<String> {
        Lang.choose(ApplicationProvider.getApplicationContext(), lang)
        val talk = History.Session("20261221-100000", "call", 0L, 75_000L).apply { lines += History.Line(1, "other", 2.0, "שלום", "Hi", true) }
        fun blank() = AppState().apply { macMode = false; history += talk }
        val states = listOf(
            blank(),
            blank().apply { micAllowed = true; callAccess = CallAccessUi.OFF; phoneReady = true; exactRam = true; callSoundLost = true },
            blank().apply { micAllowed = true; callAccess = CallAccessUi.READY; overlayAllowed = true; callLogAllowed = true; notificationsAllowed = true
                phoneReady = true; exactReady = true; exactRam = true; phoneMode = "exact" },
            blank().apply { session = SessionUi("mic", tr(R.string.microphone), 0L); cards += CardUi(1, listOf("שלום"), 1, "Hi") },
            blank().apply { session = SessionUi("call", tr(R.string.call), 0L); cards += CardUi(1, listOf("שלום"), 1, "Hi"); menu += MenuItemUi('1', "", "", true) },
            blank().apply { lastCall = talk.id },
            blank().apply { wifiOn = true; notificationsAllowed = true },
            blank().apply { wifiOn = true; notificationsAllowed = true; developerHidden = true },
            blank().apply { wifiOn = true; notificationsAllowed = true; developerHidden = true; developerOn = true },
            blank().apply { wifiOn = true; notificationsAllowed = true; developerOn = true },
            blank().apply { wifiOn = true; notificationsAllowed = true; developerOn = true; callAccess = CallAccessUi.OFF },
            blank().apply { wifiOn = true; notificationsAllowed = true; developerOn = true; pairing = Pairing.ASK },
            blank().apply { pairing = Pairing.CHECKING },
            blank().apply { pairing = Pairing.FAILED; pairingError = tr(R.string.pair_closed) },
            blank().apply { record = true; recording = true; sounds[talk.id] = 2_100_000_000L; session = SessionUi("mic", tr(R.string.microphone), 0L) },
        )
        val routes = listOf("home", "live", "menu", "packs", "history", "call:${talk.id}", "settings", "settings/calls", "settings/translation", "settings/storage", "settings/more", "setup", "pair", "report", "about") - skip
        var now by mutableStateOf(states[0] to routes[0])
        val window = Robolectric.buildActivity(LanguageActivity::class.java).setup().get()
        window.setContent { androidx.compose.runtime.key(now) { TirgumApp(now.first, object : AppActions { override fun ruVoices() = listOf("a", "b") }, now.second) } }
        val left = sortedSetOf<String>()
        for (s in states) for (r in routes) {
            now = s to r
            rule.waitForIdle()
            left += words(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        }
        return left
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
