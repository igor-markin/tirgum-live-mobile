package app.tirgumlive.ui

import app.tirgumlive.R
import app.tirgumlive.tr
import app.tirgumlive.trn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import app.tirgumlive.MacLink
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- one card

private fun clock(seconds: Double): String {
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
        cornerRadius = CornerRadius(16.dp.toPx()))
}

/** «по-русски», «по-английски»: the language of a card that is not Hebrew. */
fun langLabel(lang: String) = when (lang) {
    "ru" -> tr(R.string.in_russian)
    "en" -> tr(R.string.in_english)
    else -> tr(R.string.in_hebrew)
}

/** How a card is drawn: FULL outside a call; on a call the LAST phrase big and the EARLIER ones small. */
enum class CardLook { FULL, LAST, EARLIER }

@Composable
fun LiveCard(card: CardUi, partial: String?, showHebrew: Boolean, now: Boolean, onLanguage: ((String) -> Unit)? = null, other: String? = null,
             look: CardLook = CardLook.FULL) {
    val p = LocalPalette.current
    val scale = LocalTextScale.current
    val open = card.open
    var choosing by remember(card.id) { mutableStateOf(false) }
    // a call: an earlier phrase is small, its Hebrew after a tap; the last one is big, with its Hebrew
    var hebrewShown by remember(card.id) { mutableStateOf(false) }
    val small = look == CardLook.EARLIER
    val tapForHebrew = small && card.lang == "he" && card.hebrew.isNotEmpty() && onLanguage == null
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (open) p.bg else p.surface)
        .then(if (open) Modifier.dashed(p.outline) else Modifier)
        .then(if (onLanguage != null) Modifier.clickable(onClickLabel = tr(R.string.pick_language)) { choosing = !choosing } else Modifier)
        .then(if (tapForHebrew) Modifier.clickable(onClickLabel = if (hebrewShown) tr(R.string.hebrew_hide) else tr(R.string.hebrew_show)) { hebrewShown = !hebrewShown } else Modifier)
        .padding(horizontal = 16.dp, vertical = if (small) 10.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (small) 4.dp else 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val tag = if (card.lang != "he") " · ${langLabel(card.lang)}" else ""
            Caps("${sideLabel(card.side, other)} · ${if (now) tr(R.string.now) else clock(card.at)}$tag", modifier = Modifier.weight(1f))
            if (card.final && look != CardLook.FULL) {
                // a call names only the draft: one word fewer to read
            } else if (card.final) {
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
        val (size, line) = when {
            look == CardLook.LAST && !draft -> 28 to 36
            look == CardLook.FULL -> 20 to 28
            else -> 17 to 24
        }
        if (ru.isNotEmpty()) T(ru, (size * scale).sp, if (draft || open) p.text.copy(alpha = .5f) else p.text,
            if (look == CardLook.LAST && !draft) FontWeight.Medium else FontWeight.Normal, line = (line * scale).sp)
        if (card.lang == "en") {
            // the English as heard, under its translation
            T(card.speech.joinToString(" ") { it.text }, (15 * scale).sp, p.muted, line = (22 * scale).sp)
        }
        // the Hebrew while its translation is not there yet, even with «показывать иврит» off
        val hebrewNow = when (look) { CardLook.FULL -> showHebrew; CardLook.LAST -> true; CardLook.EARLIER -> hebrewShown }
        if (card.lang == "he" && (hebrewNow || waiting) && card.hebrew.isNotEmpty()) {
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
                        .background(if (current) p.primaryBox else p.bg).border(1.dp, p.outlineSoft, RoundedCornerShape(10.dp))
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
    val list = rememberLazyListState()
    val cards = state.cards
    // a call that just ended keeps its screen: its name, its cards and «💾 📤 ✅»
    val ended = s == null && state.lastCall != null
    val call = s?.kind == "call" || ended
    val other = (s?.title ?: state.lastTitle).takeIf { call && it.isNotEmpty() && it != tr(R.string.call) }
    // the text scrolled by itself and could not be read back during a call. Scrolling up by hand stops
    // following the last phrase; «↓ К последней фразе», or scrolling down to the end, follows it again.
    var follow by remember { mutableStateOf(true) }
    val byHand = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) follow = false
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }.collect { (moving, more) -> if (!moving && !more) follow = true }
    }
    val last = cards.size - 1 + if (s != null && MacLink.partial.isNotBlank()) 1 else 0
    val scope = rememberCoroutineScope()
    LaunchedEffect(follow, cards.size, cards.lastOrNull()?.russian, MacLink.partial.isBlank(), MacLink.partialRu.isBlank()) {
        if (follow && last >= 0) list.animateScrollToItem(last)
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val title = s?.title ?: if (ended) state.lastTitle else tr(R.string.translation)
        val subtitle = when {
            ended -> null
            s == null -> tr(R.string.ended)
            state.recording -> tr(R.string.rec_now)
            else -> null
        }
        Header(if (call) "$title · ${duration(state.elapsed)}" else title, subtitle, back = back, maxLines = if (call) 1 else 2) {
            IconBtn(Icons.Gear, tr(R.string.settings)) { go("settings") }
        }
        val live = s?.kind == "call"
        // a call in progress: the Mac, the other side and the menu in one row of signs and words
        if (live) CallStatusRow(state, actions) { go("menu") }
        if (call && !live) Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            T(if (ended) tr(R.string.call_ended) else tr(R.string.transcript_word), 12.sp, p.muted)
        }
        // on a call the Mac's plate is there only when something is wrong: big, a sign and words
        if (live && (MacLink.conn == MacLink.Conn.OFFLINE || MacLink.conn == MacLink.Conn.BUSY))
            MacStatus(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().nestedScroll(byHand), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom)) {
            if (cards.isEmpty() && MacLink.partial.isBlank()) item {
                T(when {
                    s == null && !ended -> tr(R.string.nothing_heard)
                    s != null && MacLink.conn != MacLink.Conn.ONLINE -> if (!state.macMode || MacLink.phoneSession) tr(R.string.soon_models) else "Перевод появится, когда Мак будет на связи."
                    else -> tr(R.string.soon_other)
                }, 16.sp, p.muted, line = 24.sp, modifier = Modifier.padding(vertical = 24.dp))
            }
            val drafting = s != null && MacLink.partial.isNotBlank()
            val lastPhrase = cards.indexOfLast { it.notice.isEmpty() }
            itemsIndexed(cards, key = { _, e -> "c${e.id}" }) { i, e ->
                if (e.notice.isNotEmpty()) { NoticeCard(e); return@itemsIndexed }
                val look = when {
                    i == lastPhrase && !drafting -> CardLook.LAST
                    else -> CardLook.EARLIER
                }
                LiveCard(e, null, state.showHebrew, now = false, other = other, look = look)
            }
            // the Hebrew the Mac hears now, before its phrase is translated
            if (s != null && MacLink.partial.isNotBlank()) item(key = "partial") {
                CallDraft()
            }
        }
        // an arrow and words, not a colour alone
        if (!follow && last >= 0) Btn(tr(R.string.to_last), Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).shadow(6.dp, RoundedCornerShape(24.dp)),
            icon = Icons.Down, shape = RoundedCornerShape(24.dp), minHeight = 48.dp, size = 15.sp) {
            follow = true; scope.launch { list.animateScrollToItem(last) }
        }
        }
        when {
            ended -> AfterCall(state, actions, back)
            s?.kind == "call" -> CallControls(state, actions)
            else -> Column(Modifier.fillMaxWidth().background(p.bar).navigationBarsPadding().padding(16.dp)) {
                Btn(tr(R.string.done), Modifier.fillMaxWidth()) { back() }
            }
        }
    }
}

