package app.tirgumlive.ui

import app.tirgumlive.R
import app.tirgumlive.tr
import app.tirgumlive.trn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.CallText
import app.tirgumlive.History
import app.tirgumlive.Improve
import app.tirgumlive.MacLink

// ---------------------------------------------------------------- one card

internal fun clock(seconds: Double): String {
    val s = seconds.toLong().coerceAtLeast(0)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** «Я», «Рядом», or the other side: its name or number when the phone knows it, else «Собеседник». */
private fun sideLabel(side: String, other: String? = null) = when (side) {
    "me" -> tr(R.string.me)
    "mic" -> tr(R.string.nearby)
    else -> other ?: tr(R.string.other_side)
}

/** A dashed outline: the card that is still being heard. */
private fun Modifier.dashed(color: Color) = drawBehind {
    drawRoundRect(color, style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
        cornerRadius = CornerRadius(24.dp.toPx()))
}

/** «по-русски», «по-английски»: the language of a card that is not Hebrew. */
fun langLabel(lang: String) = when (lang) {
    "ru" -> tr(R.string.in_russian)
    "en" -> tr(R.string.in_english)
    else -> tr(R.string.in_hebrew)
}

@Composable
fun LiveCard(card: CardUi, partial: String?, showHebrew: Boolean, now: Boolean, onLanguage: ((String) -> Unit)? = null, other: String? = null) {
    val p = LocalPalette.current
    val scale = LocalTextScale.current
    val open = card.open
    var choosing by remember(card.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(CardShape).background(if (open) Color.Transparent else p.surface)
        .then(if (open) Modifier.dashed(p.outline) else Modifier.border(1.dp, p.edge, CardShape))
        .then(if (onLanguage != null) Modifier.clickable(onClickLabel = tr(R.string.pick_language)) { choosing = !choosing } else Modifier)
        .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val tag = if (card.lang != "he") " · ${langLabel(card.lang)}" else ""
            Caps("${sideLabel(card.side, other)} · ${if (now) tr(R.string.now) else clock(card.at)}$tag", modifier = Modifier.weight(1f))
            if (card.final) {
                Ico(Icons.Check, p.primary, 14.dp)
                Spacer(Modifier.width(4.dp))
                T(tr(R.string.final_text), 12.sp, p.primary, FontWeight.Medium, spacing = .4.sp)
            } else {
                // «перевожу» is «черновик»: the draft comes at once, the final pass replaces it
                Ico(Icons.Pencil, p.muted, 14.dp)
                Spacer(Modifier.width(4.dp))
                T(tr(R.string.draft_text), 12.sp, p.muted, FontWeight.Medium, spacing = .4.sp)
            }
        }
        val waiting = !card.final && card.lang == "he" && card.russian.isBlank()
        val ru = card.russian.ifBlank { if (open || waiting) "…" else "" }
        // a draft is as big as the other phrases and half as bright;
        // the «✎ черновик» word above it says which it is, not the colour alone
        val draft = !card.final && card.lang == "he"
        if (ru.isNotEmpty()) T(ru, (20 * scale).sp, if (draft || open) p.text.copy(alpha = .5f) else p.text, line = (28 * scale).sp)
        if (card.lang == "en") {
            // the English as heard, under its translation
            T(card.speech.joinToString(" ") { it.text }, (15 * scale).sp, p.muted, line = (22 * scale).sp)
        }
        // the Hebrew while its translation is not there yet, even with «показывать иврит» off
        if (card.lang == "he" && (showHebrew || waiting) && card.hebrew.isNotEmpty()) {
            val text = buildAnnotatedString {
                card.hebrew.forEachIndexed { i, w ->
                    if (i > 0) append(' ')
                    if (i < card.covered || !open || waiting) append(w)
                    else withStyle(SpanStyle(color = p.unheard, textDecoration = TextDecoration.Underline)) { append(w) }
                }
                if (open && partial != null) {
                    append(' ')
                    // the word still being written: italic, in a colour that keeps 4.5:1 (the outline grey has 4.3)
                    withStyle(SpanStyle(color = p.unheard, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) { append(partial) }
                }
            }
            Text(text, Modifier.fillMaxWidth(), color = p.muted, fontSize = (15 * scale).sp, lineHeight = (22 * scale).sp, style = HebrewStyle)
        }
        if (card.lang == "he") for (line in card.speech) {
            // a Russian or English phrase inside a Hebrew card (a menu in several languages)
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.secondaryBox).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Caps(langLabel(line.lang), p.onSecondaryBox)
                if (line.lang == "en") {
                    T(line.ru ?: "…", (17 * scale).sp, p.onSecondaryBox, line = (24 * scale).sp)
                    T(line.text, (14 * scale).sp, p.onSecondaryBox, line = (20 * scale).sp)
                } else T(line.text, (17 * scale).sp, p.onSecondaryBox, line = (24 * scale).sp)
            }
        }
        if (choosing && onLanguage != null) {
            T(tr(R.string.said_in), 13.sp, p.muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((lang, label) in listOf("he" to tr(R.string.in_hebrew), "ru" to tr(R.string.in_russian), "en" to tr(R.string.in_english))) {
                    val current = card.lang == lang
                    Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (current) p.primaryBox else p.surface).border(1.dp, p.outlineSoft, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { choosing = false; if (!current) onLanguage(lang) }
                        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (current) Ico(Icons.Check, p.onPrimaryBox, 16.dp)
                        T(label, 15.sp, if (current) p.onPrimaryBox else p.text, FontWeight.Medium)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- live translation of a call

@Composable
fun LiveScreen(state: AppState, actions: AppActions, go: (String) -> Unit, back: () -> Unit) {
    val p = LocalPalette.current
    val s = state.session
    val cards = state.cards
    // a call that just ended keeps its screen: its name, its cards and «Готово»
    val ended = s == null && state.lastCall != null
    val call = s?.kind == "call" || ended
    val live = s?.kind == "call"
    val word = tr(R.string.call)
    val title = s?.title ?: if (ended) state.lastTitle else tr(R.string.translation)
    // «Звонок · 01:12» under the name; a call without a name is «Звонок» itself
    val subtitle = if (call) listOfNotNull(word.takeIf { live && title != word }, tr(R.string.call_ended).takeIf { ended }, duration(state.elapsed),
        tr(R.string.rec_now).takeIf { live && state.recording }).joinToString(" · ")
        else if (s == null) tr(R.string.ended) else if (state.recording) tr(R.string.rec_now) else null
    // without the call's sound nothing will be translated: no promise that it will
    val deaf = live && state.callAccess != CallAccessUi.READY && (state.callSoundLost || state.callSoundStopped || state.callAccess == CallAccessUi.NOT_PAIRED)
    // the same, told by the sound itself: it does not open, or gives only silence
    val silent = MacLink.noSound.takeIf { live && !deaf }
    GlassScreen(top = {
        // a call in progress: the engine, the other side, the voice and the menu in one row of signs and words, on the same glass
        Header(title, subtitle, back = back, maxLines = if (call) 1 else 2, more = if (live) ({ CallStatusRow(state, actions) { go("menu") } }) else null) {
            IconBtn(Icons.Gear, tr(R.string.settings)) { go("settings") }
        }
        // on a call the Mac's plate is there only when something is wrong: big, a sign and words
        if (live && (MacLink.conn == MacLink.Conn.OFFLINE || MacLink.conn == MacLink.Conn.BUSY)) MacStatus(Modifier.padding(top = 8.dp))
        if (deaf) NoCallSound(Modifier.padding(top = 8.dp), go)
        if (silent != null) Notice(silent, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }, bottom = {
        when {
            ended -> AfterCall(state, actions, back)
            live -> CallControls(state, actions)
            else -> Btn(tr(R.string.done), Modifier.fillMaxWidth()) { back() }
        }
    }) { bars ->
        if (cards.isEmpty() && (s == null || MacLink.partial.isBlank())) Box(Modifier.fillMaxSize().padding(bars)) {
            if (!deaf && silent == null) T(when {
                s == null && !ended -> tr(R.string.nothing_heard)
                s != null && MacLink.conn != MacLink.Conn.ONLINE -> if (!state.macMode || MacLink.phoneSession) tr(R.string.soon_models) else "Перевод появится, когда Мак будет на связи."
                else -> tr(R.string.soon_other)
            }, 16.sp, p.muted, line = 24.sp, modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 20.dp, vertical = 24.dp))
        } else Phrases(state, live = s != null, clock = true, other = (s?.title ?: state.lastTitle).takeIf { call && it.isNotEmpty() && it != word }, bars = bars)
    }
}

/**
 * The call's buttons: my microphone (on: filled, with ✓; off: struck out; a long press says what it does), «Громкая» (the loudspeaker, on and off), «Клавиши» (the
 * app's own keypad: the tones go straight into the call, no jump to the dialer) and «Завершить» (ends the call
 * here). Each is a sign and a word, never a colour alone.
 */
@Composable
fun CallControls(state: AppState, actions: AppActions) {
    val p = LocalPalette.current
    state.tick   // drawn again after a tap
    var tip by remember { mutableStateOf<String?>(null) }
    var keypad by remember { mutableStateOf(false) }
    LaunchedEffect(tip) { if (tip != null) { kotlinx.coroutines.delay(1800); tip = null } }
    Column(Modifier.fillMaxWidth().glassBar(KeysShape).padding(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        tip?.let { t ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                T(t, 14.sp, p.sheet, FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(p.text)
                    .padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        NoteLine(state, Modifier.padding(start = 11.dp))
        if (keypad) Keypad { actions.press(it, fromApp = true, typed = true) }
        // the phone's largest font would break the words of four keys: they grow to 1.15 at most
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f))) {
            Row(Modifier.fillMaxWidth().height(78.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                val off = state.micOff
                CallKey(if (off) Icons.MicOff else Icons.Mic, tr(R.string.mic_word), !off, if (off) tr(R.string.mic_turn_on) else tr(R.string.mic_turn_off),
                    if (off) tr(R.string.mic_is_off) else tr(R.string.mic_is_on), { tip = it }) { actions.micToggle() }
                val loud = state.speakerOn
                CallKey(Icons.Loud, tr(R.string.speaker), loud, if (loud) tr(R.string.speaker_turn_off) else tr(R.string.speaker_turn_on),
                    if (loud) tr(R.string.speaker_is_on) else tr(R.string.speaker_is_off), { tip = it }) { actions.speakerToggle() }
                CallKey(if (keypad) Icons.Close else Icons.Keypad, if (keypad) tr(R.string.hide) else tr(R.string.keys), keypad,
                    if (keypad) tr(R.string.keys_hide) else tr(R.string.keys_show), null, { tip = it }) { keypad = !keypad }
                CallKey(Icons.HangUp, tr(R.string.hang_up), false, tr(R.string.hang_up_long), null, { tip = it }, role = Role.Button, bg = END_CALL, fg = Color.White) { actions.hangUp() }
            }
        }
    }
}

/** One key of the call: a sign above its word; [on] is a fill and a ✓. A long press says what it does. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun androidx.compose.foundation.layout.RowScope.CallKey(sign: ImageVector, word: String, on: Boolean, hint: String, said: String?, showTip: (String) -> Unit,
                                                                role: Role = Role.Switch, bg: Color? = null, fg: Color? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(25.dp)
    val ink = fg ?: if (on) p.onPrimary else p.onSecondaryBox
    Box(Modifier.weight(1f).fillMaxHeight().clip(shape).background(bg ?: if (on) p.primary else p.secondaryBox)
        .combinedClickable(role = role, onClickLabel = hint, onLongClick = { showTip(hint) }, onClick = onClick)
        .semantics { if (said != null) contentDescription = said }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Ico(sign, ink, 27.dp)
            T(word, 13.sp, ink, FontWeight.Medium, line = 16.sp, maxLines = 1)
        }
        if (on) T("✓", 12.sp, ink, FontWeight.ExtraBold, modifier = Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 11.dp))
    }
}

/** Dark red, white words: «Завершить» says itself; the colour only repeats it. */
private val END_CALL = Color(0xFFB3261E)

/** The app's own keypad, as a phone's: 1–9, *, 0, #, each with its letters. */
@Composable
private fun Keypad(press: (Char) -> Unit) {
    val p = LocalPalette.current
    val rows = listOf(listOf('1' to "", '2' to "ABC", '3' to "DEF"), listOf('4' to "GHI", '5' to "JKL", '6' to "MNO"),
        listOf('7' to "PQRS", '8' to "TUV", '9' to "WXYZ"), listOf('*' to "", '0' to "+", '#' to ""))
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((d, letters) in row) Column(Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(16.dp)).background(p.surface)
                .border(1.dp, p.outlineSoft, RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClickLabel = tr(R.string.press_d, d.toString())) { press(d) }
                .semantics(mergeDescendants = true) { contentDescription = tr(R.string.key_d, d.toString()) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                T(d.toString(), 24.sp, p.text, FontWeight.Medium, line = 26.sp)
                if (letters.isNotEmpty()) T(letters, 10.sp, p.muted, line = 12.sp)
            }
        }
    }
}

/** After a call with nothing heard: one «✓ Готово»; a call with words opens its transcript by itself. */
@Composable
private fun AfterCall(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    state.lastCall ?: return
    Column(Modifier.fillMaxWidth().glassBar(KeysShape).padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NoteLine(state, Modifier.padding(start = 11.dp))
        Btn(tr(R.string.done), Modifier.fillMaxWidth(), icon = Icons.Check, minHeight = 60.dp) { state.lastCall = null; back() }
    }
}

/**
 * The call's state in one row: the Mac «✓ Мак 14 мс», the other
 * side «Женщина ▾» (a tap chooses) and «Меню 5» (a tap opens it). Each is a sign and a word, never a colour alone.
 */
@Composable
private fun CallStatusRow(state: AppState, actions: AppActions, openMenu: () -> Unit) {
    val p = LocalPalette.current
    val s = state.session
    // one row, whatever the count: equal cells, the sign above its word
    // the phone's largest font would break the words of five cells: the row grows to 1.15 at most
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f))) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 9.dp, end = 9.dp, bottom = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val cell = Modifier.weight(1f).fillMaxHeight()
        val (sign, word) = if (!state.macMode || MacLink.phoneSession) when (MacLink.conn) {
            MacLink.Conn.ONLINE -> Icons.Mobile to tr(R.string.phone)
            MacLink.Conn.CONNECTING -> Icons.Clock to tr(R.string.loading)
            else -> Icons.Warning to tr(R.string.not_running)
        } else when (MacLink.conn) {
            MacLink.Conn.ONLINE -> Icons.Check to ("Мак" + (MacLink.rttMs?.let { " $it мс" } ?: ""))
            MacLink.Conn.CONNECTING -> Icons.Clock to "Мак: подключаюсь"
            MacLink.Conn.BUSY -> Icons.Warning to "Мак занят"
            MacLink.Conn.OFFLINE -> Icons.Warning to "Мак недоступен"
            MacLink.Conn.OFF -> Icons.Close to "Мак выкл."
        }
        Chip(sign, word, modifier = cell)
        var choosing by remember { mutableStateOf(false) }
        val genders = listOf("" to tr(R.string.auto), "f" to tr(R.string.woman), "m" to tr(R.string.man))
        val now = genders.firstOrNull { it.first == MacLink.otherGender } ?: genders[0]
        // on auto (the default since 16.12) the word shows whom the Mac hears and that it is a guess
        val heard = MacLink.heardGender.takeIf { MacLink.otherGender.isEmpty() }
        val gWord = when (heard) { "f" -> tr(R.string.auto_f); "m" -> tr(R.string.auto_m); else -> now.second }
        val said = when (heard) { "f" -> tr(R.string.auto_f_said); "m" -> tr(R.string.auto_m_said); else -> now.second.lowercase() }
        Box(cell) {
            Chip(Icons.Person, gWord, caret = true, said = tr(R.string.other_said, said), modifier = Modifier.fillMaxSize()) { choosing = true }
            DropdownMenu(choosing, { choosing = false }) {
                for ((value, word2) in genders) {
                    val on = value == MacLink.otherGender
                    DropdownMenuItem(text = { T((if (on) "✓ " else "    ") + word2, 17.sp, p.text, if (on) FontWeight.Bold else FontWeight.Normal) },
                        modifier = Modifier.semantics {
                            contentDescription = tr(R.string.other_side) + ": " + (if (value.isEmpty()) tr(R.string.auto_by_speech) else word2.lowercase()) + if (on) ", " + tr(R.string.chosen) else ""
                        },
                        onClick = { choosing = false; actions.setOtherGender(value) })
                }
            }
        }
        // the Russian voice: a tap turns it on or off; the sign and the word say which
        Chip(if (state.speakRu) Icons.Speaker else Icons.SpeakerOff, if (state.speakRu) tr(R.string.voice) else tr(R.string.voice_off),
            said = if (state.speakRu) tr(R.string.voice_is_on) else tr(R.string.voice_is_off), modifier = cell) {
            actions.setPref("speak_ru", (!state.speakRu).toString())
        }
        if (state.menu.isNotEmpty()) Chip(Icons.Keypad, tr(R.string.menu_n, state.menu.size), said = trn(R.plurals.menu_said, state.menu.size), modifier = cell, onClick = openMenu)
    }
    }
}

