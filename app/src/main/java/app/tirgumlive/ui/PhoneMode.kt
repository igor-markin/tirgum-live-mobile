package app.tirgumlive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.R

/** The mode a phrase gets now: «Точный» needs its model and the memory for it. */
val AppState.exactOn: Boolean get() = phoneMode == "exact" && exactReady && exactRam

/**
 * «⚡ Быстрый» or «🎯 Точный»: one choice of two, each a sign and a word; the chosen one is ticked ✓ and framed, never told
 * by its colour alone. «Точный» without its model calls [onMissing].
 */
@Composable
fun ModeSwitch(state: AppState, actions: AppActions, modifier: Modifier = Modifier, onMissing: () -> Unit = {}) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(18.dp)).background(p.surfaceHigh)
        .border(1.5.dp, p.outline, RoundedCornerShape(18.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for ((value, sign, word) in listOf(Triple("fast", "⚡", stringResource(R.string.mode_fast)), Triple("exact", "🎯", stringResource(R.string.mode_exact)))) {
            val on = state.exactOn == (value == "exact")
            val chosen = if (on) stringResource(R.string.chosen) else ""
            Row(Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.primaryBox else Color.Transparent)
                .then(if (on) Modifier.border(2.5.dp, p.primary, RoundedCornerShape(14.dp)) else Modifier)
                .clickable(role = Role.RadioButton) {
                    if (value == "exact" && !(state.exactReady && state.exactRam)) onMissing() else actions.setPref("phone_mode", value)
                }
                .semantics(mergeDescendants = true) { selected = on; contentDescription = word + if (on) ", $chosen" else "" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                T((if (on) "✓ " else "") + "$sign $word", 15.sp, if (on) p.onPrimaryBox else p.muted, if (on) FontWeight.Bold else FontWeight.Medium,
                    align = TextAlign.Center)
            }
        }
    }
}

/** On the first page: how the phone translates, what the choice means, and the download it still needs. */
@Composable
fun PhoneModeCard(state: AppState, actions: AppActions, go: (String) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ModeSwitch(state, actions) { go("packs") }
        T(stringResource(when {
            state.exactOn -> R.string.mode_exact_hint
            !state.exactRam -> R.string.mode_exact_no_ram
            !state.exactReady -> R.string.mode_exact_no_model
            else -> R.string.mode_fast_hint
        }), 13.sp, p.muted, line = 18.sp)
        val d = state.download
        if (d != null) T(downloadLine(d), 13.sp, p.text, line = 18.sp)
        if (!state.phoneReady || d != null) Btn(stringResource(R.string.packs_open), Modifier.fillMaxWidth(),
            minHeight = 48.dp, container = p.secondaryBox, content = p.onSecondaryBox) { go("packs") }
    }
}
