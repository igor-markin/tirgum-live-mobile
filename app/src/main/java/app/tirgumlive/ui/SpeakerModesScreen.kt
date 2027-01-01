package app.tirgumlive.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.MicCheck
import app.tirgumlive.SpeakerModes
import kotlin.math.roundToInt

/** The speakerphone trial (the owner's, so in Russian only): all the microphones in one call, with what the recognizer made of each. */
@Composable
fun SpeakerModesScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    val busy = SpeakerModes.doing != null
    DisposableEffect(busy) { view.keepScreenOn = busy; onDispose { view.keepScreenOn = false } }
    DisposableEffect(Unit) { onDispose { SpeakerModes.stop(); MicCheck.stop() } }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header("Все микрофоны за один звонок", back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("Позвони туда, где говорят на иврите без остановки, включи динамик, вернись сюда и нажми «Начать». Запись идёт около минуты: не закрывай этот экран и молчи.",
                14.sp, p.muted, line = 20.sp)
            if (state.session != null) Notice("Идёт перевод: сначала останови его.")
            else if (!state.micAllowed) Btn("Разрешить микрофон", Modifier.fillMaxWidth(), minHeight = 52.dp) { actions.requestMic() }
            else if (busy) {
                T("● ${SpeakerModes.doing}", 16.sp, p.text, FontWeight.Medium, line = 22.sp)
                Btn("⏹ Стоп", Modifier.fillMaxWidth(), minHeight = 52.dp) { SpeakerModes.stop() }
            } else Btn("⏺ Начать", Modifier.fillMaxWidth(), minHeight = 52.dp) { SpeakerModes.start(context) }
            if (SpeakerModes.line.isNotBlank()) T(SpeakerModes.line, 15.sp, p.text, FontWeight.Medium, line = 20.sp)
            val most = SpeakerModes.rows.maxOfOrNull { it.words } ?: 0
            for (r in SpeakerModes.rows) BoxCard {
                T(r.name + if (most > 0 && r.words == most) " ★ больше всего слов" else "", 16.sp, weight = FontWeight.Bold, line = 21.sp)
                if (r.why.isNotEmpty()) T("✕ ${r.why}", 14.sp, p.text, line = 19.sp)
                else T("Слов: ${r.words}" + (r.level?.let { " · речь ${it.speech.roundToInt()} дБ, фон ${it.floor.roundToInt()} дБ" } ?: ""), 13.sp, p.muted, line = 18.sp)
                if (r.note.isNotEmpty()) T(r.note, 13.sp, p.muted, line = 18.sp)
                if (r.text.isNotEmpty()) T(r.text, 16.sp, p.text, line = 23.sp)
                r.file?.let { f -> Btn(if (MicCheck.playing == f) "■ Хватит" else "▶ Прослушать", minHeight = 48.dp, size = 15.sp, enabled = !busy) { MicCheck.play(f) } }
            }
            if (SpeakerModes.rows.isNotEmpty()) {
                T("Строки со знаком 🎙 записаны одновременно, их слова можно сравнивать. Остальные записаны по очереди: речь в них разная. Много слов ещё не значит, что они верные, сверяй на слух. " +
                    "Записи хранятся только на телефоне, новая проверка их заменит.", 13.sp, p.muted, line = 18.sp)
                Btn("Удалить записи", Modifier.fillMaxWidth(), minHeight = 48.dp, container = p.secondaryBox, content = p.onSecondaryBox, enabled = !busy) { SpeakerModes.delete(context) }
            }
            Box(Modifier.height(16.dp))
        }
    }
}