/**
 * The call's buttons: my microphone 🎙️ (on, framed with ✓; off: 🔇; a long press says what it does), «🔢 Клавиши» (the
 * app's own keypad: the tones go straight into the call, no jump to the dialer) and «📞 Завершить» (ends the call
 * here). Each is a sign and a word, never a colour alone.
 */
@Composable
fun CallControls(state: AppState, actions: AppActions) {
    val p = LocalPalette.current
    state.tick   // drawn again after a tap
    var tip by remember { mutableStateOf<String?>(null) }
    var keypad by remember { mutableStateOf(false) }
    LaunchedEffect(tip) { if (tip != null) { kotlinx.coroutines.delay(1800); tip = null } }
    Column(Modifier.fillMaxWidth().background(p.bar).navigationBarsPadding().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tip?.let { t ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                T(t, 14.sp, p.bg, FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(p.text)
                    .padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        state.note?.let { T(it, 14.sp, p.text, line = 20.sp) }
        if (keypad) Keypad { actions.press(it, fromApp = true) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val off = state.micOff
            Box(Modifier.width(76.dp).height(64.dp).clip(RoundedCornerShape(22.dp)).border(1.5.dp, p.outline, RoundedCornerShape(22.dp))) {
                Cell(if (off) "🔇" else "🎙️", !off, if (off) tr(R.string.mic_turn_on) else tr(R.string.mic_turn_off), { tip = it }, role = Role.Switch,
                    said = if (off) tr(R.string.mic_is_off) else tr(R.string.mic_is_on)) { actions.micToggle() }
            }
            Row(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(22.dp)).background(if (keypad) p.primaryBox else p.secondaryBox)
                .then(if (keypad) Modifier.border(2.dp, p.primary, RoundedCornerShape(22.dp)) else Modifier)
                .clickable(role = Role.Switch, onClickLabel = if (keypad) tr(R.string.keys_hide) else tr(R.string.keys_show)) { keypad = !keypad },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                T(if (keypad) "✕" else "🔢", 20.sp, if (keypad) p.onPrimaryBox else p.onSecondaryBox)
                T(if (keypad) tr(R.string.hide) else tr(R.string.keys), 16.sp, if (keypad) p.onPrimaryBox else p.onSecondaryBox, FontWeight.SemiBold, maxLines = 1)
            }
            Row(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(22.dp)).background(END_CALL)
                .clickable(role = Role.Button, onClickLabel = tr(R.string.hang_up_long)) { actions.hangUp() },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                T("📞", 20.sp)
                T(tr(R.string.hang_up), 16.sp, Color.White, FontWeight.SemiBold, maxLines = 1)
            }
        }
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun androidx.compose.foundation.layout.BoxScope.Cell(emoji: String, on: Boolean, hint: String, showTip: (String) -> Unit,
                                                            role: Role = Role.RadioButton, said: String? = null, onClick: () -> Unit) =
    CellBox(Modifier.fillMaxSize(), emoji, on, hint, showTip, role, said, onClick)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CellBox(modifier: Modifier, emoji: String, on: Boolean, hint: String, showTip: (String) -> Unit, role: Role, said: String?,
                    onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(modifier.fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(if (on) p.primaryBox else Color.Transparent)
        .then(if (on) Modifier.border(2.5.dp, p.primary, RoundedCornerShape(16.dp)) else Modifier)
        .combinedClickable(role = role, onClickLabel = hint, onLongClick = { showTip(hint) }, onClick = onClick)
        .semantics { contentDescription = (said ?: hint) + if (on && said == null) ", " + tr(R.string.chosen) else "" },
        contentAlignment = Alignment.Center) {
        T(emoji, 26.sp, modifier = Modifier.alpha(if (on) 1f else .45f))
        if (on) T("✓", 12.sp, p.onPrimaryBox, FontWeight.ExtraBold, modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 6.dp))
    }
}

/** After a call with nothing heard: one «✅ Готово»; a call with words opens its transcript by itself. */
@Composable
private fun AfterCall(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    state.lastCall ?: return
    Column(Modifier.fillMaxWidth().background(p.bar).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        state.note?.let { T(it, 13.sp, p.muted, line = 18.sp) }
        Wide("✅", tr(R.string.done), Modifier.fillMaxWidth(), p.primaryBox, p.onPrimaryBox, framed = true) { state.lastCall = null; back() }
    }
}

@Composable
private fun Wide(icon: String, label: String, modifier: Modifier, bg: Color, fg: Color, framed: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(modifier.height(60.dp).clip(RoundedCornerShape(30.dp)).background(bg)
        .then(if (framed) Modifier.border(2.dp, p.primary, RoundedCornerShape(30.dp)) else Modifier)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        T(icon, 18.sp)
        T(label, 14.5.sp, fg, FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * The call's state in one row: the Mac «✓ Мак 14 мс», the other
 * side «👩 Женщина ▾» (a tap chooses) and «🔢 Меню 5» (a tap opens it). Each is a sign and a word, never a colour alone.
 */
@Composable
private fun CallStatusRow(state: AppState, actions: AppActions, openMenu: () -> Unit) {
    val p = LocalPalette.current
    val s = state.session
    // one row, whatever the count: equal cells, the sign above its word
    // the phone's largest font would break the words of five cells: the row grows to 1.15 at most
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.15f))) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val cell = Modifier.weight(1f).fillMaxHeight()
        val (sign, word) = if (!state.macMode || MacLink.phoneSession) when (MacLink.conn) {
            MacLink.Conn.ONLINE -> "📱" to tr(R.string.phone)
            MacLink.Conn.CONNECTING -> "…" to tr(R.string.loading)
            else -> "✕" to tr(R.string.not_running)
        } else when (MacLink.conn) {
            MacLink.Conn.ONLINE -> "✓" to ("Мак" + (MacLink.rttMs?.let { " $it мс" } ?: ""))
            MacLink.Conn.CONNECTING -> "…" to "Мак: подключаюсь"
            MacLink.Conn.BUSY -> "⛔" to "Мак занят"
            MacLink.Conn.OFFLINE -> "✕" to "Мак недоступен"
            MacLink.Conn.OFF -> "○" to "Мак выкл."
        }
        Chip(sign, word, modifier = cell)
        var choosing by remember { mutableStateOf(false) }
        val genders = listOf(Triple("", "❔", tr(R.string.auto)), Triple("f", "👩", tr(R.string.woman)), Triple("m", "👨", tr(R.string.man)))
        val now = genders.firstOrNull { it.first == MacLink.otherGender } ?: genders[0]
        // on auto (the default since 16.12) the sign shows whom the Mac hears, and the word says it is a guess
        val heard = MacLink.heardGender.takeIf { MacLink.otherGender.isEmpty() }
        val gSign = when (heard) { "f" -> "👩"; "m" -> "👨"; else -> now.second }
        val gWord = when (heard) { "f" -> tr(R.string.auto_f); "m" -> tr(R.string.auto_m); else -> now.third }
        val said = when (heard) { "f" -> tr(R.string.auto_f_said); "m" -> tr(R.string.auto_m_said); else -> now.third.lowercase() }
        Box(cell) {
            Chip(gSign + "▾", gWord, said = tr(R.string.other_said, said), modifier = Modifier.fillMaxSize()) { choosing = true }
            DropdownMenu(choosing, { choosing = false }) {
                for ((value, sign2, word2) in genders) {
                    val on = value == MacLink.otherGender
                    DropdownMenuItem(text = { T((if (on) "✓ " else "    ") + sign2 + " " + word2, 17.sp, p.text, if (on) FontWeight.Bold else FontWeight.Normal) },
                        modifier = Modifier.semantics {
                            contentDescription = tr(R.string.other_side) + ": " + (if (value.isEmpty()) tr(R.string.auto_by_speech) else word2.lowercase()) + if (on) ", " + tr(R.string.chosen) else ""
                        },
                        onClick = { choosing = false; actions.setOtherGender(value) })
                }
            }
        }
        // the Russian voice: a tap turns it on or off; the sign and the word say which
        Chip(if (state.speakRu) "🔊" else "🔈", if (state.speakRu) tr(R.string.voice) else tr(R.string.voice_off),
            said = if (state.speakRu) tr(R.string.voice_is_on) else tr(R.string.voice_is_off), modifier = cell) {
            actions.setPref("speak_ru", (!state.speakRu).toString())
        }
        if (state.menu.isNotEmpty()) Chip("🔢", tr(R.string.menu_n, state.menu.size), said = trn(R.plurals.menu_said, state.menu.size), modifier = cell, onClick = openMenu)
    }
    }
}

