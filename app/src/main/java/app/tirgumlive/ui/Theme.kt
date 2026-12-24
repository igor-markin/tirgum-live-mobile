package app.tirgumlive.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tirgumlive.R

/**
 * The mockups' colours, light and dark. For people who tell colours apart badly: meaning is blue and yellow only,
 * yellow only as a background under dark text, and every colour has a word or an icon beside it. Every pair here
 * is measured by ContrastTest where the backdrop is lightest and darkest: text 4.5:1 or more, icons and switches 3:1 or
 * more (SI 5568 = WCAG 2.0 AA, 2.1 for non-text).
 */
@Immutable
data class Palette(
    val bg: Color,
    /** The soft lights of the backdrop, over [bg]. */
    val lights: List<Light>,
    /** The fills of cards, bars and keys let the backdrop through; [sheet] does not: menus, dialogs and sheets. */
    val surface: Color,
    val bar: Color,
    val surfaceHigh: Color,
    val edge: Color,
    val sheet: Color,
    val text: Color,
    val muted: Color,
    val outline: Color,
    val outlineSoft: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryBox: Color,
    val onPrimaryBox: Color,
    val secondaryBox: Color,
    val onSecondaryBox: Color,
    val warn: Color = Color(0xFFFFE08A),
    val onWarn: Color = Color(0xFF241A00),
    /** Hebrew words the translation has not reached yet (with a dotted underline, not only a colour). */
    val unheard: Color,
    val scrim: Color,
    val dark: Boolean,
)

val LightPalette = Palette(
    bg = Color(0xFFE9EDF6), lights = listOf(Light(.88f, .04f, Color(0xFFB9CCF7)), Light(0f, .48f, Color(0xFFBFE0EA)), Light(.95f, .96f, Color(0xFFD2CBF5))),
    surface = Color(0x8CFFFFFF), bar = Color(0x9EFAFBFF), surfaceHigh = Color(0xDBFFFFFF), edge = Color(0xF2FFFFFF), sheet = Color(0xFFF4F6FC),
    text = Color(0xFF15171D), muted = Color(0xFF454A57), outline = Color(0xFF626670), outlineSoft = Color(0xFFB4B9C8),
    primary = Color(0xFF1F55B5), onPrimary = Color(0xFFFFFFFF), primaryBox = Color(0xFFD3DFFF), onPrimaryBox = Color(0xFF001A41),
    secondaryBox = Color(0xB3FFFFFF), onSecondaryBox = Color(0xFF15171D), unheard = Color(0xFF454A57),
    scrim = Color(0xFF4A4B50), dark = false,
)

val DarkPalette = Palette(
    bg = Color(0xFF0D1018), lights = listOf(Light(.88f, .04f, Color(0xFF2B4479)), Light(0f, .48f, Color(0xFF1B4152)), Light(.95f, .96f, Color(0xFF3A3568))),
    surface = Color(0x1AFFFFFF), bar = Color(0x8C222632), surfaceHigh = Color(0x2BFFFFFF), edge = Color(0x42FFFFFF), sheet = Color(0xFF1E222D),
    text = Color(0xFFF3F4F8), muted = Color(0xFFD0D5E0), outline = Color(0xFFB4B8C4), outlineSoft = Color(0x4DFFFFFF),
    primary = Color(0xFFA9C6FF), onPrimary = Color(0xFF08152F), primaryBox = Color(0xFF284777), onPrimaryBox = Color(0xFFE4ECFF),
    secondaryBox = Color(0x24FFFFFF), onSecondaryBox = Color(0xFFF3F4F8), unheard = Color(0xFFD0D5E0),
    scrim = Color(0xFF08090B), dark = true,
)

val LocalPalette = staticCompositionLocalOf { LightPalette }
/** Tests draw the dark theme with this; null: the phone's setting. */
val LocalForceDark = staticCompositionLocalOf<Boolean?> { null }
/** The live text's size: «Обычный» 0.9, «Крупный» 1 (the mockups), «Очень крупный» 1.2; the phone's font size comes on top. */
val LocalTextScale = staticCompositionLocalOf { 1f }

fun textScale(size: String) = when (size) {
    "normal" -> .9f
    "huge" -> 1.2f
    else -> 1f
}

