package app.tirgumlive.ui

import app.tirgumlive.Lang
import app.tirgumlive.Parts
import app.tirgumlive.SpeakerCallService
import app.tirgumlive.tr
import app.tirgumlive.trn
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.remember
import app.tirgumlive.MacLink
import androidx.compose.ui.res.stringResource
import app.tirgumlive.History
import app.tirgumlive.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/**
 * The app's screens: the cards of what is said nearby ([CardsScreen]), a call's live translation (with the
 * menu of the answering machine), the history and one call, the settings, the packs, the call set-up and «Для отладки».
 */
@Composable
fun TirgumApp(state: AppState, actions: AppActions, start: String = "home") {
    TirgumTheme(state.textSize) {
        var stack by rememberSaveable { mutableStateOf(listOf(start)) }
        val top = stack.last()
        fun go(route: String) {
            stack = when (route) {
                "home" -> listOf(route)
                // the live screen is a call's; what is said nearby is translated on the first page
                "live" -> if (state.session?.kind == "call" || state.lastCall != null) stack.filter { it != "live" } + route else listOf("home")
                // a call's transcript at its end takes the live screen's place: back goes where the call began
                else -> if (route.startsWith("call:") && (stack.last() == "live" || stack.last() == "menu"))
                    stack.dropLastWhile { it == "live" || it == "menu" }.ifEmpty { listOf("home") } + route
                else if (stack.last() == route) stack else stack + route
            }
        }
        // the first run opens on «setup» alone: back goes home, not out of the app
        fun back() {
            stack = if (stack.size > 1) stack.dropLast(1) else listOf("home")
        }
        BackHandler(stack.size > 1 || top == "setup" || top == "packs" || top == "pair") {
            if (top == "pair") actions.stopPairing()
            back()
        }
        LaunchedEffect(state.route) {
            state.route?.let { go(it); state.route = null }
        }
        // a session that begins while the app is open shows its live screen; one already going when the app opens does
        // not (0.24.1: the panel over the dialer opens home, and home has «Открыть перевод»)
        var seenStart by rememberSaveable { mutableStateOf(state.session?.startMs) }
        LaunchedEffect(state.session?.startMs) {
            val at = state.session?.startMs
            if (at != null && at != seenStart && state.session?.kind == "call" && top != "live" && top != "menu" && top != "lab") go("live")   // the sound lab keeps its own screen
            seenStart = at
        }
        val p = LocalPalette.current
        Box(Modifier.fillMaxSize().drawBehind { drawBackdrop(p) }) {
            when {
                state.locked && !openLocked(top) -> LockedScreen(state, actions, top) { go("live") }
                top == "home" -> CardsScreen(state, actions, ::go)
                top == "live" -> LiveScreen(state, actions, ::go, ::back)
                top == "menu" -> MenuScreen(state, actions, ::back)
                top == "mac" -> MacScreen(state, actions, ::go, ::back)
                top == "lab" -> LabScreen(state, actions, ::go, ::back)
                top == "mics" -> MicScreen(state, actions, ::back)
                top == "modes" -> SpeakerModesScreen(state, actions, ::back)
                top == "history" -> HistoryScreen(state, actions, ::go, ::back)
                top.startsWith("call:") -> CallScreen(state, actions, top.removePrefix("call:"), ::back)
                top == "settings" -> SettingsScreen(state, actions, ::go, ::back)
                top.startsWith("settings/") -> SettingsPage(state, actions, top.removePrefix("settings/"), ::go, ::back)
                top == "packs" -> PacksScreen(state, actions, ::back)
                top == "about" -> AboutScreen(state, ::back)
                top == "report" -> ReportScreen(state, actions, ::back)
                top == "setup" -> SetupScreen(state, actions, ::go, ::back)
                top == "pair" -> CallGuideScreen(state, actions, ::back)
                top == "debug" -> DebugScreen(state, actions, ::back)
            }
        }
    }
}

/** The screens that may be over the lock screen: the call going on. Any other one, new ones too, waits for the unlocking. */
fun openLocked(route: String) = route == "live" || route == "menu"

