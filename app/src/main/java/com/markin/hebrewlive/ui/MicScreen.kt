package com.markin.hebrewlive.ui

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.markin.hebrewlive.Listen
import com.markin.hebrewlive.MicCheck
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
    LaunchedEffect(Unit) { if (!MicCheck.running) MicCheck.look(context) }
    DisposableEffect(Unit) { onDispose { MicCheck.stop() } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header("Проверить микрофоны", back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Каждый микрофон пишет дважды по ${MicCheck.SECONDS} секунд: без обработки и как в Тиргуме. Положи телефон как на встрече и всё " +
                "время говори с обычными паузами или включи речь. Записи остаются только на телефоне, новая проверка стирает прежние.",
                14.sp, p.muted, line = 20.sp)
            when {
                MicCheck.running -> Btn("■ Стоп", Modifier.fillMaxWidth(), minHeight = 52.dp, container = p.secondaryBox, content = p.onSecondaryBox) { MicCheck.stop() }
                state.session != null -> Notice("Идёт перевод: сначала останови его.")
                !state.micAllowed -> Btn("Разрешить микрофон", Modifier.fillMaxWidth(), minHeight = 52.dp) { actions.requestMic() }
                else -> Btn("● Начать проверку", Modifier.fillMaxWidth(), minHeight = 52.dp) { MicCheck.start(context) { actions.setPref("back_way", it) } }
            }
            if (MicCheck.line.isNotBlank()) T(MicCheck.line, 15.sp, p.text, FontWeight.Medium)
            if (MicCheck.mics.isEmpty()) T("Android не показал ни одного встроенного микрофона.", 14.sp, p.muted)
            for (m in MicCheck.mics) BoxCard {
                T("${m.place.sign} ${m.place.title}", 17.sp, weight = FontWeight.Bold)
                T("Android: ${m.android}", 12.sp, p.muted, line = 17.sp)
                for (t in MicCheck.takes.filter { it.mic.id == m.id }) TakeRow(t)
            }
            SectionTitle("Режим «Микрофон»")
            ListenPicker(state, actions)
            if (state.backWay.isEmpty()) T("Задний микрофон появится здесь, если проверка покажет, что Android даёт его выбрать.", 13.sp, p.muted, line = 18.sp)
            Box(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun TakeRow(t: MicCheck.Take) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.surfaceHigh).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        T("${t.mode.title} · ${t.source}", 14.sp, weight = FontWeight.Medium)
        if (t.error.isNotEmpty()) { T("✕ Не записалось: ${t.error}", 14.sp); return@Column }
        T(if (t.chosen) "✓ Писал этот микрофон (${t.who})" else "⚠ Android не дал выбрать этот микрофон. Писал: ${t.who}", 14.sp, line = 19.sp)
        t.level?.let {
            T("Речь над фоном: ${it.over.roundToInt()} дБ", 16.sp, weight = FontWeight.Bold)
            T("речь ${it.speech.roundToInt()} дБ, фон ${it.floor.roundToInt()} дБ", 13.sp, p.muted)
        }
        t.file?.let { f ->
            Btn(if (MicCheck.playing == f) "■ Остановить" else "▶ Прослушать", minHeight = 44.dp, sidePadding = 14.dp, size = 15.sp,
                enabled = !MicCheck.running) { MicCheck.play(f) }
        }
    }
}
