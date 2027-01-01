package app.tirgumlive.ui

import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.BuildConfig
import app.tirgumlive.Listen
import app.tirgumlive.MacLink
import app.tirgumlive.MicCheck
import app.tirgumlive.Parts
import app.tirgumlive.R
import app.tirgumlive.SpeakerCallService
import app.tirgumlive.Trace
import app.tirgumlive.live.Doubt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The first page and the live translation of what is said nearby, in one («Карточки»): one line about
 * what the app does now, a card for each phrase, and three buttons. A phone call has its own screen ([LiveScreen]).
 */
@Composable
fun CardsScreen(state: AppState, actions: AppActions, go: (String) -> Unit) {
    val p = LocalPalette.current
    val s = state.session?.takeIf { it.kind != "call" }
    GlassScreen(top = {
        Column(Modifier.fillMaxWidth().glassBar(BarShape).padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.place == "phone" && state.exactOffered) ModeSwitch(state, actions) { go("packs") }
            StatusLine(state)
        }
        if (state.session?.kind == "call") Btn(stringResource(R.string.cards_call_open), Modifier.fillMaxWidth().padding(top = 8.dp),
            icon = Icons.Ears, minHeight = 52.dp) { go("live") }
        else if (state.callSoundLost) NoCallSound(Modifier.padding(top = 8.dp), go)
        else if (Parts.micCalls && state.session == null) SpeakerCallNotice(state, actions, go, Modifier.padding(top = 8.dp))
    }, bottom = {
        NoteBar(state, Modifier.padding(bottom = 8.dp))
        Buttons(state, actions, s, go)
    }) { bars ->
        // a call's phrases are on the call's own screen
        if (state.session?.kind != "call" && (state.cards.isNotEmpty() || MacLink.partial.isNotBlank()) && state.lastCall == null) Phrases(state, live = s != null, bars = bars)
        else Box(Modifier.padding(bars)) { Empty(state, go) }
    }
}

/** ⚠ The call sound is off: calls are not translated, and one button leads to the step that is missing ([CallGuideScreen]). */
@Composable
fun NoCallSound(modifier: Modifier = Modifier, go: (String) -> Unit) = Notice(stringResource(R.string.no_call_sound),
    modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
    Btn(stringResource(R.string.no_call_sound_fix), Modifier.fillMaxWidth(), minHeight = 48.dp) { go("pair") }
}

/** The speakerphone trial: is its accessibility service on, and the two pages of the phone's settings that turn it on; then which microphone listens, each press the next one. */
@Composable
fun SpeakerCallNotice(state: AppState, actions: AppActions, go: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    fun open(page: Intent) { runCatching { context.startActivity(page) }.onFailure { Trace.error("speaker_settings", it) } }
    LaunchedEffect(Unit) { state.backMic = MicCheck.back(context.getSystemService(AudioManager::class.java)) != null }
    if (SpeakerCallService.on) Notice(stringResource(R.string.speaker_ready), modifier, done = true) {
        Btn(stringResource(R.string.speaker_modes), Modifier.fillMaxWidth(), minHeight = 48.dp) { go("modes") }
        val choices = Listen.offered.filter { it != Listen.BACK || state.backMic }
        Btn(stringResource(R.string.speaker_mic, "${state.listen.sign} ${state.listen.title}"), Modifier.fillMaxWidth(), minHeight = 48.dp) {
            actions.setPref("listen", choices[(choices.indexOf(state.listen) + 1) % choices.size].key)
        }
    }
    else Notice(stringResource(R.string.speaker_need), modifier) {
        Btn(stringResource(R.string.speaker_open), Modifier.fillMaxWidth(), minHeight = 48.dp) { openAccessibility(context) }
        Btn(stringResource(R.string.speaker_app_info), Modifier.fillMaxWidth(), minHeight = 48.dp) {
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
    }
}

/** The phone's page where the trial's service is turned on. */
fun openAccessibility(context: android.content.Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }.onFailure { Trace.error("speaker_settings", it) }
}

