package com.markin.hebrewlive.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.markin.hebrewlive.Listen
import com.markin.hebrewlive.MicCheck
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Which microphone «Микрофон» listens with: each choice a sign and words, the chosen one framed and ticked ✓. */
@Composable
fun ListenPicker(state: AppState, actions: AppActions) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T("Кого слушать в режиме «Микрофон»", 12.sp, p.muted, FontWeight.Medium)
        // the back microphone only when the check has shown that Android gives it
        for (c in Listen.entries) if (c != Listen.BACK || state.backWay.isNotEmpty() || state.listen == c) {
            val on = state.listen == c
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.primaryBox else p.surfaceHigh)
                .border(if (on) 2.5.dp else 1.dp, if (on) p.primary else p.outline, RoundedCornerShape(14.dp))
                .clickable(role = Role.RadioButton, onClickLabel = c.title) { actions.setPref("listen", c.key) }
                .semantics(mergeDescendants = true) { selected = on; contentDescription = c.title + if (on) ", выбрано" else "" }
                .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                T(c.sign, 18.sp)
                Column(Modifier.weight(1f)) {
                    T(c.title, 15.sp, if (on) p.onPrimaryBox else p.text, if (on) FontWeight.Bold else FontWeight.Medium)
                    T(c.hint, 13.sp, if (on) p.onPrimaryBox else p.muted, line = 18.sp)
                }
                if (on) T("✓", 18.sp, p.onPrimaryBox, FontWeight.ExtraBold)
            }
        }
        if (state.listen != Listen.USUAL) T("Действует со следующего запуска «Микрофона». Если Android откажет, это будет видно в строке «Звук».", 13.sp, p.muted, line = 18.sp)
    }
}

/** «Проверить микрофоны» (0.56.0). */
@Composable
fun MicScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var deleting by remember { mutableStateOf(false) }
    // again when a recording has ended: one left running by a quick exit and return
    LaunchedEffect(Unit) { while (MicCheck.busy != null) delay(100); MicCheck.look(context) }
    DisposableEffect(MicCheck.busy != null) { view.keepScreenOn = MicCheck.busy != null; onDispose { view.keepScreenOn = false } }
    DisposableEffect(Unit) { onDispose { MicCheck.stop() } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header("Проверить микрофоны", back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Положи телефон как на встрече, нажми «⏺ Записать» в нужной строке, говори или включи речь с обычными паузами и нажми «⏹ Стоп». " +
                "Записи остаются только на телефоне. При прослушивании тихая запись играет громче, сравнивай по децибелам.",
                14.sp, p.muted, line = 20.sp)
            if (state.session != null) Notice("Идёт перевод: сначала останови его.")
            else if (!state.micAllowed) Btn("Разрешить микрофон", Modifier.fillMaxWidth(), minHeight = 52.dp) { actions.requestMic() }
            if (MicCheck.line.isNotBlank()) T(MicCheck.line, 15.sp, p.text, FontWeight.Medium)
            if (MicCheck.mics.isEmpty()) T("Android не показал ни одного встроенного микрофона.", 14.sp, p.muted)
            if (MicCheck.mics.isNotEmpty()) AllCard(state.session == null && state.micAllowed) { MicCheck.startAll(context) }
            if (MicCheck.mics.isNotEmpty()) SectionTitle("Каждый микрофон отдельно")
            for (m in MicCheck.mics) BoxCard {
                T("${m.place.sign} ${m.place.title}", 17.sp, weight = FontWeight.Bold)
                T("Android: ${m.android}", 12.sp, p.muted, line = 17.sp)
                for (mode in MicCheck.Mode.entries) ModeRow(m, mode, state.session == null && state.micAllowed) {
                    MicCheck.start(context, m, mode) { actions.setPref("back_way", it) }
                }
            }
            if (MicCheck.files > 0) Btn("Удалить записи (${MicCheck.files})", Modifier.fillMaxWidth(), minHeight = 48.dp, container = p.secondaryBox,
                content = p.onSecondaryBox, enabled = MicCheck.busy == null) { deleting = true }
            SectionTitle("Режим «Микрофон»")
            ListenPicker(state, actions)
            if (state.backWay.isEmpty()) T("Задний микрофон появится здесь, если его запись в обычном режиме покажет, что Android даёт его выбрать.", 13.sp, p.muted, line = 18.sp)
            Box(Modifier.height(16.dp))
        }
    }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("Удалить записи?") },
        text = { Text("Все записи проверки микрофонов (${MicCheck.files}) и их уровни сотрутся с телефона. Вернуть их нельзя.") },
        confirmButton = { TextButton({ deleting = false; MicCheck.deleteAll(context) }) { Text("Удалить") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Оставить") } })
}

/** «Записать все сразу»: one recording, a channel for each microphone, so their levels can be compared. */
@Composable
private fun AllCard(allowed: Boolean, record: () -> Unit) = BoxCard {
    val p = LocalPalette.current
    val mine = MicCheck.busy?.takeIf { it.mic == MicCheck.ALL }
    val seconds = secondsSince(mine?.since ?: 0L)
    T("🎙 Все микрофоны сразу", 17.sp, weight = FontWeight.Bold)
    T("Речь и шум одинаковые для всех, поэтому децибелы можно сравнивать. Android не говорит, где какой канал. Чтобы узнать, сделай отдельную запись: " +
        "постучи ногтем у нижнего микрофона, потом у верхнего, потом у заднего.", 13.sp, p.muted, line = 18.sp)
    if (mine != null) Btn("⏹ Стоп", Modifier.semantics { contentDescription = "Стоп: все микрофоны" }, minHeight = 48.dp, sidePadding = 14.dp, size = 15.sp) { MicCheck.stop() }
    else Btn("⏺ Записать все сразу", minHeight = 48.dp, sidePadding = 14.dp, size = 15.sp, enabled = allowed && MicCheck.busy == null, onClick = record)
    if (mine != null) { Recording(mine.since, seconds); return@BoxCard }
    val all = MicCheck.all ?: return@BoxCard
    T("Длина ${clock(all.seconds.toLong())}", 14.sp, weight = FontWeight.Medium)
    val best = all.channels.mapNotNull { it.level?.over }.maxOrNull()
    for (c in all.channels) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.surfaceHigh).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            val l = c.level
            T("Канал ${c.n}" + (l?.let { ": ${it.over.roundToInt()} дБ" } ?: "") + if (l != null && l.over == best) " ★ больше всех" else "", 15.sp, weight = FontWeight.Bold)
            T(if (c.why.isNotEmpty()) "✕ ${c.why}" else if (l == null) "короче секунды, уровень не измерить"
                else "речь ${l.speech.roundToInt()} дБ, фон ${l.floor.roundToInt()} дБ", 13.sp, p.muted)
        }
        c.file?.let { PlayBtn(it, "канал ${c.n}") }
    }
}

