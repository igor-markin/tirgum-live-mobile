package app.tirgumlive.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/** Text 4.5:1, icons and switches 3:1 (SI 5568 = WCAG 2.0 AA), on every fill, wherever on the backdrop it may be. */
class ContrastTest {
    private fun ratio(a: Color, b: Color) = (max(a.luminance(), b.luminance()) + .05f) / (min(a.luminance(), b.luminance()) + .05f)

    /** The backdrop below the top bar, at every 12 dp of a phone's screen. */
    private fun backdrops(p: Palette) = sequence { for (y in 100..915 step 12) for (x in 0..412 step 12) yield(backdropAt(p, x.toFloat(), y.toFloat(), 412f, 915f)) }

    private fun check(name: String, p: Palette) {
        val none = Color.Transparent
        val pairs = listOf(
            Triple("text", p.text, listOf(none, p.surface, p.surfaceHigh, p.secondaryBox)),
            Triple("muted", p.muted, listOf(none, p.surface, p.surfaceHigh)),
            Triple("primary", p.primary, listOf(none, p.surface)),
            Triple("onSecondaryBox", p.onSecondaryBox, listOf(p.secondaryBox)),
        )
        val low = mutableListOf<String>()
        fun least(what: String, ink: Color, fill: Color, need: Float) {
            val r = backdrops(p).minOf { ratio(ink, over(fill, it)) }
            println("$name $what on $fill: $r")
            if (r < need) low += "$name $what on $fill: $r"
        }
        for ((what, ink, fills) in pairs) for (fill in fills) least(what, ink, fill, 4.5f)
        for (fill in listOf(none, p.surface, p.surfaceHigh)) { least("outline", p.outline, fill, 3f); least("primary as an icon", p.primary, fill, 3f) }
        for ((what, ink, fill) in listOf(Triple("onPrimary", p.onPrimary, p.primary), Triple("onPrimaryBox", p.onPrimaryBox, p.primaryBox), Triple("onWarn", p.onWarn, p.warn),
            Triple("text on a sheet", p.text, p.sheet), Triple("muted on a sheet", p.muted, p.sheet))) if (ratio(ink, fill) < 4.5f) low += "$name $what: ${ratio(ink, fill)}"
        // a bar has blurred cards under it, at worst the whole of one text or fill
        for (under in listOf(p.bg, over(p.surfaceHigh, p.lights[0].color)) + p.lights.map { it.color }) for ((what, ink) in listOf("text" to p.text, "muted" to p.muted))
            for (fill in listOf(none, p.secondaryBox)) if (what == "text" || fill == none) {
                val r = ratio(ink, over(fill, over(p.bar, under)))
                if (r < 4.5f) low += "$name $what in a bar over $under: $r"
            }
        assertTrue(low.joinToString("\n"), low.isEmpty())
    }

    @Test fun dark() = check("dark", DarkPalette)
    @Test fun light() = check("light", LightPalette)
}