/** «● Слушаю · на телефоне · без интернета»: a sign and words, read as one line. */
@Composable
private fun StatusLine(state: AppState) {
    val p = LocalPalette.current
    val s = state.session
    val loading = s != null && MacLink.conn == MacLink.Conn.CONNECTING
    val broken = s != null && (MacLink.conn == MacLink.Conn.OFFLINE || MacLink.conn == MacLink.Conn.BUSY)
    val now = stringResource(when {
        s == null -> R.string.status_off
        broken -> R.string.status_broken
        s.paused -> R.string.status_paused
        loading -> R.string.status_loading
        s.kind == "call" -> R.string.status_call
        else -> R.string.status_listening
    })
    val where = stringResource(if (state.place == "phone") R.string.status_phone else R.string.status_mac)
    // nothing is recorded during a pause
    val rec = if (state.recording && s?.paused != true) " · " + stringResource(R.string.rec_now) else ""
    T("$now · $where$rec", 14.sp, p.text, FontWeight.Medium, line = 20.sp)
    if (broken && MacLink.detail.isNotBlank()) T(MacLink.detail, 13.sp, p.muted, line = 18.sp)
    // which microphone Android really gave
    if (Parts.micCalls) MacLink.input?.let { T(it, 13.sp, p.muted, line = 18.sp) }
    val trouble = MacLink.trouble
    if (trouble != null) Notice(stringResource(trouble.text).removePrefix("⚠ "), Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
    else if (MacLink.far && s?.kind == "mic" && !s.paused) Notice(stringResource(R.string.mic_far), Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
        onClose = MacLink::hideFar)
}

@Composable
private fun Empty(state: AppState, go: (String) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val needPack = state.place == "phone" && !state.phoneReady
        T(stringResource(when {
            needPack -> R.string.cards_need_pack
            state.session?.paused == true -> R.string.cards_paused
            state.session != null -> R.string.cards_waiting
            else -> R.string.cards_empty
        }), 18.sp, p.muted, line = 26.sp, align = androidx.compose.ui.text.style.TextAlign.Center)
        state.download?.let { T(downloadLine(it), 14.sp, p.text, line = 20.sp) }
        if (needPack) Btn(stringResource(R.string.packs_open), icon = Icons.Download, minHeight = 52.dp) { go("packs") }
    }
}

/** The phrases of the first page and of a call: calm cards ([CalmList]) and, while [live], the open one below them. [clock]: each says when it was said. [bars]: what the bars over the list take. */
@Composable
fun Phrases(state: AppState, live: Boolean, clock: Boolean = false, other: String? = null, bars: PaddingValues = PaddingValues()) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // scrolling back by hand stops following the last phrase; the button, or the end of the list, follows it again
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
        // the list begins at its bottom
        snapshotFlow { list.isScrollInProgress to list.canScrollBackward }.collect { (moving, more) -> if (!moving && !more) follow = true }
    }
    val listening = live && state.session?.paused != true
    val phrases = state.cards.filter { it.notice.isEmpty() }
    // the open phrase's text stays a moment after it ends, until its card takes the place
    val said = remember { mutableStateOf("" to "") }
    val heard = MacLink.partial to MacLink.partialRu
    val lastPhrase = phrases.lastOrNull()?.id
    LaunchedEffect(heard, lastPhrase) {
        if (heard.first.isBlank() && said.value.first.isNotBlank()) delay(HOLD_MS)
        said.value = heard
    }
    val keys = remember { CalmKeys() }
    val before = keys.open
    val taken = keys.take(phrases.map { it.id }, listening)
    val open = if (heard.first.isNotBlank()) heard else if (keys.open == before) said.value else "" to ""
    val byId = phrases.indices.associate { phrases[it].id to taken[it] }
    val items = state.cards.map { card ->
        if (card.notice.isNotEmpty()) CalmItem("n${card.id}", bright = false) { NoticeCard(card) }
        // Russian or English speech from the Mac: its own card, with its language
        else if (card.lang != "he" || card.speech.isNotEmpty()) CalmItem(byId.getValue(card.id), bright = card.final) { LiveCard(card, null, state.showHebrew, now = false, other = other) }
        else CalmItem(byId.getValue(card.id), bright = card.final) { lit ->
            var hebrew by remember { mutableStateOf(false) }
            val shown = state.showHebrew || hebrew || card.russian.isBlank()
            val tap = if (state.showHebrew) Modifier else Modifier.clip(CardShape)
                .clickable(onClickLabel = stringResource(if (hebrew) R.string.hebrew_hide else R.string.hebrew_show)) { hebrew = !hebrew }
            Box(tap) {
                PhraseCard(if (shown) card.hebrew.joinToString(" ") else "", card.russian, card.final, lit, doubt = card.doubt, at = card.at.takeIf { clock })
            }
        }
    } + if (live) listOf(CalmItem(keys.open, bright = false, open = true, shown = listening) { lit ->
        PhraseCard(if (open.first.isBlank()) " " else open.first + " …", open.second, final = false, lit, open = true)
    }) else emptyList()
    Box(Modifier.fillMaxSize()) {
        CalmList(list, items, follow, Modifier.nestedScroll(byHand), bars)
        if (!follow && items.isNotEmpty()) Btn(stringResource(R.string.to_last), Modifier.align(Alignment.BottomCenter).padding(bottom = bars.calculateBottomPadding() + 8.dp).shadow(6.dp, RoundedCornerShape(24.dp)),
            icon = Icons.Down, shape = RoundedCornerShape(24.dp), minHeight = 48.dp, size = 15.sp) {
            follow = true; scope.launch { list.animateScrollToItem(0) }
        }
    }
}

