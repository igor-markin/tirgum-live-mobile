package app.tirgumlive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.R
import app.tirgumlive.adb.PhoneSettings
import app.tirgumlive.tr

/** Where the pairing with Wireless debugging is ([app.tirgumlive.adb.PairingService]). */
enum class Pairing {
    IDLE,
    /** Waits for the window with the code (or, on a paired phone, for Wireless debugging). */
    SEARCHING,
    /** The window is open: the code is asked for in the notification. */
    ASK,
    CHECKING, STARTING, FAILED
}

/**
 * The step the user is on, told by the phone itself and not remembered: whoever left for Settings, closed the app or did a
 * step without it comes back to the right one.
 */
fun guideStep(state: AppState): Int = when {
    state.callAccess == CallAccessUi.READY || state.callAccess == CallAccessUi.STARTING -> 5
    state.pairing == Pairing.CHECKING || state.pairing == Pairing.STARTING || state.pairing == Pairing.FAILED -> 5
    !state.wifiOn || !state.notificationsAllowed -> 1
    !state.developerOn -> 2
    state.pairing == Pairing.ASK -> 4
    else -> 3
}

const val GUIDE_STEPS = 5

/** «Звук звонка», one screen a step: what to do now, one button for it, and nothing else. */
@Composable
fun CallGuideScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    val step = guideStep(state)
    val again = state.callAccess == CallAccessUi.OFF          // paired before: no code this time
    var declined by rememberSaveable { mutableStateOf(false) }
    val leave = { actions.stopPairing(); back() }
    // stopped by the user before: to come here is to want it again, and the app may manage it alone
    LaunchedEffect(Unit) { if (state.callSoundStopped) actions.startCallAccess() }
    LaunchedEffect(step) { actions.guideStep(step) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val names = remember(state.lang) { PhoneSettings.names(context) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(tr(R.string.calls_title), tr(R.string.guide_step, step, GUIDE_STEPS), back = leave)
        Progress(step)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                declined -> Say(tr(R.string.guide_no_title), tr(R.string.guide_no_text))
                step == 1 -> {
                    Say(tr(R.string.guide1_title), tr(R.string.guide1_text))
                    Check(state.wifiOn, tr(if (state.wifiOn) R.string.guide_wifi_on else R.string.guide_wifi_off))
                    Check(state.notificationsAllowed, tr(if (state.notificationsAllowed) R.string.guide_notes_on else R.string.guide_notes_off))
                }
                step == 2 -> {
                    Say(tr(R.string.guide2_title), tr(R.string.guide2_text))
                    Todo(1, tr(R.string.guide2_open))
                    Todo(2, when (PhoneSettings.brand()) {
                        PhoneSettings.Brand.SAMSUNG -> tr(R.string.guide2_samsung, names.build)
                        PhoneSettings.Brand.XIAOMI -> tr(R.string.guide2_xiaomi)
                        PhoneSettings.Brand.OTHER -> tr(R.string.guide2_tap, names.build)
                    })
                    Todo(3, tr(R.string.guide2_pin))
                    Todo(4, tr(if (state.developerHidden) R.string.guide2_say else R.string.guide_come_back))
                }
                step == 3 && again -> {
                    Say(tr(R.string.guide3_again_title), tr(R.string.guide3_again_text))
                    Todo(1, tr(R.string.guide3_on, names.wireless))
                    Todo(2, tr(R.string.guide3_again_wait))
                }
                step == 3 -> {
                    Say(tr(R.string.guide3_title), tr(R.string.guide3_text))
                    Todo(1, tr(R.string.guide3_on, names.wireless))
                    Todo(2, tr(R.string.guide3_code, names.pairCode))
                    Todo(3, tr(R.string.guide3_type))
                    Notice(tr(R.string.guide3_stay))
                }
                step == 4 -> {
                    Say(tr(R.string.guide4_title), tr(R.string.guide4_text))
                    Todo(1, tr(R.string.guide4_window, names.pairCode))
                    Todo(2, tr(R.string.guide4_shade))
                    Todo(3, tr(R.string.guide4_type))
                }
                state.callAccess == CallAccessUi.READY -> {
                    Say(tr(R.string.pair_works), tr(R.string.guide5_ready), StepState.DONE)
                    Todo(1, tr(R.string.guide5_usb, names.usb))
                    when (PhoneSettings.brand()) {
                        PhoneSettings.Brand.SAMSUNG -> Todo(2, tr(R.string.guide5_samsung))
                        PhoneSettings.Brand.XIAOMI -> Todo(2, tr(R.string.guide5_xiaomi))
                        PhoneSettings.Brand.OTHER -> {}
                    }
                    Todo(if (PhoneSettings.brand() == PhoneSettings.Brand.OTHER) 2 else 3, tr(R.string.guide5_test))
                }
                state.pairing == Pairing.FAILED -> Say(tr(R.string.guide5_failed), state.pairingError, StepState.WARN)
                else -> Say(tr(if (state.pairing == Pairing.CHECKING) R.string.pair_checking else R.string.pair_starting), tr(R.string.guide5_wait), StepState.LOADING)
            }
        }
        Column(Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            fun second(text: String, onClick: () -> Unit): @Composable () -> Unit = {
                Btn(text, Modifier.fillMaxWidth(), container = p.secondaryBox, content = p.onSecondaryBox, minHeight = 48.dp, onClick = onClick)
            }
            when {
                declined -> {
                    Btn(tr(R.string.guide_understood), Modifier.fillMaxWidth(), onClick = leave)
                    second(tr(R.string.guide_go_on)) { declined = false }()
                }
                step == 1 -> {
                    if (!state.wifiOn) Btn(tr(R.string.guide_open_wifi), Modifier.fillMaxWidth()) { actions.openWifi() }
                    else Btn(tr(R.string.guide_allow_notes), Modifier.fillMaxWidth()) { actions.requestNotifications() }
                    second(tr(R.string.cancel), leave)()
                }
                step == 2 -> {
                    Btn(tr(R.string.guide_open_about), Modifier.fillMaxWidth()) { actions.openAboutPhone() }
                    if (state.developerHidden) second(tr(R.string.guide2_is_on)) { actions.sayDeveloper(true) }()
                    second(tr(R.string.guide_decline)) { declined = true }()
                }
                step == 3 || step == 4 -> {
                    Btn(tr(if (step == 4) R.string.guide_back_to_code else R.string.guide_open_wireless), Modifier.fillMaxWidth()) { actions.pairCallAccess() }
                    if (step == 3 && !again && state.developerHidden) second(tr(R.string.guide3_missing)) { actions.sayDeveloper(false) }()
                    second(tr(R.string.cancel), leave)()
                }
                state.callAccess == CallAccessUi.READY -> Btn(tr(R.string.done), Modifier.fillMaxWidth(), onClick = leave)
                state.pairing == Pairing.FAILED -> {
                    Btn(tr(R.string.guide_retry), Modifier.fillMaxWidth()) { actions.retryPairing() }
                    second(tr(R.string.cancel), leave)()
                }
                else -> second(tr(R.string.cancel), leave)()
            }
        }
    }
}

