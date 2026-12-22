package app.tirgumlive.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit

/** How many times the text may get smaller: [FitText] then has one more line each time. */
private const val STEPS = 2
/** Height of a line for one of the font's size. */
private const val LINE = 1.35f

/**
 * A growing text in a box that never changes: [lines] lines of [line]. A longer text gets smaller, with one more line in the same box, twice at
 * most; it does not get larger again until it is blank, or it would twitch with every word. What still does not fit is left out at the beginning: the
 * newest words are always there.
 */
@Composable
fun FitText(text: String, lines: Int, line: TextUnit, color: Color, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val step = remember { intArrayOf(0) }
    val box = with(density) { line.toPx() } * lines
    BoxWithConstraints(modifier.fillMaxWidth().height(with(density) { box.toDp() })) {
        val width = constraints.maxWidth
        val (said, look) = remember(text, width, lines, box, style) {
            fun look(k: Int) = (box / (lines + k)).let { px -> with(density) { style.copy(fontSize = (px / LINE).toSp(), lineHeight = px.toSp()) } }
            fun laid(t: String, k: Int): TextLayoutResult = measurer.measure(t, look(k), constraints = Constraints(maxWidth = width))
            if (text.isBlank()) step[0] = 0
            var now = laid(text, step[0])
            while (step[0] < STEPS && now.lineCount > lines + step[0]) now = laid(text, ++step[0])
            val most = lines + step[0]
            var rest = text
            if (now.lineCount > most) {
                // from the first word of the lines that stay, one word less for the «…»
                rest = "… " + text.substring(now.getLineStart(now.lineCount - most)).trimStart().substringAfter(' ')
                while (laid(rest, step[0]).lineCount > most && rest.count { it == ' ' } > 1) rest = "… " + rest.substring(2).substringAfter(' ')
            }
            rest to look(step[0])
        }
        Text(said, Modifier.fillMaxWidth(), color = color, style = look, maxLines = lines + STEPS)
    }
}