/** How long the open card keeps the text of a phrase that ended and has no card yet. */
private const val HOLD_MS = 600L

/** What the app did by itself, among the phrases; read aloud by TalkBack when it comes. */
@Composable
fun NoticeCard(card: CardUi) = Notice(card.notice, Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite })

/**
 * One phrase: the Hebrew small on top, the Russian large; a draft is grey, in italics, dashed and says so, a done one says so too.
 * [doubt]: «? не точно» instead of «готово», and the doubtful Hebrew words underlined with a «?» each. [at]: seconds from the start.
 * [lit]: 1 the bright card (lighter, framed), 0 the others. [open]: the card being said, always of one size ([FitText]): three lines are what most
 * phrases need (measured on 260 menu phrases and 1546 of a talk: 58–71 letters on average).
 */
@Composable
fun PhraseCard(hebrew: String, russian: String, final: Boolean, lit: State<Float>, open: Boolean = false, doubt: Doubt = Doubt.NONE, at: Double? = null) {
    val p = LocalPalette.current
    val scale = LocalTextScale.current
    // with a very large font three lines would push the finished phrase off the screen
    val roomy = scale * LocalDensity.current.fontScale < 1.5f
    val done by animateFloatAsState(if (final) 1f else 0f, tween(450), label = "done")
    val text = lerp(p.muted, p.text, done)
    Column(Modifier.fillMaxWidth().drawBehind {
        val round = CornerRadius(24.dp.toPx())
        drawRoundRect(lerp(p.surface, p.surfaceHigh, lit.value), alpha = done, cornerRadius = round)
        val line = 2.dp.toPx()
        val inside = Size(size.width - line, size.height - line)
        if (done < 1f) drawRoundRect(p.outline, Offset(line / 2, line / 2), inside, round, alpha = 1f - done,
            style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        // the edge of a finished card, until the bright card's frame takes its place
        val thin = 1.dp.toPx()
        drawRoundRect(p.edge, Offset(thin / 2, thin / 2), Size(size.width - thin, size.height - thin), round, alpha = done * (1f - lit.value), style = Stroke(thin))
        if (lit.value > 0f) drawRoundRect(p.primary, Offset(line / 2, line / 2), inside, round, alpha = lit.value, style = Stroke(line))
    }.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (open) {
            // the place for what is being said never changes: its words do not move the cards above
            FitText(hebrew, 2, (23 * scale).sp, p.muted, HebrewStyle)
            FitText(russian.ifBlank { "…" }, if (roomy) 3 else 2, (31 * scale).sp, text, LocalTextStyle.current.copy(fontStyle = FontStyle.Italic, letterSpacing = tight(23.sp)))
        } else if (hebrew.isNotEmpty()) Text(marked(hebrew, doubt), Modifier.fillMaxWidth(), color = p.muted, fontSize = (16 * scale).sp, lineHeight = (23 * scale).sp, style = HebrewStyle)
        // the draft's words change as they come; the finished text fades in over them
        val draft = remember { mutableStateOf(russian) }
        if (!final) draft.value = russian
        if (!open) Crossfade(if (final) russian else null, animationSpec = tween(450), label = "text") { ready ->
            Text((ready ?: draft.value).ifBlank { "…" }, color = text, fontSize = (23 * scale).sp, lineHeight = (31 * scale).sp, letterSpacing = tight(23.sp),
                fontStyle = if (ready != null) FontStyle.Normal else FontStyle.Italic, fontWeight = if (ready != null) FontWeight.Medium else FontWeight.Normal)
        }
        val unsure = final && doubt.phrase
        T(stringResource(if (unsure) R.string.card_doubt else if (final) R.string.card_done else R.string.card_draft) + at?.let { " · " + clock(it) }.orEmpty(),
            13.sp, if (unsure) p.text else p.muted, if (unsure) FontWeight.Bold else FontWeight.Medium, digits = true)
    }
}

/** The Hebrew with its doubtful words underlined, a «?» after each. */
private fun marked(hebrew: String, doubt: Doubt) = buildAnnotatedString {
    if (doubt.words.isEmpty()) append(hebrew)
    else hebrew.split(' ').forEachIndexed { i, w ->
        if (i > 0) append(' ')
        if (i in doubt.words) {
            withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(w) }
            append("(?)")
        } else append(w)
    }
}