/** One sign above its word in a frame; with [onClick] a button. */
@Composable
private fun Chip(sign: String, word: String, said: String? = null, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val fg = if (onClick != null) p.onSecondaryBox else p.text
    Column(modifier.heightIn(min = 48.dp).clip(shape)
        .background(if (onClick != null) p.secondaryBox else Color.Transparent).border(1.dp, p.outlineSoft, shape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .semantics(mergeDescendants = true) { if (said != null) contentDescription = said }
        .padding(horizontal = 2.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
        T(sign, 15.sp, fg, FontWeight.Bold, maxLines = 1)
        T(word, 12.sp, fg, FontWeight.Medium, line = 14.sp, align = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
    }
}

/** The phrase being said on a call: its draft Russian at the phrases' size, half as bright, «✎ черновик» in words,
 *  the Hebrew small under it. */
@Composable
private fun CallDraft() {
    val p = LocalPalette.current
    val scale = LocalTextScale.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bg).dashed(p.outline).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Ico(Icons.Pencil, p.muted, 14.dp); Spacer(Modifier.width(4.dp))
            T(tr(R.string.draft_text), 12.sp, p.muted, FontWeight.Medium, spacing = .4.sp)
        }
        T(MacLink.partialRu.ifBlank { "…" }, (17 * scale).sp, p.text.copy(alpha = .5f), line = (24 * scale).sp)
        Text(MacLink.partial + " …", Modifier.fillMaxWidth(), color = p.muted, fontSize = (15 * scale).sp, lineHeight = (22 * scale).sp, style = HebrewStyle)
    }
}