/** Five bars, the done ones filled; the words «Шаг N из 5» say the same above. */
@Composable
private fun Progress(step: Int) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 1..GUIDE_STEPS) Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (i <= step) p.primary else p.surfaceHigh))
    }
}

@Composable
private fun Say(title: String, text: String, mark: StepState? = null) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (mark != null) Box(Modifier.size(56.dp).clip(CircleShape).background(when (mark) {
            StepState.DONE -> p.primary
            StepState.WARN -> p.warn
            else -> p.secondaryBox
        }), contentAlignment = Alignment.Center) {
            when (mark) {
                StepState.DONE -> Ico(Icons.Check, p.onPrimary, 30.dp)
                StepState.WARN -> Ico(Icons.Warning, p.onWarn, 30.dp)
                else -> Ico(Icons.Clock, p.primary, 30.dp)
            }
        }
        T(title, 24.sp, line = 32.sp)
        T(text, 16.sp, p.muted, line = 24.sp)
    }
}

/** One numbered thing to do. */
@Composable
private fun Todo(n: Int, text: String) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        DigitBadge(n.digitToChar(), 32.dp, 16f, p.secondaryBox, p.onSecondaryBox)
        T(text, 17.sp, line = 25.sp, modifier = Modifier.weight(1f).padding(top = 3.dp))
    }
}

/** ✓ or ✕ and the words. */
@Composable
private fun Check(ok: Boolean, text: String) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(if (ok) p.primary else p.warn), contentAlignment = Alignment.Center) {
            Ico(if (ok) Icons.Check else Icons.Close, if (ok) p.onPrimary else p.onWarn, 18.dp)
        }
        T(text, 17.sp, line = 25.sp, modifier = Modifier.weight(1f))
    }
}