/** One sign above its word in a frame; with [onClick] a button, with [caret] a list to open. */
@Composable
private fun Chip(sign: ImageVector, word: String, said: String? = null, caret: Boolean = false, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(18.dp)
    val fg = if (onClick != null) p.onSecondaryBox else p.text
    Column(modifier.heightIn(min = 48.dp).clip(shape)
        .background(if (onClick != null) p.secondaryBox else Color.Transparent).border(1.dp, p.outlineSoft, shape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .semantics(mergeDescendants = true) { if (said != null) contentDescription = said }
        .padding(horizontal = 2.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ico(sign, fg, 19.dp)
            if (caret) Ico(Icons.CaretDown, fg, 14.dp)
        }
        T(word, 12.sp, fg, FontWeight.Medium, line = 14.sp, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
    }
}

// ---------------------------------------------------------------- the menu, as a list

@Composable
fun MenuScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.scrim)) {
        Box(Modifier.weight(1f).fillMaxWidth().clickable(onClickLabel = tr(R.string.close), onClick = back))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(p.sheet)
            .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(32.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(p.outline).align(Alignment.CenterHorizontally))
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    T(tr(R.string.menu_title), 22.sp, line = 28.sp)
                    T(tr(R.string.menu_hint), 14.sp, p.muted, line = 20.sp)
                }
                IconBtn(Icons.Close, tr(R.string.close), p.muted, back)
            }
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.menu.isEmpty()) T(tr(R.string.menu_empty), 16.sp, p.muted, line = 24.sp)
                for (m in state.menu) {
                    val big = bigFont()
                    FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (m.now) p.primaryBox else p.surface)
                        .then(if (m.now) Modifier.border(2.dp, p.primary, RoundedCornerShape(16.dp)) else Modifier)
                        .padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically,
                        maxItemsInEachRow = if (big) 2 else 3) {
                        DigitBadge(m.digit, 48.dp, 22f, p.primary, p.onPrimary)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            T(m.label.ifEmpty { tr(R.string.menu_item, m.digit.toString()) }, 17.sp, if (m.now) p.onPrimaryBox else p.text, line = 22.sp)
                            if (m.now) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Ico(Icons.Wave, p.onPrimaryBox, 14.dp)
                                T(tr(R.string.menu_now), 12.sp, p.onPrimaryBox, FontWeight.Medium)
                            } else if (m.hebrew.isNotEmpty() && state.showHebrew) {
                                Text(m.hebrew, Modifier.fillMaxWidth(), color = p.muted, fontSize = 13.sp, style = HebrewStyle)
                            }
                        }
                        Btn(tr(R.string.press), if (big) Modifier.fillMaxWidth() else Modifier, minHeight = 44.dp, shape = RoundedCornerShape(22.dp), size = 14.sp) { actions.press(m.digit, fromApp = true); back() }
                    }
                }
            }
            Notice(tr(R.string.menu_about))
        }
    }
}