// ---------------------------------------------------------------- the menu, as a list

@Composable
fun MenuScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.scrim)) {
        Box(Modifier.weight(1f).fillMaxWidth().clickable(onClickLabel = tr(R.string.close), onClick = back))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(p.surface)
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
                    FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (m.now) p.primaryBox else p.bg)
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
 * The wide floating button over the dialer (0.53.0): «Ответить с Тиргум» while a call rings, «Перевести» during a call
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
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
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
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            if (sound != null) SoundCard(sound, { actions.soundFile(id) }, { actions.saveSound(id) }, { actions.shareSound(id) })
            TranscriptPanel(s)
            state.note?.let { T(it, 14.sp, p.muted, line = 20.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
            s.speed?.takeIf { !it.isEmpty }?.let { sp ->
                T(tr(R.string.speed_line, sp.line()),
                    12.sp, p.muted, line = 17.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val events = (s.lines.map { it.at to it as Any } + s.presses.map { it.at to it as Any }).sortedBy { it.first }
                if (events.isEmpty()) T(tr(R.string.nothing_translated), 16.sp, p.muted)
                for ((_, e) in events) when (e) {
                    is History.Line -> HistoryCard(e, CallText.translation(s, e), null, state.showHebrew)
                    is History.Press -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.secondaryBox).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DigitBadge(e.digit, 28.dp, 14f, p.primary, p.onPrimary)
                        T("${tr(R.string.you_pressed)} ${e.digit}${if (e.label.isNotEmpty()) ": ${e.label.replaceFirstChar { it.lowercase() }}" else ""} · ${clock(e.at)}",
                            14.sp, p.onSecondaryBox, line = 20.sp)
                    }
                }
            }
        }
    }
    if (confirmSound) AlertDialog(onDismissRequest = { confirmSound = false },
        title = { Text(tr(R.string.rec_delete_ask)) },
        text = { Text(tr(R.string.rec_delete_text)) },
        confirmButton = { TextButton({ confirmSound = false; actions.deleteSound(id) }) { Text(tr(R.string.delete)) } },
        dismissButton = { TextButton({ confirmSound = false }) { Text(tr(R.string.keep)) } })
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.delete_ask)) },
        text = { Text(tr(if (sound != null) R.string.delete_text_sound else R.string.delete_text)) },
        confirmButton = { TextButton({ confirm = false; actions.deleteCall(id); back() }) { Text(tr(R.string.delete)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr(R.string.keep)) } })
}

/** What the call's text is: its language, transcript and translation. */
@Composable
private fun TranscriptPanel(s: History.Session) {
    val p = LocalPalette.current
    val (lang, transcript, translation) = CallText.labels(s)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface).padding(14.dp),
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

