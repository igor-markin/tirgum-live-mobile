package app.tirgumlive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.MacLink
import app.tirgumlive.R
import kotlinx.coroutines.launch

/**
 * The first page and the live translation of what is said nearby, in one («Карточки»): the mode on top, one line about
 * what the app does now, a card for each phrase, and three buttons. A phone call has its own screen ([LiveScreen]).
 */
@Composable
fun CardsScreen(state: AppState, actions: AppActions, go: (String) -> Unit) {
    val p = LocalPalette.current
    val s = state.session?.takeIf { it.kind != "call" }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.place == "phone") ModeSwitch(state, actions) { go("packs") }
            StatusLine(state)
        }
        if (state.session?.kind == "call") Btn(stringResource(R.string.cards_call_open), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            icon = Icons.Ears, minHeight = 52.dp) { go("live") }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // a call's phrases are on the call's own screen
            if (state.session?.kind != "call" && (state.cards.isNotEmpty() || MacLink.partial.isNotBlank()) && state.lastCall == null) Phrases(state, live = s != null)
            else Empty(state, go)
        }
        state.note?.let { Notice(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        Buttons(state, actions, s, go)
    }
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
    val rec = if (state.recording) " · " + stringResource(R.string.rec_now) else ""
    T("$now · $where$rec", 14.sp, p.text, FontWeight.Medium, line = 20.sp)
    if (broken && MacLink.detail.isNotBlank()) T(MacLink.detail, 13.sp, p.muted, line = 18.sp)
}

@Composable
private fun Empty(state: AppState, go: (String) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val needPack = state.place == "phone" && !state.phoneReady
        T(stringResource(when {
            needPack -> R.string.cards_need_pack
            state.session != null -> R.string.cards_waiting
            else -> R.string.cards_empty
        }), 18.sp, p.muted, line = 26.sp, align = androidx.compose.ui.text.style.TextAlign.Center)
        state.download?.let { T(downloadLine(it), 14.sp, p.text, line = 20.sp) }
        if (needPack) Btn(stringResource(R.string.packs_open), icon = Icons.Download, minHeight = 52.dp) { go("packs") }
    }
}

@Composable
private fun Phrases(state: AppState, live: Boolean) {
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
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }.collect { (moving, more) -> if (!moving && !more) follow = true }
    }
    val saying = live && MacLink.partial.isNotBlank()
    val last = state.cards.size - 1 + if (saying) 1 else 0
    LaunchedEffect(follow, state.cards.size, state.cards.lastOrNull()?.russian, saying, MacLink.partialRu.isBlank()) {
        if (follow && last >= 0) list.animateScrollToItem(last)
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().nestedScroll(byHand), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
            items(state.cards, key = { "c${it.id}" }) { if (it.notice.isNotEmpty()) NoticeCard(it) else PhraseCard(if (state.showHebrew || it.russian.isBlank()) it.hebrew.joinToString(" ") else "", it.russian, it.final) }
            if (saying) item(key = "saying") { PhraseCard(MacLink.partial + " …", MacLink.partialRu, final = false) }
        }
        if (!follow && last >= 0) Btn(stringResource(R.string.to_last), Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).shadow(6.dp, RoundedCornerShape(24.dp)),
            icon = Icons.Down, shape = RoundedCornerShape(24.dp), minHeight = 48.dp, size = 15.sp) {
            follow = true; scope.launch { list.animateScrollToItem(last) }
        }
    }
}

/** What the app did by itself, among the phrases; read aloud by TalkBack when it comes. */
@Composable
fun NoticeCard(card: CardUi) = Notice(card.notice, Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite })

/** One phrase: the Hebrew small on top, the Russian large; a draft is in italics and says so, a done one says so too. */
@Composable
fun PhraseCard(hebrew: String, russian: String, final: Boolean) {
    val p = LocalPalette.current
    val scale = LocalTextScale.current
    BoxCard(gap = 6.dp) {
        if (hebrew.isNotBlank()) Text(hebrew, Modifier.fillMaxWidth(), color = p.muted, fontSize = (16 * scale).sp, lineHeight = (23 * scale).sp, style = HebrewStyle)
        Text(russian.ifBlank { "…" }, color = p.text, fontSize = (23 * scale).sp, lineHeight = (31 * scale).sp,
            fontStyle = if (final) FontStyle.Normal else FontStyle.Italic, fontWeight = if (final) FontWeight.Medium else FontWeight.Normal)
        T(stringResource(if (final) R.string.card_done else R.string.card_draft), 13.sp, p.muted, FontWeight.Medium)
    }
}

/** ⚙, the big button, ⚑. A paused session has «Закончить» beside «Продолжить». */
@Composable
private fun Buttons(state: AppState, actions: AppActions, s: SessionUi?, go: (String) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().background(p.bar).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Sign("⚙", stringResource(R.string.settings)) { go("settings") }
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (bigFont()) 1 else 2) {
            when {
                state.session?.kind == "call" -> Btn(stringResource(R.string.cards_call_open), Modifier.weight(1f), minHeight = 60.dp, size = 18.sp) { go("live") }
                s == null -> Btn(stringResource(R.string.listen_start), Modifier.weight(1f), minHeight = 60.dp, size = 20.sp,
                    enabled = state.place != "phone" || state.phoneReady) { actions.startMic() }
                s.paused -> {
                    Btn(stringResource(R.string.listen_go_on), Modifier.weight(1f), minHeight = 60.dp, size = 16.sp, sidePadding = 8.dp) { actions.togglePause() }
                    Btn(stringResource(R.string.listen_end), Modifier.weight(1f), minHeight = 60.dp, size = 16.sp, sidePadding = 8.dp,
                        container = p.secondaryBox, content = p.onSecondaryBox) { actions.stopSession() }
                }
                else -> Btn(stringResource(R.string.listen_pause), Modifier.weight(1f), minHeight = 60.dp, size = 20.sp) { actions.togglePause() }
            }
        }
        Sign("⚑", stringResource(R.string.report_title)) { go("report") }
    }
}

@Composable
private fun Sign(sign: String, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.size(56.dp).heightIn(min = 56.dp).clip(CircleShape).background(p.secondaryBox)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        T(sign, 26.sp, p.onSecondaryBox)
    }
}