// ---------------------------------------------------------------- back from the dialer

/**
 * The round button over the dialer during a call (no floating panel): one tap opens the call's translation again; it can be dragged up and down.
 */
@Composable
fun ReturnBubble(state: AppState, onOpenApp: () -> Unit, onDrag: (Int) -> Unit) {
    TirgumTheme(state.textSize) {
        val p = LocalPalette.current
        Box(Modifier.padding(8.dp).size(60.dp).shadow(6.dp, CircleShape).clip(CircleShape).background(p.primary)
            .border(2.dp, p.onPrimary, CircleShape)
            .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> onDrag(dy.toInt()) } }
            .clickable(role = Role.Button, onClickLabel = tr(R.string.return_to), onClick = onOpenApp)
            .semantics { contentDescription = tr(R.string.return_said) }, contentAlignment = Alignment.Center) {
            Ico(Icons.Ears, p.onPrimary, 26.dp)
        }
    }
}

/**
 * The wide floating button over the dialer (0.53.0): «Ответить с Тиргумом» while a call rings, «Перевести» during a call
 * without a translation. A tap does it; it can be dragged up and down.
 */
@Composable
fun OfferButton(state: AppState, offer: Offer, onPress: () -> Unit, onDrag: (Int) -> Unit) {
    TirgumTheme(state.textSize) {
        val p = LocalPalette.current
        val text = if (offer == Offer.ANSWER) tr(R.string.answer) else tr(R.string.translate)
        Row(Modifier.padding(8.dp).shadow(8.dp, RoundedCornerShape(32.dp)).clip(RoundedCornerShape(32.dp)).background(p.primary)
            .border(2.dp, p.onPrimary, RoundedCornerShape(32.dp))
            .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> onDrag(dy.toInt()) } }
            .clickable(role = Role.Button, onClickLabel = text, onClick = onPress)
            .semantics { contentDescription = if (offer == Offer.ANSWER) tr(R.string.answer_said) else tr(R.string.translate_said) }
            .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ico(Icons.Ears, p.onPrimary, 26.dp)
            T(text, 20.sp, p.onPrimary, FontWeight.Medium, 26.sp)
        }
    }
}

