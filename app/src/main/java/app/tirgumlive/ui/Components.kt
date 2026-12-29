package app.tirgumlive.ui

import app.tirgumlive.R
import app.tirgumlive.tr
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Text in the mockups' sizes (sp: the phone's font size applies); [digits]: all of one width, for a running clock. */
@Composable
fun T(
    text: String,
    size: TextUnit = 16.sp,
    color: Color = LocalPalette.current.text,
    weight: FontWeight = FontWeight.Normal,
    line: TextUnit = TextUnit.Unspecified,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    spacing: TextUnit = tight(size),
    digits: Boolean = false,
) {
    Text(text, modifier, color = color, fontSize = size, fontWeight = weight, lineHeight = line, textAlign = align,
        maxLines = maxLines, overflow = if (maxLines < Int.MAX_VALUE) TextOverflow.Ellipsis else TextOverflow.Clip,
        letterSpacing = spacing, style = if (digits) LocalTextStyle.current.copy(fontFeatureSettings = "tnum") else LocalTextStyle.current)
}

/** Large letters stand closer to each other. */
fun tight(size: TextUnit): TextUnit = if (size.isSp && size.value >= 17f) (-.015f).em else 0.sp

/** A small label in capitals («СОБЕСЕДНИК · 0:16»). */
@Composable
fun Caps(text: String, color: Color = LocalPalette.current.muted, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, color = color, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
        letterSpacing = .4.sp)
}

@Composable
fun Ico(icon: ImageVector, tint: Color = LocalPalette.current.text, size: Dp = 22.dp, label: String? = null) {
    Icon(icon, label, Modifier.size(size), tint = tint)
}

/** A round 48 dp icon button. */
@Composable
fun IconBtn(icon: ImageVector, label: String, tint: Color = LocalPalette.current.muted, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
    }
}

/** A filled button: at least 48 dp high, the label wraps instead of being cut. */
@Composable
fun Btn(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    container: Color = LocalPalette.current.primary,
    content: Color = LocalPalette.current.onPrimary,
    border: BorderStroke? = null,
    shape: Shape = CardShape,
    minHeight: Dp = 56.dp,
    size: TextUnit = 16.sp,
    enabled: Boolean = true,
    sidePadding: Dp = 18.dp,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    val bg = if (enabled) container else p.surfaceHigh
    val fg = if (enabled) content else p.muted
    Row(modifier.heightIn(min = minHeight).clip(shape).background(bg, shape)
        .then(if (border != null) Modifier.border(border, shape) else Modifier)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = sidePadding, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = fg)
            Spacer(Modifier.width(if (sidePadding < 18.dp) 6.dp else 8.dp))
        }
        Text(text, color = fg, fontSize = size, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

/** A small pill button (36–40 dp), as in the warnings of the first run. */
@Composable
fun Pill(text: String, filled: Boolean = true, onWarn: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    val fg = if (filled) (if (onWarn) Color.White else p.onPrimary) else if (onWarn) p.onWarn else p.primary
    val bg = if (filled) (if (onWarn) Color(0xFF2F5DA8) else p.primary) else Color.Transparent
    Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(bg)
        .then(if (!filled) Modifier.border(1.dp, if (onWarn) p.onWarn else p.outline, RoundedCornerShape(20.dp)) else Modifier)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** A switch with a check mark in its thumb when on: the state shows by shape, not only by colour. */
@Composable
fun OnOff(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Switch(checked, onChange, Modifier.semantics { contentDescription = label },
        thumbContent = if (checked) ({ Icon(Icons.Check, null, Modifier.size(14.dp), tint = p.primary) }) else null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = p.onPrimary, checkedTrackColor = p.primary, checkedBorderColor = p.primary,
            uncheckedThumbColor = p.outline, uncheckedTrackColor = p.surfaceHigh, uncheckedBorderColor = p.outline,
        ))
}

/** A settings row: title, hint, and something at the end; the whole row is the target. */
@Composable
fun SettingRow(title: String, hint: String? = null, onClick: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            T(title, 16.sp, line = 22.sp)
            if (hint != null) T(hint, 14.sp, LocalPalette.current.muted, line = 20.sp)
        }
        end()
    }
}

@Composable
fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingRow(title, hint, onClick = { onChange(!checked) }) {
        OnOff(checked, "$title: ${if (checked) tr(R.string.on_low) else tr(R.string.off_low)}", onChange)
    }
}

/**
 * A row whose value is picked from a short list. The value sits in an outlined field with a caret, so it reads as a
 * list to open; the menu opens under the field and marks the current choice with ✓.
 */
@Composable
fun <V> ChoiceRow(title: String, hint: String?, value: V, choices: List<Pair<V, String>>, onPick: (V) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val p = LocalPalette.current
    val current = choices.firstOrNull { it.first == value }?.second ?: value.toString()
    Column(Modifier.fillMaxWidth().clickable(role = Role.DropdownList) { open = true }
        .semantics { contentDescription = "$title: $current" }
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        T(title, 16.sp, line = 22.sp)
        if (hint != null) T(hint, 14.sp, p.muted, line = 20.sp)
        Box {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .border(1.dp, if (open) p.primary else p.outline, RoundedCornerShape(12.dp))
                .padding(start = 14.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                T(current, 16.sp, p.text, FontWeight.Medium, modifier = Modifier.weight(1f))
                Ico(Icons.CaretDown, p.muted, 22.dp)
            }
            DropdownMenu(open, { open = false }) {
                for ((v, label) in choices) DropdownMenuItem(
                    text = { Text((if (v == value) "✓ " else "") + label, fontSize = 16.sp) },
                    onClick = { open = false; onPick(v) })
            }
        }
    }
}

