package app.tirgumlive.ui

import android.media.MediaPlayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.R
import kotlinx.coroutines.delay
import java.io.File

/** A talk's sound: listen, move along it, save a copy, share. The player opens with the first press. */
@Composable
fun SoundCard(bytes: Long, file: () -> File?, save: () -> Unit, share: () -> Unit) {
    val p = LocalPalette.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var broken by remember { mutableStateOf(false) }
    var at by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { onDispose { player?.release(); player = null } }
    LaunchedEffect(playing) { while (playing) { player?.let { at = it.currentPosition }; delay(250) } }
    fun toggle() {
        runCatching {
            val m = player ?: MediaPlayer().also { fresh ->
                player = fresh
                fresh.setDataSource(file()!!.path)
                fresh.setOnCompletionListener { playing = false; at = 0; it.seekTo(0) }
                fresh.prepare()
            }
            if (playing) m.pause() else m.start()
            playing = !playing
        }.onFailure { broken = true; playing = false; player?.release(); player = null }
    }
    BoxCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        T(stringResource(R.string.rec_title, sizeText(bytes)), 15.sp, p.text, FontWeight.Medium, line = 20.sp)
        player?.let { m ->
            val whole = remember(m) { m.duration.coerceAtLeast(1) }
            val label = stringResource(R.string.rec_position)
            Slider(at.toFloat(), { at = it.toInt(); m.seekTo(at) }, Modifier.semantics { contentDescription = label }, valueRange = 0f..whole.toFloat())
            T("${duration(at / 1000L)} / ${duration(whole / 1000L)}", 14.sp, p.muted)
        }
        if (broken) T(stringResource(R.string.rec_broken), 14.sp, p.text, line = 20.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // one row; a big font takes more rows
            Btn(stringResource(if (playing) R.string.rec_pause else R.string.rec_play), Modifier.weight(1f), icon = if (playing) Icons.Pause else Icons.Play, minHeight = 48.dp, size = 14.5.sp, sidePadding = 6.dp) { toggle() }
            Btn(stringResource(R.string.rec_save), Modifier.weight(1f), minHeight = 48.dp, size = 14.5.sp, sidePadding = 6.dp, container = p.secondaryBox, content = p.onSecondaryBox, onClick = save)
            Btn(stringResource(R.string.rec_send), Modifier.weight(1f), minHeight = 48.dp, size = 14.5.sp, sidePadding = 6.dp, container = p.secondaryBox, content = p.onSecondaryBox, onClick = share)
        }
        T(stringResource(R.string.rec_save_hint), 14.sp, p.muted, line = 20.sp)
    }
}