/** Over the lock screen in the place of [route]: nothing of it, and Android's own unlocking at once. */
@Composable
private fun LockedScreen(state: AppState, actions: AppActions, route: String, live: () -> Unit) {
    LaunchedEffect(route) { actions.unlock() }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        T(stringResource(R.string.locked), 20.sp, line = 28.sp)
        Btn(stringResource(R.string.unlock), Modifier.fillMaxWidth()) { actions.unlock() }
        if (state.session?.kind == "call") Btn(stringResource(R.string.back_to_call), Modifier.fillMaxWidth(),
            container = LocalPalette.current.secondaryBox, content = LocalPalette.current.onSecondaryBox) { live() }
    }
}

/** What stands between the app and a call, in words. */
@Composable
fun missing(state: AppState): List<String> = buildList {
    if (!state.micAllowed) add(tr(R.string.no_mic))
    when (state.callAccess) {
        CallAccessUi.NOT_PAIRED -> add(stringResource(R.string.calls_missing_pair))
        CallAccessUi.OFF -> add(stringResource(R.string.calls_missing_start))
        CallAccessUi.STARTING -> add(tr(R.string.calls_starting_long))
        CallAccessUi.READY -> {}
    }
    if (!state.overlayAllowed) add(tr(R.string.no_overlay))
}

fun duration(seconds: Long): String = "%02d:%02d".format(seconds / 60, seconds % 60)

fun minutes(seconds: Long): String = when {
    seconds < 60 -> tr(R.string.seconds_short, seconds)
    else -> tr(R.string.minutes_short, (seconds + 30) / 60)
}

// ---------------------------------------------------------------- История

@Composable
fun HistoryRow(h: History.Session, actions: AppActions, short: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val name = actions.nameOf(h) ?: if (h.kind == "call") tr(R.string.call) else tr(R.string.microphone)
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (h.kind == "mic") Avatar(null, Icons.Mic) else Avatar(name.firstOrNull { it.isLetter() }?.uppercase())
        Column(Modifier.weight(1f)) {
            if (short) {
                T(name, 16.sp, line = 22.sp, maxLines = 1)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(name, 16.sp, line = 22.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    T("${time(h.startMs)} · ${minutes(h.seconds)}", 12.sp, p.muted)
                }
            }
            T(h.summary.ifEmpty { tr(R.string.no_translation) }, 14.sp, p.muted, line = 20.sp, maxLines = 1)
        }
        if (short) T("${day(h.startMs, true)}\n${minutes(h.seconds)}", 12.sp, p.muted, align = TextAlign.Right)
    }
}

fun time(ms: Long): String = SimpleDateFormat("HH:mm", Lang.locale).format(Date(ms))

/** «Сегодня», «Вчера», «Пятница, 27 ноября»; `short`: «Пт». */
fun day(ms: Long, short: Boolean = false): String {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    val today = Calendar.getInstance()
    val days = ((today.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis -
        Calendar.getInstance().apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis) / 86_400_000L)
    return when {
        days <= 0L -> tr(R.string.today)
        days == 1L -> tr(R.string.yesterday)
        short && days < 7 -> SimpleDateFormat("EE", Lang.locale).format(c.time).replaceFirstChar { it.uppercase() }
        short -> SimpleDateFormat("d MMM", Lang.locale).format(c.time)
        else -> SimpleDateFormat("EEEE, d MMMM", Lang.locale).format(c.time).replaceFirstChar { it.uppercase() }
    }
}

