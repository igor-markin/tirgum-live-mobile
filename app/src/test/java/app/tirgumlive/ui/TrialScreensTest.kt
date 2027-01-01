package app.tirgumlive.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import app.tirgumlive.BuildConfig
import app.tirgumlive.Parts
import app.tirgumlive.R
import app.tirgumlive.SpeakerCallService
import app.tirgumlive.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import androidx.compose.ui.test.performClick

/** The speakerphone trial's screens: nothing of Wireless debugging and nothing that reads aloud; the microphone in a call is in their place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w412dp-h915dp-xxhdpi", application = android.app.Application::class)
class TrialScreensTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Before fun trial() { Parts.micCalls = true }
    @After fun end() { Parts.micCalls = BuildConfig.SPEAKER_CALL; SpeakerCallService.on = false }

    private fun words(n: SemanticsNode): List<String> = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + listOfNotNull(n.config.getOrNull(SemanticsActions.OnClick)?.label) + n.children.flatMap { words(it) }

    private fun state() = AppState().apply { place = "phone"; micAllowed = true; phoneReady = true }

    @Test fun nothingOfDebuggingOrOfTheVoiceIsLeft() {
        val activity = Robolectric.buildActivity(LanguageActivity::class.java).setup().get()
        var route by mutableStateOf("home"); val s = state()
        activity.setContent { androidx.compose.runtime.key(route) { TirgumApp(s, object : AppActions { override fun ruVoices() = listOf("a", "b") }, route) } }
        val gone = Regex("отладк|разработчик|озвуч|голоса и|голос для|вслух|связать|звук звонка|поверх|ответить с тиргумом|журнал звонков", RegexOption.IGNORE_CASE)
        for (on in listOf(false, true)) for (r in listOf("home", "settings", "settings/calls", "settings/translation", "settings/storage", "settings/more", "setup", "packs", "history", "report")) {
            SpeakerCallService.on = on; route = r; rule.waitForIdle()
            val all = words(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
            assertTrue(r, all.isNotEmpty())
            assertEquals("$r, service $on", emptyList<String>(), all.filter { gone.containsMatchIn(it) })
        }
    }

    /** During a call that Telecom lets the app follow the first page has the call's buttons, listening or not. */
    @Test fun theCallsButtonsAreOnTheFirstPage() {
        SpeakerCallService.on = true
        val got = mutableListOf<String>(); val s = state()
        val acts = object : AppActions {
            override fun micToggle() { got += "mic" }
            override fun speakerToggle() { got += "speaker" }
            override fun press(digit: Char, fromApp: Boolean, typed: Boolean) { got += "$digit" }
            override fun hangUp() { got += "end" }
        }
        val activity = Robolectric.buildActivity(LanguageActivity::class.java).setup().get()
        activity.setContent { TirgumApp(s, acts, "home") }
        rule.onNodeWithText(tr(R.string.speaker)).assertDoesNotExist()
        s.callKeys = true; rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.listen_start)).assertExists()
        for (k in listOf(R.string.mic_word, R.string.speaker, R.string.keys)) rule.onNodeWithText(tr(k)).performClick()
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithText(tr(R.string.hang_up)).performClick()
        assertEquals(listOf("mic", "speaker", "5", "end"), got)
        // muted while it listens: the other side is heard by the same microphone
        rule.onNodeWithText(tr(R.string.speaker_muted)).assertDoesNotExist()
        s.session = SessionUi("mic", tr(R.string.microphone), System.currentTimeMillis()); s.micOff = true; rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.speaker_muted)).assertExists()
        s.callKeys = false; rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.speaker)).assertDoesNotExist()
    }

    /** «Точный» is offered in the trial alone; without its model the switch leads to the packs. */
    @Test fun theTrialOffersTheExactMode() {
        SpeakerCallService.on = true
        val got = mutableListOf<String>(); val s = state()
        val activity = Robolectric.buildActivity(LanguageActivity::class.java).setup().get()
        activity.setContent { TirgumApp(s, object : AppActions { override fun setPref(name: String, value: String) { got += "$name=$value" } }, "home") }
        s.exactReady = true; s.exactRam = true; rule.waitForIdle()
        rule.onNodeWithText("🎯", substring = true).performClick()
        assertEquals(listOf("phone_mode=exact"), got)
        Parts.micCalls = false
        assertEquals(false, AppState().exactOffered)
    }

    @Test fun callsLeadToTheService() {
        val activity: ComponentActivity = Robolectric.buildActivity(LanguageActivity::class.java).setup().get()
        activity.setContent { TirgumApp(state(), object : AppActions {}, "settings/calls") }
        rule.onNodeWithText(tr(R.string.speaker_off)).assertExists()
        rule.onNodeWithText(tr(R.string.speaker_service)).performClick()
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(activity).nextStartedActivity.action)
        SpeakerCallService.on = true; rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.speaker_works)).assertExists()
    }
}