@Composable
private fun PlayBtn(f: java.io.File, what: String) {
    val p = LocalPalette.current
    val on = MicCheck.playing == f
    Btn(if (on) "■ Хватит" else "▶ Прослушать", Modifier.semantics { contentDescription = (if (on) "Хватит: " else "Прослушать: ") + what },
        minHeight = 48.dp, sidePadding = 14.dp, size = 15.sp, container = p.secondaryBox, content = p.onSecondaryBox,
        enabled = MicCheck.busy == null) { MicCheck.play(f) }
}

@Composable
private fun secondsSince(since: Long): Long {
    var seconds by remember { mutableStateOf(0L) }
    LaunchedEffect(since) {
        while (since > 0) { seconds = (SystemClock.elapsedRealtime() - since) / 1000; delay(200) }
        seconds = 0
    }
    return seconds
}

@Composable
private fun Recording(since: Long, seconds: Long) =
    T(if (since == 0L) "Включаю микрофон, подожди…" else "● Идёт запись, ${clock(seconds)}", 16.sp, weight = FontWeight.Bold)

/** One microphone in one mode: its buttons and its last recording. */
@Composable
private fun ModeRow(m: MicCheck.Mic, mode: MicCheck.Mode, allowed: Boolean, record: () -> Unit) {
    val p = LocalPalette.current
    val t = MicCheck.takes.lastOrNull { it.mic.id == m.id && it.mode == mode }
    val mine = MicCheck.busy?.takeIf { it.mic == m.id && it.mode == mode }
    val what = "${m.place.title}, ${mode.title.lowercase()}"
    val seconds = secondsSince(mine?.since ?: 0L)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.surfaceHigh).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T(mode.title, 15.sp, weight = FontWeight.Medium)
        if (mode == MicCheck.Mode.RAW && !MicCheck.rawGiven) T("Этот телефон не даёт приложениям звук без обработки: запись будет такой же, как обычная.", 13.sp, p.muted, line = 18.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (mine != null) Btn("⏹ Стоп", Modifier.semantics { contentDescription = "Стоп: $what" }, minHeight = 48.dp, sidePadding = 14.dp, size = 15.sp) { MicCheck.stop() }
            else Btn("⏺ Записать", Modifier.semantics { contentDescription = "Записать: $what" }, minHeight = 48.dp, sidePadding = 14.dp, size = 15.sp,
                enabled = allowed && MicCheck.busy == null, onClick = record)
            t?.file?.let { PlayBtn(it, what) }
        }
        if (mine != null) { Recording(mine.since, seconds); return@Column }
        if (t == null) return@Column
        if (t.error.isNotEmpty()) { T("✕ Не записалось: ${t.error}", 14.sp); return@Column }
        T("Длина ${clock(t.seconds.toLong())}" + (t.level?.let { " · речь над фоном ${it.over.roundToInt()} дБ" } ?: " · короче секунды, уровень не измерить"),
            16.sp, weight = FontWeight.Bold)
        t.level?.let { T("речь ${it.speech.roundToInt()} дБ, фон ${it.floor.roundToInt()} дБ · ${t.source}", 13.sp, p.muted) }
        T(if (t.chosen) "✓ Писал этот микрофон (${t.who})" else "⚠ Android не дал выбрать этот микрофон. Писал: ${t.who}", 14.sp, line = 19.sp)
    }
}

private fun clock(s: Long) = "%d:%02d".format(s / 60, s % 60)
