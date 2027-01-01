package app.tirgumlive.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tirgumlive.History
import app.tirgumlive.Parts
import app.tirgumlive.SpeakerCallService

/** One card of the live screen as the screen shows it: a snapshot, the engine's card keeps changing. */
data class CardUi(
    val id: Int,
    val hebrew: List<String>,
    val covered: Int,
    val russian: String,
    val open: Boolean = false,
    /** Seconds from the session's start. */
    val at: Double = 0.0,
    /** "other", "me" or "mic". */
    val side: String = "other",
    /** The final pass is done (replaced, or the draft kept): «чистовик». */
    val final: Boolean = false,
    /** "he"; "ru" or "en": the card is Russian or English speech, `russian` is it (or its translation). */
    val lang: String = "he",
    /** English and Russian phrases heard in the card's time: all of it, or a part of a Hebrew card. */
    val speech: List<SpeechUi> = emptyList(),
    /** The owner chose the language. */
    val langSet: Boolean = false,
    /** Not a phrase but a word from the app itself; its id is below 0, away from the phrases'. */
    val notice: String = "",
    /** What the recognizer was unsure of: «? не точно». */
    val doubt: app.tirgumlive.live.Doubt = app.tirgumlive.live.Doubt.NONE,
)

/** One English or Russian phrase of a card: as heard, and in Russian (null while it is being translated). */
data class SpeechUi(val lang: String, val text: String, val ru: String?)

/** One button of the answering machine's menu. */
data class MenuItemUi(val digit: Char, val label: String, val hebrew: String, val now: Boolean)

/** A session going on now. */
data class SessionUi(
    val kind: String,              // "call" or "mic"
    val title: String,
    val startMs: Long,
    /** What is heard now («звонок, голос собеседника», «микрофон»), null while nothing is open. */
    val input: String? = null,
    val paused: Boolean = false,
)

/** A pack's download: bytes come, the last file is being checked, or why it stopped. */
data class DownloadUi(val pack: app.tirgumlive.Pack, val done: Long, val total: Long, val checking: Boolean = false,
                      val problem: app.tirgumlive.PackProblem? = null) {
    val running: Boolean get() = problem == null
}

/** «Улучшить»: the talk, its phrases done and all of them, or why it stopped. */
data class ImproveUi(val id: String, val done: Int, val total: Int, val stop: app.tirgumlive.ImproveStop? = null) {
    val running: Boolean get() = stop == null
}

/** Call audio through the app's own shell process: not paired with Wireless debugging, not running, starting, ready. */
enum class CallAccessUi { NOT_PAIRED, OFF, STARTING, READY }

/** Everything the screens show; written on the main thread only. */
class AppState {
    var tick by mutableIntStateOf(0)
    /** A screen the app was asked to open (from the notification or the panel over the dialer). */
    var route by mutableStateOf<String?>(null)
    /** The interface's language, "ru" or "en" ([app.tirgumlive.Lang]). */
    var lang by mutableStateOf("ru")

    /** The phone is locked: over the lock screen the app shows a call's translation and its menu, nothing else ([openLocked]). */
    var locked by mutableStateOf(false)

    // readiness
    var micAllowed by mutableStateOf(false)
    var callAccess by mutableStateOf(CallAccessUi.NOT_PAIRED)
    /** Paired once, and now only the user can bring the call sound back ([app.tirgumlive.SoundLoss]). */
    var callSoundLost by mutableStateOf(false)
    /** The user stopped the call sound: nothing starts it or asks for it until the user does. */
    var callSoundStopped by mutableStateOf(false)
    /** Why the last start of the call-audio process failed, empty when it did not. */
    var callAccessError by mutableStateOf("")
    /** What the guide to the call sound reads off the phone ([guideStep]). */
    var wifiOn by mutableStateOf(false)
    var developerOn by mutableStateOf(false)
    /** The phone does not say whether they are on (Android 17): the user does. */
    var developerHidden by mutableStateOf(false)
    var pairing by mutableStateOf(Pairing.IDLE)
    /** What went wrong and what to do next, in words. */
    var pairingError by mutableStateOf("")
    var callLogAllowed by mutableStateOf(false)
    var overlayAllowed by mutableStateOf(false)
    var notificationsAllowed by mutableStateOf(false)
    /** Result of the test call: null before one, else whether the other side was heard. */
    var testHeard by mutableStateOf<Boolean?>(null)
    var testArmed by mutableStateOf(false)