/** Inter (OFL), one file for every weight; the Hebrew is the phone's own font. */
@OptIn(ExperimentalTextApi::class)
val Inter = FontFamily(listOf(400, 500, 600, 700).map {
    Font(R.font.inter, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

private val InterType = Typography().run {
    fun TextStyle.inter() = copy(fontFamily = Inter, letterSpacing = 0.sp)
    Typography(displayLarge.inter(), displayMedium.inter(), displaySmall.inter(), headlineLarge.inter(), headlineMedium.inter(), headlineSmall.inter(),
        titleLarge.inter(), titleMedium.inter(), titleSmall.inter(), bodyLarge.inter(), bodyMedium.inter(), bodySmall.inter(),
        labelLarge.inter(), labelMedium.inter(), labelSmall.inter())
}

@Composable
fun TirgumTheme(textSize: String = "large", dark: Boolean = LocalForceDark.current ?: isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.remember(context) { app.tirgumlive.Texts.context = context }
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) darkColorScheme(
        primary = p.primary, onPrimary = p.onPrimary, primaryContainer = p.primaryBox, onPrimaryContainer = p.onPrimaryBox,
        secondaryContainer = p.secondaryBox, onSecondaryContainer = p.onSecondaryBox, background = p.bg, onBackground = p.text,
        surface = p.sheet, onSurface = p.text, surfaceVariant = p.sheet, onSurfaceVariant = p.muted, outline = p.outline,
        outlineVariant = p.outlineSoft, surfaceContainer = p.sheet, surfaceContainerHigh = p.sheet,
        surfaceContainerHighest = p.sheet,
    ) else lightColorScheme(
        primary = p.primary, onPrimary = p.onPrimary, primaryContainer = p.primaryBox, onPrimaryContainer = p.onPrimaryBox,
        secondaryContainer = p.secondaryBox, onSecondaryContainer = p.onSecondaryBox, background = p.bg, onBackground = p.text,
        surface = p.sheet, onSurface = p.text, surfaceVariant = p.sheet, onSurfaceVariant = p.muted, outline = p.outline,
        outlineVariant = p.outlineSoft, surfaceContainer = p.sheet, surfaceContainerHigh = p.sheet,
        surfaceContainerHighest = p.sheet,
    )
    CompositionLocalProvider(LocalPalette provides p, LocalTextScale provides textScale(textSize)) {
        MaterialTheme(colorScheme = scheme, typography = InterType, content = content)
    }
}

/** Line icons drawn from the mockups' SVG paths (24 × 24, stroke 2); `filled` for the solid ones. */
object Icons {
    private fun icon(name: String, vararg paths: String, filled: Boolean = false, width: Float = 2f): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            val nodes = PathParser().parsePathString(d).toNodes()
            if (filled) b.addPath(nodes, fill = SolidColor(Color.Black))
            else b.addPath(nodes, stroke = SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round)
        }
        return b.build()
    }

    val Back = icon("back", "M20 12H5", "M11 6l-6 6 6 6")
    val Check = icon("check", "M5 12l5 5L20 7", width = 2.5f)
    val Mic = icon("mic", "M12 3a3 3 0 0 1 3 3v6a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z", "M19 11a7 7 0 0 1-14 0M12 18v3")
    val Home = icon("home", "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z")
    val Flag = icon("flag", "M5 21V4h11l-2 4l2 4H5")
    val Clock = icon("clock", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0z", "M12 7v5l3 2")
    val Gear = icon("gear", "M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0z",
        "M10.1 4.9L10.3 2.2L13.7 2.2L13.9 4.9L15.7 5.6L17.7 3.8L20.2 6.3L18.4 8.3L19.1 10.1L21.8 10.3L21.8 13.7L19.1 13.9L18.4 15.7L20.2 17.7L17.7 20.2L15.7 18.4L13.9 19.1L13.7 21.8L10.3 21.8L10.1 19.1L8.3 18.4L6.3 20.2L3.8 17.7L5.6 15.7L4.9 13.9L2.2 13.7L2.2 10.3L4.9 10.1L5.6 8.3L3.8 6.3L6.3 3.8L8.3 5.6z")
    val Info = icon("info", "M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0z", "M12 11v5M12 8h.01")
    val Close = icon("close", "M6 6l12 12M18 6L6 18")
    val Minimize = icon("minimize", "M5 12h14")
    val Warning = icon("warning", "M12 9v4M12 17h.01", "M10.3 3.9L1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z")
    val Down = icon("down", "M12 5v14M6 13l6 6 6-6", width = 2.5f)
    val Download = icon("download", "M12 4v12M7 11l5 5 5-5M5 20h14", width = 2.5f)
    val Lock = icon("lock", "M7 11h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z", "M8 11V7a4 4 0 0 1 8 0v4")
    val Play = icon("play", "M8 5v14l11-7z", filled = true)
    val Pause = icon("pause", "M7 5h4v14H7zM13 5h4v14h-4z", filled = true)
    val Share = icon("share", "M4 12v7a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-7", "M16 6l-4-4-4 4", "M12 2v13")
    val More = icon("more", "M12 4a1.75 1.75 0 1 1 0 3.5a1.75 1.75 0 1 1 0-3.5z" +
        "M12 10.25a1.75 1.75 0 1 1 0 3.5a1.75 1.75 0 1 1 0-3.5zM12 16.5a1.75 1.75 0 1 1 0 3.5a1.75 1.75 0 1 1 0-3.5z", filled = true)
    val Layers = icon("layers", "M12 3l9 5-9 5-9-5z", "M3 13l9 5 9-5")
    val Search = icon("search", "M11 4a7 7 0 1 1 0 14a7 7 0 1 1 0-14z", "M20 20l-4-4")
    val Ears = icon("ears", "M3 14v-2a9 9 0 0 1 18 0v2", "M3 14h3v6H3z", "M18 14h3v6h-3z")
    /** Sound bars: the recording made text. */
    val Transcribe = icon("transcribe", "M2 10v4M6 6v12M10 3v18M14 8v8M18 5v14M22 10v4")
    /** Two languages: a translation. */
    val Translate = icon("translate", "M5 8l6 6", "M4 14l6-6 2-3", "M2 5h12", "M7 2h1", "M22 22l-5-10-5 10", "M14 18h6")
    val Chevron = icon("chevron", "M9 6l6 6-6 6")
    val Trash = icon("trash", "M4 7h16M10 11v6M14 11v6", "M6 7l1 13h10l1-13", "M9 7V4h6v3")
    val Wave = icon("wave", "M4 12h2M9 12h2M14 12h2M19 12h1")
    val Stop = icon("stop", "M6 6h12v12H6z", filled = true)
    val Speaker = icon("speaker", "M11 5L6 9H3v6h3l5 4z", "M15.5 8.5a5 5 0 0 1 0 7")
    /** The loudspeaker: the speaker with a second wave. */
    val Loud = icon("loud", "M11 5L6 9H3v6h3l5 4z", "M15.5 8.5a5 5 0 0 1 0 7M18.5 5.5a9 9 0 0 1 0 13")
    val SpeakerOff = icon("speaker-off", "M11 5L6 9H3v6h3l5 4z", "M16 9.5l5 5M21 9.5l-5 5")
    val MicOff = icon("mic-off", "M9 5.500a3 3 0 0 1 6 .5v5M15 13a3 3 0 0 1-6-1V9", "M19 11a7 7 0 0 1-1 3.600M15.800 16.900A7 7 0 0 1 5 11M12 18v3", "M4 3l16 18")
    val Keypad = icon("keypad", listOf(5f, 11.5f, 18f).joinToString("") { y -> listOf(6f, 12f, 18f).joinToString("") { x ->
        "M${x - 1.8f} ${y}a1.8 1.8 0 1 1 3.6 0a1.8 1.8 0 1 1-3.6 0z" } }, filled = true)
    val HangUp = icon("hang-up", "M1.5 14.5c0-1.8.7-3.2 2-4.2C5.9 8.5 8.9 7.6 12 7.6s6.1.9 8.5 2.7c1.3 1 2 2.4 2 4.2l-.3 1.7-5.2-.6-.6-3.1a14 14 0 0 0-8.8 0l-.6 3.1-5.2.6z", filled = true)
    val Person = icon("person", "M12 4a4 4 0 1 1 0 8a4 4 0 1 1 0-8z", "M4.500 21a7.500 7.500 0 0 1 15 0")
    val Mobile = icon("mobile", "M8 2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z", "M11 18h2")
    val CaretDown = icon("caret", "M6 9l6 6 6-6")
    val Phone = icon("phone", "M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2")
    val Doc = icon("doc", "M14 3H6a1 1 0 0 0-1 1v16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1V8z", "M14 3v5h5", "M9 13h6M9 17h6")
    val Pencil = icon("pencil", "M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4")
}
