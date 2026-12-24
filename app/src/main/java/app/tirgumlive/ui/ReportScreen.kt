package app.tirgumlive.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.R

/** «Сообщить о проблеме»: what happened, the whole letter to check, and the button that opens it in the mail app. */
@Composable
fun ReportScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    val report = remember { actions.report() }
    var what by rememberSaveable { mutableStateOf("") }
    // what people said, their voices and names: each is asked for on its own, and never ticked by itself
    var sound by rememberSaveable { mutableStateOf(false) }
    var phrases by rememberSaveable { mutableStateOf(false) }
    var contact by rememberSaveable { mutableStateOf(false) }
    val letter = report.text(what, phrases, sound, contact)
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Header(stringResource(R.string.report_title), back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(what, { what = it }, Modifier.fillMaxWidth(), minLines = 3, label = { T(stringResource(R.string.report_what), 14.sp, p.muted) })
            // which talk the ticks below are about: it may be an old one
            report.startMs?.let { at ->
                val long = report.seconds ?: 0
                T(stringResource(R.string.report_last, "${day(at)}, ${time(at)} · ${stringResource(R.string.min_sec, long / 60, long % 60)}"), 14.sp, p.text, FontWeight.Medium, line = 20.sp)
            }
            Tick(stringResource(R.string.report_with_audio), when {
                report.going -> stringResource(R.string.report_audio_going)
                report.sound == null -> stringResource(R.string.report_audio_none)
                else -> report.soundMinutes?.let { stringResource(R.string.report_audio_tail, it, report.soundMb) } ?: stringResource(R.string.report_audio_size, report.soundMb)
            }, sound && report.sound != null, report.sound != null) { sound = it }
            Tick(stringResource(R.string.report_with_text), if (report.phrases.isEmpty()) stringResource(R.string.report_text_none)
                else stringResource(R.string.report_text_size, report.phrases.size, report.phrasesKb),
                phrases && report.phrases.isNotEmpty(), report.phrases.isNotEmpty()) { phrases = it }
            Tick(stringResource(R.string.report_with_contact), report.contact ?: stringResource(R.string.report_contact_none),
                contact && report.contact != null, report.contact != null) { contact = it }
            BoxCard {
                T(stringResource(R.string.report_check), 16.sp, weight = FontWeight.Medium, line = 22.sp)
                T(stringResource(R.string.report_to, app.tirgumlive.Report.TO), 14.sp, p.muted, line = 20.sp)
                SelectionContainer { T(letter, 14.sp, p.text, line = 20.sp) }
            }
            T(stringResource(R.string.report_not_sent), 13.sp, p.muted, line = 18.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.note?.let { Notice(it) }
            Btn(stringResource(R.string.report_open_mail), Modifier.fillMaxWidth()) {
                actions.openMail(letter, sound && report.sound != null)
                sound = false; phrases = false; contact = false        // asked for one letter only
            }
        }
    }
}

/** A checkbox with its words; the whole row is pressed. */
@Composable
private fun Tick(title: String, hint: String?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(checked, null, enabled = enabled)
        Column(Modifier.weight(1f)) {
            T(title, 16.sp, if (enabled) p.text else p.muted, line = 22.sp)
            if (hint != null) T(hint, 14.sp, p.muted, line = 20.sp)
        }
    }
}