/** Set by the service: a chip on the panel presses its digit (the dialer is in front, so the key goes there). */
var pressFromOverlay: ((Char) -> Unit)? = null

// ---------------------------------------------------------------- one call from the history

@Composable
fun CallScreen(state: AppState, actions: AppActions, id: String, back: () -> Unit) {
    val p = LocalPalette.current
    @Suppress("UNUSED_VARIABLE") val version = state.historyVersion   // the lines of this call changed: show them
    val s = state.history.firstOrNull { it.id == id }
    if (s == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Header(tr(R.string.call_deleted), back = back)
        }
        return
    }
    val name = actions.nameOf(s) ?: if (s.kind == "call") tr(R.string.call) else tr(R.string.microphone)
    var menuOpen by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var confirmSound by remember { mutableStateOf(false) }
    val sound = state.sounds[id]
    val scroll = rememberScrollState()
    GlassScreen(top = {
        Header(name, "${day(s.startMs)}, ${time(s.startMs)} · ${tr(R.string.min_sec, s.seconds / 60, s.seconds % 60)}", back = back) {
            IconBtn(Icons.Share, tr(R.string.share_text)) { actions.shareCall(id) }
            Box {
                IconBtn(Icons.More, tr(R.string.more)) { menuOpen = true }
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(tr(R.string.save_txt), fontSize = 16.sp) }, onClick = { menuOpen = false; actions.exportCall(id, "txt") })
                    DropdownMenuItem(text = { Text(tr(R.string.save_srt), fontSize = 16.sp) }, onClick = { menuOpen = false; actions.exportCall(id, "srt") })
                    if (sound != null) DropdownMenuItem(text = { Text(tr(R.string.rec_delete), fontSize = 16.sp) }, onClick = { menuOpen = false; confirmSound = true })
                    DropdownMenuItem(text = { Text(tr(R.string.delete_call), fontSize = 16.sp) }, onClick = { menuOpen = false; confirm = true })
                }
            }
        }
    }) { bars ->
        val glass = LocalGlass.current
        SideEffect { glass?.moves = { scroll.value } }
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bars)) {
            if (sound != null) SoundCard(sound, { actions.soundFile(id) }, { actions.saveSound(id) }, { actions.shareSound(id) })
            TranscriptPanel(s)
            ImproveCard(state, actions, s)
            NoteLine(state, Modifier.padding(horizontal = 16.dp))
            s.speed?.takeIf { !it.isEmpty }?.let { sp ->
                T(tr(R.string.speed_line, sp.line()),
                    12.sp, p.muted, line = 17.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val events = (s.lines.map { it.at to it as Any } + s.presses.map { it.at to it as Any }).sortedBy { it.first }
                if (events.isEmpty()) T(tr(R.string.nothing_translated), 16.sp, p.muted)
                for ((_, e) in events) when (e) {
                    is History.Line -> HistoryCard(e, CallText.translation(s, e), null, state.showHebrew)
                    is History.Press -> Row(Modifier.fillMaxWidth().clip(CardShape).background(p.surface).border(1.dp, p.edge, CardShape).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DigitBadge(e.shown, 28.dp, 14f, p.primary, p.onPrimary)
                        T("${tr(R.string.you_pressed)} ${e.shown}${if (e.label.isNotEmpty()) ": ${e.label.replaceFirstChar { it.lowercase() }}" else ""} · ${clock(e.at)}",
                            14.sp, p.onSecondaryBox, line = 20.sp)
                    }
                }
            }
        }
    }
    if (confirmSound) AlertDialog(onDismissRequest = { confirmSound = false },
        title = { Text(tr(R.string.rec_delete_ask)) },
        text = { Text(tr(if (s.forSound) R.string.rec_delete_text_too else R.string.rec_delete_text)) },
        confirmButton = { TextButton({ confirmSound = false; actions.deleteSound(id) }) { Text(tr(R.string.delete)) } },
        dismissButton = { TextButton({ confirmSound = false }) { Text(tr(R.string.keep)) } })
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.delete_ask)) },
        text = { Text(tr(if (sound != null) R.string.delete_text_sound else R.string.delete_text)) },
        confirmButton = { TextButton({ confirm = false; actions.deleteCall(id); back() }) { Text(tr(R.string.delete)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr(R.string.keep)) } })
}