    // the session
    var session by mutableStateOf<SessionUi?>(null)
    val cards = mutableStateListOf<CardUi>()
    val menu = mutableStateListOf<MenuItemUi>()
    /** A short line after «Нажать» or another action: shown for a few seconds. */
    var note by mutableStateOf<String?>(null)
    /** The [note] that tells of something done (a file saved), not of a trouble. */
    var noteDone by mutableStateOf<String?>(null)
    var elapsed by mutableStateOf(0L)

    /**
     * The floating button over the dialer (0.53.0): [Offer.ANSWER] while a call rings, [Offer.START] during a call that is not translated.
     */
    var offer by mutableStateOf<Offer?>(null)

    // the history
    val history = mutableStateListOf<History.Session>()
    /** Goes up when a call of the history changed inside (its lines): the screens read it to show the change. */
    var historyVersion by mutableIntStateOf(0)

    /** Talks on the phone whose files could not be read. */
    var brokenTalks by mutableIntStateOf(0)

    // settings mirrored from AppPrefs / LiveSettings
    var overlayOn by mutableStateOf(true)
    var showHebrew by mutableStateOf(true)
    /** The user asked to keep the texts of talks, and the journal, on the phone (both off at first). */
    var keepTalks by mutableStateOf(false)
    var journal by mutableStateOf(false)
    /** Every session's sound is written too (off at first); it is being written now. */
    var record by mutableStateOf(false)
    var recording by mutableStateOf(false)
    /** The talks that have a sound file, and its bytes. */
    val sounds = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    /** Where a session is heard and translated: «mac» or «phone» (0.55.0, T-790). */
    var place by mutableStateOf("phone")
    /** The owner's own build (-PmacMode=true) has the Mac as a place too; the beta does not show it anywhere. */
    var macMode by mutableStateOf(app.tirgumlive.BuildConfig.MAC_MODE)
    /** «fast»: Bergamot alone; «exact»: Gemma writes each phrase's last text. */
    var phoneMode by mutableStateOf("fast")
    /**
     * «Точный» is put away for now (22.12.2026): no switch, no «Полный» pack, every session is «Быстрый», whatever was chosen before.
     * Its code stays; true brings it back (the speakerphone trial, the tests and the bench do).
     */
    var exactOffered by mutableStateOf(app.tirgumlive.Parts.exact)
    /** The model of «exact» is downloaded; the phone has the memory for it. */
    var exactReady by mutableStateOf(false)
    var exactRam by mutableStateOf(false)
    /** The phone did not keep up with «Точный»: this session goes on in «Быстрый», the choice itself stays. */
    var exactDropped by mutableStateOf(false)
    /** The translator of the phone mode is downloaded. */
    var phoneReady by mutableStateOf(false)
    /** The download that runs or stopped; null: none since the app began. */
    var download by mutableStateOf<DownloadUi?>(null)
    /** The talk being improved, or the one where it stopped; null: none since the app began, or done. */
    var improving by mutableStateOf<ImproveUi?>(null)
    /** Bytes each pack still needs, and the free ones. */
    var standardLeft by mutableStateOf(app.tirgumlive.Pack.STANDARD.size)
    var fullLeft by mutableStateOf(app.tirgumlive.Pack.FULL.size)
    var freeBytes by mutableStateOf(0L)
    /** The other side's translation read to me in Russian; the female and the male voice by name. */
    var speakRu by mutableStateOf(false)
    var voiceF by mutableStateOf("")
    /** «google»: the phone's voice; «blue»: the voice from the Mac (Silero since 18.12), in a call too since 0.54.0. */
    var voiceEngine by mutableStateOf("google")
    var voiceM by mutableStateOf("")
    var voiceRate by mutableStateOf("1.5")
    var voiceVolume by mutableStateOf("1.0")
    var textSize by mutableStateOf("large")
    /** The microphone of a «Микрофон» session (0.56.0), and how the check got the back one ("": it did not). */
    var listen by mutableStateOf(app.tirgumlive.Listen.USUAL)
    var backMic by mutableStateOf(false)

    // debug
    var status by mutableStateOf("")
    var metrics by mutableStateOf("")
    /** «Память» in «Для отладки»: what runs now, and the memory of the app and of the phone. */
    var memLine by mutableStateOf("")
    var sharing by mutableStateOf(false)
    /** The last journal save: where it went, or why not. */
    var logLine by mutableStateOf("")
    var version by mutableStateOf("")
    /** My microphone is off in the call (0.24.5): the call's mute. */
    var micOff by mutableStateOf(false)
    /** The speakerphone trial during a phone call that Telecom lets it follow: the first page has the call's buttons ([CallControls]). */
    var callKeys by mutableStateOf(false)
    /** The call is heard on the loudspeaker. */
    var speakerOn by mutableStateOf(false)
    /** The call that just ended, for «💾 Сохранить» and «📤 Отправить» on the live screen. */
    var lastCall by mutableStateOf<String?>(null)
    /** Its title: the other side's name or number, or «Звонок». */
    var lastTitle by mutableStateOf("")
    val ready: Boolean
        get() = micAllowed && if (Parts.callSound) callAccess == CallAccessUi.READY && overlayAllowed else SpeakerCallService.on
}

