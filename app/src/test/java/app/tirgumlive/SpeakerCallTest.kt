package app.tirgumlive

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.tirgumlive.ui.TirgumApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class SpeakerWindow : ComponentActivity() {
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))
}

/** The speakerphone trial: with its service on, «Слушать» during a phone call hears the microphone; otherwise nothing is new. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w412dp-h915dp-xxhdpi", application = App::class)
class SpeakerCallTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val audio = app.getSystemService(AudioManager::class.java)

    @Before fun aPhoneCall() {
        ListenInput.replay = { object : AudioInput {
            override val label = "fake"; override val silenced = false
            override fun read(out: ShortArray): Int { Thread.sleep(20); return out.size }
            override fun close() {}
        } }
        App.core.state.micAllowed = true
        audio.mode = AudioManager.MODE_IN_CALL
    }

    @After fun end() {
        App.core.stopSession()
        App.core.state.note = null
        Parts.micCalls = BuildConfig.SPEAKER_CALL
        SpeakerCallService.on = false
        audio.mode = AudioManager.MODE_NORMAL
        ListenInput.replay = null
    }

    @Test fun listeningInACallIsTheMicrophone() {
        Parts.micCalls = true; SpeakerCallService.on = true
        App.core.startMic()
        assertEquals("mic", App.core.sessionKind)
        App.core.callAudio()
        assertEquals("the call does not take it over", "mic", App.core.sessionKind)
        assertNull("nor offers the call's own sound", App.core.state.offer)
    }

    /** Robolectric's clock starts anew in every test, and a call that ended in another one would end in the future ([CallWatch.inCall]). */
    private fun callEndedAt(ms: Long) = CallWatch::class.java.getDeclaredField("leftAt").apply { isAccessible = true }.setLong(null, ms)

    /** After the call the microphone would hear the room: the session ends with the call, but not for a mode that flickers, nor without a call. */
    @Test fun theSessionEndsWithTheCall() {
        Parts.micCalls = true; SpeakerCallService.on = true
        val main = shadowOf(android.os.Looper.getMainLooper())
        callEndedAt(-60_000L)
        App.core.startMic(); App.core.callsChanged()
        audio.mode = AudioManager.MODE_NORMAL; App.core.callsChanged()
        audio.mode = AudioManager.MODE_IN_CALL; main.idleFor(java.time.Duration.ofSeconds(4))
        assertEquals("the call goes on", "mic", App.core.sessionKind)
        audio.mode = AudioManager.MODE_NORMAL; main.idleFor(java.time.Duration.ofSeconds(4))
        assertNull("the call is over", App.core.sessionKind)
        App.core.startMic(); main.idleFor(java.time.Duration.ofSeconds(10))
        assertEquals("a talk nearby goes on", "mic", App.core.sessionKind)
    }

    /** Without the service Android would give silence: the page says what to turn on instead. */
    @Test fun withoutTheServiceTheTrialSaysWhatToTurnOn() {
        Parts.micCalls = true
        App.core.startMic()
        assertNull(App.core.sessionKind)
        assertEquals(tr(R.string.speaker_need), App.core.state.note)
        audio.mode = AudioManager.MODE_NORMAL
        App.core.startMic()
        assertEquals("a talk nearby needs no service", "mic", App.core.sessionKind)
    }

    @Test fun inEveryOtherBuildItIsTheCallAsBefore() {
        Parts.micCalls = false
        App.core.startMic()
        assertEquals("call", App.core.sessionKind)
    }

    /** What serves the call's own sound is not in the trial's package, and its rights are not asked for. */
    @Test fun theTrialAsksForLess() {
        val i = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or PackageManager.GET_PERMISSIONS)
        val has = (i.services.orEmpty().map { it.name } + i.receivers.orEmpty().map { it.name } + i.providers.orEmpty().map { it.name }).toSet()
        for (c in listOf("adb.PairingService", "BootReceiver", "shell.ShellProvider")) assertEquals(c, !BuildConfig.SPEAKER_CALL, "app.tirgumlive.$c" in has)
        for (p in listOf("WRITE_SECURE_SETTINGS", "READ_CALL_LOG", "SYSTEM_ALERT_WINDOW", "ANSWER_PHONE_CALLS"))
            assertEquals(p, !BuildConfig.SPEAKER_CALL, "android.permission.$p" in i.requestedPermissions.orEmpty())
        // the call's buttons: every build follows a call once it has the right
        assertTrue("app.tirgumlive.CallWatch" in has)
        assertTrue("android.permission.MANAGE_ONGOING_CALLS" in i.requestedPermissions.orEmpty())
    }

    /** Without Telecom's word no button pretends: the microphone's goes back, a key says that it was not sent, listening or not. */
    @Test fun aButtonThatDidNothingSaysSo() {
        Parts.micCalls = true
        App.core.micToggle(); settle { !App.core.state.micOff }
        assertFalse(App.core.state.micOff)
        App.core.press('5', fromApp = true, typed = true); settle { App.core.state.note != null }
        assertEquals(tr(R.string.press_failed, "5"), App.core.state.note)
    }

    private fun settle(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!done() && System.currentTimeMillis() < end) { Thread.sleep(20); shadowOf(android.os.Looper.getMainLooper()).idle() }
    }

    /** The choice of the microphone is for the trial alone. */
    @Test fun onlyTheTrialChoosesTheMicrophoneItself() {
        assertEquals(BuildConfig.SPEAKER_CALL, Listen.AUTO in Listen.offered)
        assertEquals(if (BuildConfig.SPEAKER_CALL) Listen.AUTO else Listen.USUAL, Listen.of(null))
        assertEquals(Listen.BACK, Listen.of("back"))
    }

    /** Accessibility is a right the public build must not ask for. */
    @Test fun onlyTheTrialDeclaresTheService() {
        val declared = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SERVICES).services.orEmpty().map { it.name }
        assertEquals(BuildConfig.SPEAKER_CALL, SpeakerCallService::class.java.name in declared)
    }

    /** One call, every mode: a refused one keeps its row and does not stop the rest. */
    @Test fun everyModeIsTriedInOneRun() {
        val loud = FloatArray(16000) { if (it / 1600 % 2 == 0) .1f else .001f }
        val rows = SpeakerModes.run(listOf(
            SpeakerModes.Step("три", 1) { listOf(SpeakerModes.Heard("1", loud), SpeakerModes.Heard("2", FloatArray(16000))) },
            SpeakerModes.Step("сломан", 1) { error("занят") },
            SpeakerModes.Step("заглушён", 1) { listOf(SpeakerModes.Heard("заглушён", loud, silenced = true)) },
        ), recognize = { "שלום עולם" }) {}
        assertEquals(listOf("1", "2", "сломан", "заглушён"), rows.map { it.name })
        assertEquals(listOf(2, 0, 0, 0), rows.map { it.words })
        assertEquals(listOf("", SpeakerModes.NOTHING, "занят", SpeakerModes.SILENCED), rows.map { it.why })
        assertEquals(40.0, rows[0].level!!.over, 1.0)
    }

    /** The first page: a line while the service is off, and nothing of the microphone when all is well. */
    @Test fun theFirstPageIsQuietWhenAllIsWell() {
        Parts.micCalls = true
        val window = Robolectric.buildActivity(SpeakerWindow::class.java).setup().get()
        window.setContent { TirgumApp(App.core.state, App.core, "home") }
        rule.onNodeWithText(tr(R.string.speaker_need)).assertExists()
        rule.onNodeWithText(tr(R.string.speaker_modes)).assertDoesNotExist()
        SpeakerCallService.on = true; rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.speaker_need)).assertDoesNotExist()
        SpeakerCallService.on = false; rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.no_call_sound_fix)).performClick(); rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.speaker_service)).performClick()
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS, shadowOf(window).nextStartedActivity.action)
        rule.onNodeWithText(tr(R.string.speaker_app_info)).performClick()
        assertEquals("package:${app.packageName}", shadowOf(window).nextStartedActivity.dataString)
        SpeakerCallService.on = true; rule.waitForIdle()
        rule.onNodeWithText(tr(R.string.speaker_app_info)).assertDoesNotExist()
        rule.onNodeWithText(tr(R.string.speaker_modes)).assertExists()
    }
}