/** A row of the settings' first page: an icon in a circle, the section's name, what is in it, a chevron. */
@Composable
fun SectionRow(icon: ImageVector, title: String, hint: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(p.primaryBox), contentAlignment = Alignment.Center) {
            Ico(icon, p.onPrimaryBox, 22.dp)
        }
        Column(Modifier.weight(1f)) {
            T(title, 17.sp, p.text, FontWeight.Medium, line = 22.sp)
            T(hint, 14.sp, p.muted, line = 20.sp)
        }
        Ico(Icons.Chevron, p.muted, 20.dp)
    }
}

@Composable
fun SectionTitle(text: String) {
    T(text, 14.sp, LocalPalette.current.primary, FontWeight.Medium, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp))
}

/** A rounded box. */
@Composable
fun BoxCard(
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.surface,
    shape: Shape = CardShape,
    border: BorderStroke? = BorderStroke(1.dp, LocalPalette.current.edge),
    padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
    gap: Dp = 8.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().clip(shape).background(color, shape)
        .then(if (border != null) Modifier.border(border, shape) else Modifier).padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap), content = content)
}

/** A yellow notice with dark text and a warning sign (never the colour alone). */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, done: Boolean = false, onClose: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit = {}) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (done) p.secondaryBox else p.warn).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val ink = if (done) p.onSecondaryBox else p.onWarn
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = if (onClose == null) Alignment.Top else Alignment.CenterVertically) {
            Ico(if (done) Icons.Check else Icons.Warning, ink, 18.dp)
            T(text, 14.sp, ink, line = 20.sp, modifier = Modifier.weight(1f))
            if (onClose != null) IconBtn(Icons.Close, tr(R.string.hide), ink, onClose)
        }
        content()
    }
}

/** [AppState.note]: ⚠ for a trouble, ✓ for something done; «Скрыть» puts it away. */
@Composable
fun NoteBar(state: AppState, modifier: Modifier = Modifier) {
    val text = state.note ?: return
    Notice(text, modifier, done = text == state.noteDone, onClose = { state.note = null })
}

/** The same as a line of a screen that has a box of its own. */
@Composable
fun NoteLine(state: AppState, modifier: Modifier = Modifier) {
    val text = state.note ?: return
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        T(text, 14.sp, p.text, line = 20.sp, modifier = Modifier.weight(1f))
        IconBtn(Icons.Close, tr(R.string.hide), p.text) { state.note = null }
    }
}

/** A round letter or icon in front of a call («М», the microphone). */
@Composable
fun Avatar(letter: String?, icon: ImageVector? = null) {
    val p = LocalPalette.current
    Box(Modifier.size(40.dp).clip(CircleShape).background(if (icon != null) p.surfaceHigh else p.secondaryBox),
        contentAlignment = Alignment.Center) {
        if (icon != null) Ico(icon, p.muted, 20.dp) else T(letter ?: "?", 16.sp, p.onSecondaryBox, FontWeight.Medium)
    }
}

/** A header: back arrow, title and subtitle, actions, on a glass pill; [more] stands under them on the same glass. */
@Composable
fun Header(title: String, subtitle: String? = null, back: (() -> Unit)? = null, maxLines: Int = 2,
           more: (@Composable () -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPalette.current
    // inside a [GlassScreen] the bar's place is the screen's; elsewhere the header keeps its own
    Column((if (LocalGlass.current == null) Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp) else Modifier).fillMaxWidth().glassBar(BarShape)) {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = if (back != null) 5.dp else 20.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (back != null) IconBtn(Icons.Back, tr(R.string.back), p.text, back)
        Column(Modifier.weight(1f)) {
            T(title, 18.sp, weight = FontWeight.SemiBold, line = 23.sp, maxLines = maxLines)
            if (subtitle != null) T(subtitle, 13.5.sp, p.muted, line = 18.sp, digits = true)
        }
        actions()
    }
    more?.invoke()
    }
}

/** Hebrew line: right to left, its own font. */
val HebrewStyle = TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Rtl, textAlign = TextAlign.Right)

/** The phone's font is large (above 130 %): rows stack instead of squeezing words apart. */
@Composable
fun bigFont(): Boolean = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f

/** A digit in a circle that grows with the phone's font (up to 1.6×), so the digit is never cut. */
@Composable
fun DigitBadge(digit: Char, size: Dp, text: Float, bg: Color, fg: Color) {
    val d = androidx.compose.ui.platform.LocalDensity.current
    val f = d.fontScale.coerceIn(1f, 1.6f)
    Box(Modifier.size(size * f).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(digit.toString(), color = fg, fontWeight = FontWeight.SemiBold, fontSize = with(d) { (text * f).dp.toSp() })
    }
}