/** The settings, the big button, the report. A paused session has «Закончить» beside «Продолжить». */
@Composable
private fun Buttons(state: AppState, actions: AppActions, s: SessionUi?, go: (String) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().glassBar(KeysShape).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Sign(Icons.Gear, stringResource(R.string.settings)) { go("settings") }
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (bigFont()) 1 else 2) {
            when {
                state.session?.kind == "call" -> Btn(stringResource(R.string.cards_call_open), Modifier.weight(1f), minHeight = 60.dp, size = 18.sp) { go("live") }
                s == null -> Btn(stringResource(R.string.listen_start), Modifier.weight(1f), icon = Icons.Play, minHeight = 60.dp, size = 20.sp,
                    enabled = state.place != "phone" || state.phoneReady) { actions.startMic() }
                s.paused -> PausedButtons(actions)
                else -> Btn(stringResource(R.string.listen_pause), Modifier.weight(1f), icon = Icons.Pause, minHeight = 60.dp, size = 20.sp) { actions.togglePause() }
            }
        }
        Sign(Icons.Flag, stringResource(R.string.report_title)) { go("report") }
    }
}

/** «Продолжить» and «Закончить»: side by side where both words fit on one line, else one under the other, never broken inside a word. */
@Composable
private fun PausedButtons(actions: AppActions) {
    val p = LocalPalette.current
    val goOn = stringResource(R.string.listen_go_on)
    val end = stringResource(R.string.listen_end)
    val measurer = rememberTextMeasurer()
    val look = LocalTextStyle.current.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)
    val widest = with(LocalDensity.current) { listOf(goOn, end).maxOf { measurer.measure(it, look).size.width }.toDp() }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val beside = widest + 14.dp <= (maxWidth - 8.dp) / 2
        val size = if (beside) 14.sp else 16.sp
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (beside) 2 else 1) {
            Btn(goOn, Modifier.weight(1f), minHeight = 60.dp, size = size, sidePadding = 6.dp) { actions.togglePause() }
            Btn(end, Modifier.weight(1f), minHeight = 60.dp, size = size, sidePadding = 6.dp,
                container = p.secondaryBox, content = p.onSecondaryBox) { actions.stopSession() }
        }
    }
}

@Composable
private fun Sign(sign: ImageVector, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.size(56.dp).heightIn(min = 56.dp).clip(CircleShape).background(p.secondaryBox)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Ico(sign, p.onSecondaryBox, 25.dp)
    }
}