@Composable
fun HistoryScreen(state: AppState, actions: AppActions, go: (String) -> Unit, back: () -> Unit) {
    val p = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    @Suppress("UNUSED_VARIABLE") val version = state.historyVersion   // a call's lines changed: its summary too
    val shown = state.history.filter { h ->
        (filter == "all" || h.kind == filter) && (query.isBlank() || h.lines.any { it.ru.contains(query, true) || it.he.contains(query) } ||
            (actions.nameOf(h) ?: "").contains(query, true))
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(tr(R.string.history), back = back)
        Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(p.surfaceHigh)
            .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ico(Icons.Search, p.muted, 20.dp)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) T(tr(R.string.search_hint), 16.sp, p.muted)
                BasicTextField(query, { query = it }, Modifier.fillMaxWidth().semantics { contentDescription = tr(R.string.search_hint) },
                    singleLine = true, textStyle = TextStyle(color = p.text, fontSize = 16.sp), cursorBrush = SolidColor(p.primary))
            }
            if (query.isNotEmpty()) IconBtn(Icons.Close, tr(R.string.search_clear)) { query = "" }
        }
        FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((key, label) in listOf("all" to tr(R.string.all), "call" to tr(R.string.calls), "mic" to tr(R.string.microphone))) {
                val on = filter == key
                Row(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (on) p.secondaryBox else androidx.compose.ui.graphics.Color.Transparent)
                    .then(if (on) Modifier else Modifier.border(1.dp, p.outline, RoundedCornerShape(8.dp)))
                    .clickable(role = Role.RadioButton) { filter = key }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (on) Ico(Icons.Check, p.onSecondaryBox, 16.dp)
                    T(label, 14.sp, if (on) p.onSecondaryBox else p.muted, FontWeight.Medium)
                }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            if (state.brokenTalks > 0) item(key = "broken") { BrokenTalks(state.brokenTalks, actions) }
            // an empty list would not say why it is empty
            if (!state.keepTalks && !state.record) item(key = "keeping") {
                SettingRow(stringResource(R.string.history_off), stringResource(R.string.history_off_hint), onClick = { go("settings/storage") }) { Ico(Icons.Chevron, p.muted, 20.dp) }
            }
            var lastDay = ""
            for (h in shown) {
                val d = day(h.startMs)
                if (d != lastDay) {
                    lastDay = d
                    item(key = "day-$d-${h.id}") { T(d, 14.sp, p.muted, FontWeight.Medium, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                }
                item(key = h.id) { HistoryRow(h, actions, short = false) { go("call:${h.id}") } }
            }
            item { Spacer(Modifier.navigationBarsPadding().height(16.dp)) }
        }
    }
}

/** ⚠ Talks that are on the phone but cannot be read: how many, and a way to let them go. */
@Composable
private fun BrokenTalks(n: Int, actions: AppActions) {
    var asking by remember { mutableStateOf(false) }
    Notice(stringResource(R.string.talks_broken, n), Modifier.padding(bottom = 12.dp)) {
        Btn(stringResource(R.string.talks_broken_delete), Modifier.fillMaxWidth(), minHeight = 48.dp) { asking = true }
    }
    if (asking) AlertDialog(onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.talks_broken_ask)) },
        text = { Text(stringResource(R.string.talks_broken_text, n)) },
        confirmButton = { TextButton({ asking = false; actions.deleteBroken() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.keep)) } })
}

// ---------------------------------------------------------------- Настройки

/** The pages of the settings: what a page is about, by its route. */
private fun pageTitle(route: String) = when (route) {
    "calls" -> R.string.calls
    "translation" -> if (Parts.voice) R.string.display_title else R.string.display_title_mute
    "storage", "log" -> R.string.storage_title
    else -> R.string.more_title
}