/** «Улучшить»: the talk translated once more by the model of «Точный»; the time it takes, how far it is, why it stopped. */
@Composable
private fun ImproveCard(state: AppState, actions: AppActions, s: History.Session) {
    val p = LocalPalette.current
    if (!state.exactOffered || !state.exactRam) return
    val all = Improve.lines(s).size
    if (all == 0) return
    val left = Improve.left(s).size
    val now = state.improving
    BoxCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        when {
            now?.running == true && now.id == s.id -> {
                T(tr(R.string.improve_going, now.done, now.total), 15.sp, p.text, FontWeight.Medium, line = 20.sp)
                T(tr(R.string.improve_going_hint, Improve.minutes(now.total - now.done)), 14.sp, p.muted, line = 20.sp)
                Btn(tr(R.string.improve_stop), Modifier.fillMaxWidth(), minHeight = 48.dp, size = 15.sp, container = p.secondaryBox, content = p.onSecondaryBox) { actions.stopImprove() }
            }
            left == 0 -> T(tr(R.string.improve_done), 15.sp, p.text, FontWeight.Medium, line = 20.sp)
            !state.exactReady -> {
                T(tr(R.string.improve_need), 14.sp, p.muted, line = 20.sp)
                Btn(tr(R.string.packs_title), Modifier.fillMaxWidth(), minHeight = 48.dp, size = 15.sp, container = p.secondaryBox, content = p.onSecondaryBox) { state.route = "packs" }
            }
            now?.running == true -> T(tr(R.string.improve_other), 14.sp, p.muted, line = 20.sp)
            state.session != null -> T(tr(R.string.improve_later), 14.sp, p.muted, line = 20.sp)
            else -> {
                now?.takeIf { it.id == s.id }?.stop?.let { why ->
                    T(tr(when (why) {
                        app.tirgumlive.ImproveStop.USER -> R.string.improve_stopped
                        app.tirgumlive.ImproveStop.HEAT -> R.string.improve_heat
                        app.tirgumlive.ImproveStop.MEMORY -> R.string.improve_memory
                        else -> R.string.improve_failed
                    }), 14.sp, p.text, line = 20.sp)
                }
                Btn(if (left < all) tr(R.string.improve_go_on, left) else tr(R.string.improve), Modifier.fillMaxWidth(), minHeight = 52.dp, size = 16.sp) { actions.improve(s.id) }
                T(tr(R.string.improve_hint, Improve.minutes(left)), 14.sp, p.muted, line = 20.sp)
            }
        }
    }
}

