package app.tirgumlive.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.LangPacks
import app.tirgumlive.Pack
import app.tirgumlive.PackProblem
import app.tirgumlive.R

/** «0,4 МБ», «69 МБ», «3,56 ГБ»: decimal, as Android's own storage page counts. */
@Composable
fun sizeText(bytes: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return if (bytes in 1 until 9_950_000L) stringResource(R.string.size_mb, "%.1f".format(locale, maxOf(bytes / 1e6, 0.1)))
    else if (bytes < 999_500_000L) stringResource(R.string.size_mb, "%d".format(locale, (bytes + 500_000) / 1_000_000))
    else stringResource(R.string.size_gb, "%.2f".format(locale, bytes / 1e9))
}

/** A download in words: how much came, the check, or why it stopped. */
@Composable
fun downloadLine(d: DownloadUi): String = when (val e = d.problem) {
    null -> if (d.checking) stringResource(R.string.pack_checking)
        else stringResource(R.string.pack_progress, sizeText(d.done), sizeText(d.total), (d.done * 100 / d.total).toInt())
    is PackProblem.NoWifi -> stringResource(R.string.pack_no_wifi, sizeText(d.total - d.done))
    is PackProblem.NoNetwork -> stringResource(R.string.pack_no_network)
    is PackProblem.NoSpace -> stringResource(R.string.pack_no_space, sizeText(e.need), sizeText(e.free))
    is PackProblem.Server -> stringResource(R.string.pack_server, e.code)
    is PackProblem.Damaged -> stringResource(R.string.pack_damaged)
    is PackProblem.Stopped -> stringResource(R.string.pack_stopped)
}

/** The first run's first page, and later «Пакеты перевода» in the settings. */
@Composable
fun PacksScreen(state: AppState, actions: AppActions, back: () -> Unit) {
    val p = LocalPalette.current
    var asking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Header(stringResource(R.string.packs_title), back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T(stringResource(R.string.packs_intro), 15.sp, p.muted, line = 22.sp)
            PackCard(state, actions, Pack.STANDARD, stringResource(R.string.pack_standard), stringResource(R.string.pack_standard_hint),
                ready = state.phoneReady, left = state.standardLeft)
            if (state.exactOffered) PackCard(state, actions, Pack.FULL, stringResource(R.string.pack_full), stringResource(R.string.pack_full_hint),
                ready = state.phoneReady && state.exactReady, left = state.fullLeft, blocked = !state.exactRam)
            T(stringResource(R.string.pack_free, sizeText(state.freeBytes)), 14.sp, p.text, line = 20.sp)
            T(stringResource(R.string.pack_wifi), 13.sp, p.muted, line = 18.sp)
            T(stringResource(R.string.pack_from), 13.sp, p.muted, line = 18.sp)
            // also while «Точный» is put away: its 3.5 GB can be freed
            if (state.exactReady && state.session == null) Btn(stringResource(R.string.pack_delete, sizeText(LangPacks.EXACT.size)),
                Modifier.fillMaxWidth(), minHeight = 48.dp, size = 15.sp, container = p.surfaceHigh, content = p.text) { asking = true }
            Spacer(Modifier.height(8.dp))
        }
        Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Btn(stringResource(if (state.phoneReady) R.string.done else R.string.pack_later), Modifier.fillMaxWidth(),
                container = if (state.phoneReady) p.primary else p.secondaryBox, content = if (state.phoneReady) p.onPrimary else p.onSecondaryBox) { back() }
        }
    }
    if (asking) AlertDialog(onDismissRequest = { asking = false },
        text = { Text(stringResource(R.string.pack_delete_ask, sizeText(LangPacks.EXACT.size))) },
        confirmButton = { TextButton({ asking = false; actions.deleteExact() }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.keep)) } })
}

@Composable
private fun PackCard(state: AppState, actions: AppActions, pack: Pack, title: String, hint: String, ready: Boolean, left: Long, blocked: Boolean = false) {
    val p = LocalPalette.current
    val d = state.download?.takeIf { it.pack == pack }
    BoxCard(border = if (ready) BorderStroke(2.dp, p.primary) else null) {
        T("$title · ${sizeText(pack.size)}", 18.sp, weight = FontWeight.Medium, line = 24.sp)
        T(hint, 14.sp, p.muted, line = 20.sp)
        when {
            ready -> T(stringResource(R.string.pack_ready), 15.sp, p.text, FontWeight.Medium)
            blocked -> T(stringResource(R.string.pack_full_no_ram), 14.sp, p.text, line = 20.sp)
            d?.running == true -> {
                Bar(d.done.toFloat() / d.total)
                T(downloadLine(d), 14.sp, p.text, line = 20.sp)
                Btn(stringResource(R.string.stop), Modifier.fillMaxWidth(), minHeight = 48.dp, container = p.secondaryBox, content = p.onSecondaryBox) { actions.stopDownload() }
            }
            else -> {
                if (d != null) Notice(downloadLine(d)) {
                    if (d.problem is PackProblem.NoWifi) Pill(stringResource(R.string.pack_mobile, sizeText(left)), false, onWarn = true) { actions.downloadPack(pack, mobile = true) }
                }
                // what is on the phone already counts: the full pack over the standard one is only its own model
                Btn(stringResource(if (left < pack.size) R.string.pack_go_on else R.string.pack_get, sizeText(left)), Modifier.fillMaxWidth(),
                    minHeight = 48.dp, enabled = state.download?.running != true) { actions.downloadPack(pack) }
            }
        }
    }
}

@Composable
private fun Bar(part: Float) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(p.surfaceHigh)) {
        Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).fillMaxHeight().background(p.primary))
    }
}