/** The first page: a few rows, each with what is in it now. What only a few people need is in «Дополнительно». */
@Composable
fun SettingsScreen(state: AppState, actions: AppActions, go: (String) -> Unit, back: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(tr(R.string.settings), back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            SectionRow(Icons.Clock, tr(R.string.history), tr(R.string.history_hint)) { go("history") }
            SectionRow(Icons.Phone, tr(R.string.calls), callsHint(state)) { go("settings/calls") }
            SectionRow(Icons.Translate, stringResource(pageTitle("translation")), stringResource(R.string.display_hint)) { go("settings/translation") }
            SectionRow(Icons.Lock, stringResource(R.string.storage_title), stringResource(if (state.keepTalks) R.string.storage_talks_on else R.string.storage_talks_off) +
                " · " + stringResource(if (state.record) R.string.storage_sound_on else R.string.storage_sound_off) +
                " · " + stringResource(if (state.journal) R.string.storage_journal_on else R.string.storage_journal_off)) { go("settings/storage") }
            // a downloaded pack needs nothing from the user; the big model of «Точный» can still be deleted there
            if (!state.phoneReady || state.exactOffered || state.exactReady) SectionRow(Icons.Download, stringResource(R.string.packs_title),
                stringResource(if (state.exactOffered && state.exactReady) R.string.packs_hint_full else if (state.phoneReady) R.string.packs_hint_standard else R.string.packs_hint_none)) { go("packs") }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = p.outlineSoft)
            SectionRow(Icons.Flag, stringResource(R.string.report_title), stringResource(R.string.report_hint)) { go("report") }
            SectionRow(Icons.Info, stringResource(R.string.about_title), tr(R.string.version_line, state.version)) { go("about") }
            SectionRow(Icons.Gear, stringResource(R.string.more_title), stringResource(if (Parts.voice) R.string.more_hint else R.string.more_hint_mute)) { go("settings/more") }
            if (state.macMode) SectionRow(Icons.Translate, "Где переводить", if (state.place == "phone") "📱 На телефоне" else "💻 На Маке") { go("mac") }
            if (state.macMode) SectionRow(Icons.Gear, "Для отладки", "Связь с Маком, память, меню звонка") { go("debug") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun callsHint(state: AppState): String = if (Parts.micCalls) tr(if (SpeakerCallService.on) R.string.speaker_works else R.string.speaker_off)
else tr(R.string.calls_title) + ": " + when (state.callAccess) {
    CallAccessUi.READY -> tr(R.string.works_low)
    CallAccessUi.STARTING -> tr(R.string.starts_low)
    CallAccessUi.NOT_PAIRED -> stringResource(R.string.calls_pair_short)
    CallAccessUi.OFF -> stringResource(R.string.calls_start_short)
}

/** One page of the settings. «log» is the journal's page of an earlier version, which Android may bring back over an update; any other unknown route is «Дополнительно». */
@Composable
fun SettingsPage(state: AppState, actions: AppActions, route: String, go: (String) -> Unit, back: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(stringResource(pageTitle(route)), back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            when (route) {
                "calls" -> CallsBlock(state, actions, go)
                "translation" -> DisplayBlock(state, actions)
                "storage", "log" -> StorageBlock(state, actions)
                else -> MoreBlock(state, actions)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CallsBlock(state: AppState, actions: AppActions, go: (String) -> Unit) {
    val p = LocalPalette.current
    val left = setupLeft(state, setupTranslator(state))
    if (Parts.micCalls) {
        val context = androidx.compose.ui.platform.LocalContext.current
        T(stringResource(R.string.speaker_about), 13.sp, p.muted, line = 18.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        SettingRow(stringResource(R.string.speaker_service), callsHint(state), onClick = { openAccessibility(context) }) { Ico(Icons.Chevron, p.muted, 20.dp) }
        if (!SpeakerCallService.on) SettingRow(stringResource(R.string.speaker_app_info), stringResource(R.string.speaker_app_info_hint), onClick = { openAppInfo(context) }) { Ico(Icons.Chevron, p.muted, 20.dp) }
        SettingRow(tr(R.string.setup_row), if (left == 0) "✓ " + tr(R.string.setup_ready) else trn(R.plurals.setup_left, left), onClick = { go("setup") }) { Ico(Icons.Chevron, p.muted, 20.dp) }
        SettingRow(stringResource(R.string.speaker_modes), stringResource(R.string.speaker_modes_hint), onClick = { go("modes") }) { Ico(Icons.Chevron, p.muted, 20.dp) }
        return
    }
    T(tr(R.string.calls_about), 13.sp, p.muted, line = 18.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    SettingRow(tr(R.string.calls_title), when (state.callAccess) {
        CallAccessUi.READY -> tr(R.string.calls_ready)
        CallAccessUi.STARTING -> tr(R.string.calls_starting)
        CallAccessUi.NOT_PAIRED -> stringResource(R.string.calls_pair_short)
        CallAccessUi.OFF -> stringResource(if (state.callSoundStopped) R.string.calls_stopped else R.string.calls_start_short)
    }, onClick = { go("pair") }) { Ico(Icons.Chevron, p.muted, 20.dp) }
    SettingRow(tr(R.string.setup_row), if (left == 0) "✓ " + tr(R.string.setup_ready) else trn(R.plurals.setup_left, left), onClick = { go("setup") }) { Ico(Icons.Chevron, p.muted, 20.dp) }
    // not in the middle of a talk
    if (state.callAccess == CallAccessUi.READY && state.session == null) {
        var asking by remember { mutableStateOf(false) }
        SettingRow(stringResource(R.string.calls_stop), stringResource(R.string.calls_stop_hint), onClick = { asking = true })
        if (asking) AlertDialog(onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.calls_stop_ask)) },
            text = { Text(stringResource(R.string.calls_stop_text)) },
            confirmButton = { TextButton({ asking = false; actions.stopCallAccess() }) { Text(stringResource(R.string.calls_stop_yes)) } },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** «Экран, язык, озвучка»: what a phrase looks like and whether it is read aloud. */
@Composable
private fun DisplayBlock(state: AppState, actions: AppActions) {
    watch(state)
    if (state.place == "phone" && state.exactOffered) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ModeSwitch(state, actions)
        T(tr(when {
            state.exactOn -> R.string.mode_exact_hint
            !state.exactRam -> R.string.mode_exact_no_ram
            !state.exactReady -> R.string.mode_exact_no_model
            else -> R.string.mode_fast_hint
        }), 13.sp, LocalPalette.current.muted, line = 18.sp)
    }
    ChoiceRow(tr(R.string.text_size), null, state.textSize,
        listOf("normal" to tr(R.string.size_normal), "large" to tr(R.string.size_large), "huge" to tr(R.string.size_huge))) { actions.setPref("text_size", it) }
    SwitchRow(tr(R.string.show_hebrew), tr(R.string.show_hebrew_hint), state.showHebrew) { actions.setPref("show_hebrew", it.toString()) }
    ChoiceRow(tr(R.string.language), null, state.lang, listOf("ru" to "Русский", "en" to "English")) { actions.setPref("lang", it) }
    if (!Parts.voice) return
    SectionTitle(tr(R.string.voice))
    // off at the start of every session, so there is nothing to choose ahead
    if (state.session != null) SwitchRow(tr(R.string.voice_on), tr(R.string.voice_on_hint), state.speakRu) { actions.setPref("speak_ru", it.toString()) }
    else T(tr(R.string.voice_when), 13.sp, LocalPalette.current.muted, line = 18.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    if (remember(state.tick) { actions.ruVoices() }.isEmpty()) T(tr(R.string.voice_none),
        13.sp, LocalPalette.current.muted, line = 18.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    ChoiceRow(tr(R.string.speed), tr(R.string.speed_hint) +
        if (state.macMode) ". Голос с Мака читает на 2×, а если отстал — на 2,5×" else "",
        state.voiceRate, listOf("1.0" to tr(R.string.speed_1), "1.25" to "1,25×", "1.5" to "1,5×", "1.75" to "1,75×", "2.0" to "2×")) {
        actions.setPref("voice_rate", it)
    }
}

/** What the phone keeps: the text of the talks, their sound and how much room it takes, and the journal of errors. */
@Composable
private fun StorageBlock(state: AppState, actions: AppActions) {
    val p = LocalPalette.current
    var asking by remember { mutableStateOf(false) }
    val bytes = state.sounds.values.sum()
    Column {
        SwitchRow(tr(R.string.keep_talks), tr(if (state.keepTalks) R.string.keep_talks_on else R.string.keep_talks_off), state.keepTalks) { actions.setPref("keep_talks", it.toString()) }
        SwitchRow(tr(R.string.rec_switch), tr(if (state.record) R.string.rec_on else R.string.rec_off), state.record) { on -> if (on) asking = true else actions.setPref("record", "false") }
        if (bytes > app.tirgumlive.Recordings.MUCH) Notice(tr(R.string.rec_much, sizeText(bytes)), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        else if (bytes > 0) T(tr(R.string.rec_total, sizeText(bytes)), 14.sp, p.muted, line = 20.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        SectionTitle(tr(R.string.log))
        LogBlock(state, actions)
    }
    if (asking) AlertDialog(onDismissRequest = { asking = false },
        title = { Text(tr(R.string.rec_ask)) },
        text = { Text(tr(R.string.rec_ask_text)) },
        confirmButton = { TextButton({ asking = false; actions.setPref("record", "true") }) { Text(tr(R.string.rec_turn_on)) } },
        dismissButton = { TextButton({ asking = false }) { Text(tr(R.string.rec_not_now)) } })
}

/** «Дополнительно»: works by itself with the values it has; here for the few who want another one. */
@Composable
private fun MoreBlock(state: AppState, actions: AppActions) {
    watch(state)
    if (Parts.voice) VoiceBlock(state, actions)
    SectionTitle(stringResource(R.string.more_talk))
    // the circle is over a call's own translation
    if (Parts.callSound) SwitchRow(tr(R.string.bubble), if (state.overlayAllowed) tr(R.string.bubble_hint)
    else tr(R.string.bubble_need), state.overlayOn && state.overlayAllowed) {
        if (it && !state.overlayAllowed) actions.requestOverlay()
        actions.setPref("overlay", it.toString())
    }
    SwitchRow(tr(R.string.mic_gain), tr(R.string.mic_gain_hint), actions.knob("mic_gain") == "true") {
        actions.setKnob("mic_gain", it.toString())
    }
}

/** Whose voice reads the translation, and how loud. */
@Composable
private fun VoiceBlock(state: AppState, actions: AppActions) {
    SectionTitle(tr(R.string.voice))
    if (state.macMode) ChoiceRow("Чей голос", "Голос с Мака — в звонке и с микрофона; если он не пришёл, звонок дочитает голос телефона",
        state.voiceEngine, listOf("google" to "Голос телефона", "blue" to "Голос с Мака")) { actions.setPref("voice_engine", it) }
    val voices = remember(state.tick) { actions.ruVoices() }
    if (voices.isNotEmpty()) for ((g, title) in listOf("f" to tr(R.string.voice_f), "m" to tr(R.string.voice_m))) {
        val shown = remember(state.tick, state.voiceF, state.voiceM) { actions.ruVoice(g) }?.takeIf { it in voices } ?: voices.first()
        ChoiceRow(title, if (state.session == null) stringResource(R.string.voice_pick_hint) else null, shown, voices.mapIndexed { i, v -> v to tr(R.string.voice_n, i + 1) }) {
            actions.setPref("voice_$g", it)
            // a sample would cut off the phrases of a talk
            if (state.session == null) actions.hearVoice(g)
        }
    }
    ChoiceRow(tr(R.string.voice_volume), null, state.voiceVolume,
        listOf("1.0" to tr(R.string.vol_100), "0.7" to "70 %", "0.5" to "50 %", "0.3" to tr(R.string.vol_30))) { actions.setPref("voice_volume", it) }
}

/**
 * Reads the tick inside the caller, so the caller is drawn again each second and after each switch and the values it
 * reads through actions.knob() are fresh. Before 0.19.1.1 the rows were wrapped in key(tick), which built them anew each
 * second and closed an open menu within a second.
 */
@Suppress("NOTHING_TO_INLINE")
@Composable
private inline fun watch(state: AppState) { state.tick }

/** «Сохранить журнал»: straight to Downloads/Tirgum; «Отправить» adds the share sheet. */
@Composable
private fun LogBlock(state: AppState, actions: AppActions) {
    val p = LocalPalette.current
    var clearing by remember { mutableStateOf(false) }
    if (clearing) AlertDialog(onDismissRequest = { clearing = false },
        title = { Text(tr(R.string.log_ask)) },
        text = { Text(tr(R.string.log_ask_text)) },
        confirmButton = { TextButton({ clearing = false; actions.clearLog() }) { Text(tr(R.string.clear)) } },
        dismissButton = { TextButton({ clearing = false }) { Text(tr(R.string.keep)) } })
    SwitchRow(tr(R.string.journal_on), tr(R.string.journal_hint), state.journal) { actions.setPref("journal", it.toString()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // three in one row
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val b = Modifier.weight(1f)
            Btn(if (state.sharing) tr(R.string.collecting) else tr(R.string.save), b, minHeight = 48.dp, size = 15.sp, sidePadding = 6.dp,
                enabled = !state.sharing) { actions.saveLog() }
            Btn(tr(R.string.send), b, minHeight = 48.dp, size = 15.sp, sidePadding = 6.dp, enabled = !state.sharing,
                container = p.secondaryBox, content = p.onSecondaryBox) { actions.share() }
            Btn(tr(R.string.clear), b, minHeight = 48.dp, size = 15.sp, sidePadding = 6.dp, enabled = !state.sharing,
                container = p.secondaryBox, content = p.onSecondaryBox) { clearing = true }
        }
        T(state.logLine.ifEmpty { tr(R.string.log_about) },
            13.sp, p.muted, line = 18.sp)
    }
}

// ---------------------------------------------------------------- Первый запуск

/** «Звук звонка»: one line and the way into the guide ([CallGuideScreen]). */
@Composable
fun CallAccessStep(state: AppState, go: (String) -> Unit) {
    val title = tr(R.string.calls_title)
    when (state.callAccess) {
        CallAccessUi.READY -> Step(StepState.DONE, title, tr(R.string.calls_ready))
        CallAccessUi.STARTING -> Step(StepState.LOADING, title, tr(R.string.calls_starting))
        CallAccessUi.NOT_PAIRED -> Step(StepState.WARN, title, tr(R.string.calls_pair_short)) { LinkBtn(tr(R.string.calls_pair)) { go("pair") } }
        CallAccessUi.OFF -> Step(StepState.WARN, title, tr(R.string.calls_start_short)) { LinkBtn(tr(R.string.calls_start)) { go("pair") } }
    }
}

/** The translator is there: the pack on the phone, or the Mac's address. */
@Composable
private fun setupTranslator(state: AppState): Boolean =
    if (state.place == "phone") state.phoneReady else MacLink.url(androidx.compose.ui.platform.LocalContext.current).isNotBlank()

/** How many of the steps of [SetupScreen] are not done. */
private fun setupLeft(state: AppState, translator: Boolean) =
    if (Parts.micCalls) listOf(state.micAllowed, SpeakerCallService.on, translator, state.notificationsAllowed).count { !it }
    else listOf(state.micAllowed, state.callAccess == CallAccessUi.READY, state.overlayAllowed, translator, state.callLogAllowed, state.notificationsAllowed).count { !it }

@Composable
fun SetupScreen(state: AppState, actions: AppActions, go: (String) -> Unit, back: () -> Unit) {
    val p = LocalPalette.current
    val onPhone = state.place == "phone"
    val macSet = setupTranslator(state)
    val left = setupLeft(state, macSet)
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(start = 4.dp)) { IconBtn(Icons.Back, tr(R.string.back), p.text, back) }
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T(tr(R.string.setup_title), 24.sp, line = 32.sp)
            T((if (onPhone) tr(R.string.setup_about)
                else "Телефон отправляет звук на твой Мак через Tailscale, Мак присылает перевод. В облако ничего не уходит.") +
                " " + if (left == 0) tr(R.string.setup_ready) else trn(R.plurals.setup_left, left), 15.sp, p.muted, line = 22.sp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
            Step(if (macSet) StepState.DONE else StepState.TODO, if (onPhone) tr(R.string.translator) else "Мак",
                if (onPhone) (if (macSet) tr(R.string.downloaded) else tr(R.string.download_it))
                else if (macSet) "Адрес задан: распознаёт и переводит твой Мак" else "Задай адрес Мака: Главная → «Перевод на Маке»")
            Step(if (state.micAllowed) StepState.DONE else StepState.TODO, tr(R.string.microphone), if (state.micAllowed) tr(R.string.allowed) else tr(R.string.mic_why)) {
                if (!state.micAllowed) LinkBtn(tr(R.string.allow)) { actions.requestMic() }
            }
            if (Parts.micCalls) {
                val context = androidx.compose.ui.platform.LocalContext.current
                Step(if (SpeakerCallService.on) StepState.DONE else StepState.WARN, stringResource(R.string.speaker_service), callsHint(state)) {
                    if (!SpeakerCallService.on) LinkBtn(stringResource(R.string.speaker_open)) { openAccessibility(context) }
                }
            } else CallAccessStep(state, go)
            if (Parts.callSound) Step(if (state.callLogAllowed) StepState.DONE else StepState.TODO, tr(R.string.call_log),
                if (state.callLogAllowed) tr(R.string.call_log_on) else tr(R.string.call_log_why)) {
                if (!state.callLogAllowed) LinkBtn(tr(R.string.allow)) { actions.requestCallLog() }
            }
            if (Parts.callSound) Step(if (state.overlayAllowed) StepState.DONE else StepState.TODO, tr(R.string.overlay), tr(R.string.overlay_why)) {
                if (!state.overlayAllowed) LinkBtn(tr(R.string.allow)) { actions.requestOverlay() }
            }
            Step(if (state.notificationsAllowed) StepState.DONE else StepState.TODO, tr(R.string.notifications),
                if (state.notificationsAllowed) tr(R.string.allowed) else tr(R.string.notifications_why)) {
                if (!state.notificationsAllowed) LinkBtn(tr(R.string.allow)) { actions.requestNotifications() }
            }
        }
        // 0.20.2: no test call; «Готово» leaves, as back does
        Column(Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp)) {
            Btn(tr(R.string.done), Modifier.fillMaxWidth()) { actions.setupDone(); back() }
        }
    }
}

enum class StepState { DONE, WARN, TODO, LOADING }

@Composable
private fun Step(s: StepState, title: String, hint: String, extra: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        val mark = Modifier.size(32.dp).clip(CircleShape)
        when (s) {
            StepState.DONE -> Box(mark.background(p.primary).semantics { contentDescription = tr(R.string.done) }, contentAlignment = Alignment.Center) { Ico(Icons.Check, p.onPrimary, 18.dp) }
            StepState.WARN -> Box(mark.background(p.warn).semantics { contentDescription = tr(R.string.attention) }, contentAlignment = Alignment.Center) { T("!", 18.sp, p.onWarn, FontWeight.Bold) }
            StepState.LOADING -> Box(mark.background(p.secondaryBox).semantics { contentDescription = tr(R.string.running) }, contentAlignment = Alignment.Center) { Ico(Icons.Download, p.primary, 18.dp) }
            StepState.TODO -> Box(mark.border(2.dp, p.outline, CircleShape).semantics { contentDescription = tr(R.string.not_done) })
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(title, 16.sp, line = 22.sp)
            T(hint, 14.sp, p.muted, line = 20.sp)
            extra()
        }
    }
}

@Composable
private fun LinkBtn(text: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(end = 12.dp),
        contentAlignment = Alignment.CenterStart) {
        T(text, 14.sp, LocalPalette.current.primary, FontWeight.Medium)
    }
}

// ---------------------------------------------------------------- Для отладки

@Composable
fun DebugScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header("Для отладки", back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            watch(state)
            SectionTitle("Сейчас")
            if (state.status.isNotEmpty()) T(state.status, 14.sp, p.muted, line = 20.sp, modifier = Modifier.padding(horizontal = 16.dp))
            Text(state.metrics, Modifier.padding(horizontal = 16.dp), color = p.muted, fontSize = 14.sp, lineHeight = 20.sp)
            if (state.memLine.isNotEmpty()) {
                SectionTitle("Память")
                T(state.memLine, 14.sp, p.muted, line = 20.sp, modifier = Modifier.padding(horizontal = 16.dp))
            }
            SectionTitle("Проверки")
            SwitchRow("Меню «нажмите»", "Кнопки голосового меню под переводом звонка", actions.knob("menu") == "true") {
                actions.setKnob("menu", it.toString())
            }
            // 0.19.3: the journal is only in Настройки → Дополнительно
            T(tr(R.string.version_line, state.version), 12.sp, p.muted, modifier = Modifier.padding(16.dp))
            Spacer(Modifier.height(16.dp))
        }
    }
}