/** What the call's text is: its language, transcript and translation. */
@Composable
private fun TranscriptPanel(s: History.Session) {
    val p = LocalPalette.current
    val (lang, transcript, translation) = CallText.labels(s)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(CardShape).background(p.surface).border(1.dp, p.edge, CardShape).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (label in listOf(lang, transcript, translation)) T(label, 15.sp, p.text, line = 20.sp)
    }
}

@Composable
private fun HistoryCard(l: History.Line, translation: String, draft: String?, showHebrew: Boolean) {
    val p = LocalPalette.current
    val scale = LocalTextScale.current
    val me = l.side == "me"
    BoxCard(color = if (me) p.secondaryBox else p.surface) {
        Caps("${sideLabel(l.side)} · ${clock(l.at)}", if (me) p.onSecondaryBox else p.muted)
        if (l.lang != "he") Caps(langLabel(l.lang), if (me) p.onSecondaryBox else p.muted)
        val main = if (me) p.onSecondaryBox else p.text
        val second = if (me) p.onSecondaryBox else p.muted
        val original = l.original
        if (translation.isNotBlank()) {
            T(translation, (18 * scale).sp, main, line = (26 * scale).sp)
            if (l.doubt) T(tr(R.string.card_doubt), 13.sp, main, FontWeight.Bold)
            draft?.let { T("1B: $it", (14 * scale).sp, second, line = (20 * scale).sp) }
            if (original.isNotBlank() && (l.lang != "he" || showHebrew)) {
                if (l.lang == "he") Text(original, Modifier.fillMaxWidth(), color = second, fontSize = (15 * scale).sp, lineHeight = (22 * scale).sp, style = HebrewStyle)
                else T(original, (15 * scale).sp, second, line = (22 * scale).sp)
            }
        } else if (original.isNotBlank()) {
            if (l.lang == "he") Text(original, Modifier.fillMaxWidth(), color = main, fontSize = (18 * scale).sp, lineHeight = (26 * scale).sp, style = HebrewStyle)
            else T(original, (18 * scale).sp, main, line = (26 * scale).sp)
        }
    }
}