/** What the screens can ask for; the app's [app.tirgumlive.Core] does it. Defaults do nothing (tests). */
interface AppActions {
    fun startMic() {}
    /** A call translated by hand: «Звонок» on «Перевод на Маке», «Перевести» over the dialer. */
    fun startCall() {}
    fun stopSession() {}
    /** The other side's gender for the Mac: "f", "m" or "" (auto). */
    fun setOtherGender(gender: String) {}
    fun togglePause() {}
    fun toDialer() {}
    fun hangUp() {}
    /** `typed`: on the keypad, maybe a card's number or a code: the digit itself is kept nowhere. */
    fun press(digit: Char, fromApp: Boolean, typed: Boolean = false) {}
    /** Asks Android to unlock the phone: over the lock screen only a call is shown. */
    fun unlock() {}
    fun requestMic() {}
    /** Starts the call-audio process now. */
    fun startCallAccess() {}
    fun stopCallAccess() {}
    /** Waits for the code of Wireless debugging (for its port alone on a paired phone) and opens its page. */
    fun pairCallAccess() {}
    /** After a failure: the guide goes back to the step the phone is on. */
    fun retryPairing() {}
    fun stopPairing() {}
    /** The guide shows this step now. */
    fun guideStep(step: Int) {}
    /** The user's word for the developer options, where the phone hides them. */
    fun sayDeveloper(on: Boolean) {}
    fun openWifi() {}
    fun openAboutPhone() {}
    fun requestCallLog() {}
    fun requestOverlay() {}
    fun requestNotifications() {}
    fun armTest() {}
    /** «Микрофон» on or off in the call (0.24.5). */
    fun micToggle() {}
    /** «Громкая»: the call on the loudspeaker, or back. */
    fun speakerToggle() {}
    fun setPref(name: String, value: String) {}
    /** Downloads a pack, or goes on where it stopped; over Wi-Fi alone unless `mobile`. */
    fun downloadPack(pack: app.tirgumlive.Pack, mobile: Boolean = false) {}
    fun stopDownload() {}
    /** Deletes the model of «Точный» (asked first on the screen). */
    fun deleteExact() {}
    /** The phone's Russian voices without network (the settings' choice). */
    fun ruVoices(): List<String> = emptyList()
    /** The voice that reads for "f" or "m" now. */
    fun ruVoice(gender: String): String? = null
    /** ▶: a sample in the voice for "f" or "m". */
    fun hearVoice(gender: String) {}
    fun setKnob(name: String, value: String): Boolean = true
    fun knob(name: String): String = ""
    fun share() {}
    /** Saves the journal to Downloads, no share sheet. */
    fun saveLog() {}
    /** «Очистить журнал»: the journals go, a new journal begins (asked first on the screen). */
    fun clearLog() {}
    fun nameOf(s: History.Session): String? = null
    fun shareCall(id: String) {}
    /** The call as a file to share: "txt" or "srt". */
    fun exportCall(id: String, format: String) {}
    fun deleteCall(id: String) {}
    /** «Улучшить»: the saved talk translated once more by the model of «Точный»; again, it goes on where it stopped. */
    fun improve(id: String) {}
    fun stopImprove() {}
    /** The files of [AppState.brokenTalks] go (asked first on the screen). */
    fun deleteBroken() {}
    fun setupDone() {}
    /** What a problem report would say about this phone and the last session. */
    fun report() = app.tirgumlive.Report("", "", "", "", "")
    /** Opens the letter in the user's mail app; nothing is sent by Tirgum. */
    fun openMail(text: String, withSound: Boolean = false) {}
    /** A talk's sound file, to listen to. */
    fun soundFile(id: String): java.io.File? = null
    fun shareSound(id: String) {}
    /** A copy in the phone's own «Recordings» folder. */
    fun saveSound(id: String) {}
    /** The sound goes, the text stays (asked first on the screen). */
    fun deleteSound(id: String) {}
}

/** What the floating button over the dialer offers. */
enum class Offer { ANSWER, START }
