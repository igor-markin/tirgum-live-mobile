package app.tirgumlive.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import kotlin.math.hypot

/** A soft light on the backdrop: its centre as a part of the screen, its colour there; it fades to nothing at [LIGHT]. */
class Light(val x: Float, val y: Float, val color: Color)

private val LIGHT = 330.dp

fun DrawScope.drawBackdrop(p: Palette) {
    drawRect(p.bg)
    for (l in p.lights) {
        val at = Offset(l.x * size.width, l.y * size.height)
        drawCircle(Brush.radialGradient(listOf(l.color, l.color.copy(alpha = 0f)), at, LIGHT.toPx()), LIGHT.toPx(), at)
    }
}

/** The backdrop's colour at a point of a [width] × [height] dp screen, for the contrast test: the same sum as [drawBackdrop]. */
fun backdropAt(p: Palette, x: Float, y: Float, width: Float, height: Float): Color = p.lights.fold(p.bg) { under, l ->
    val a = (1f - hypot(x - l.x * width, y - l.y * height) / LIGHT.value).coerceIn(0f, 1f)
    over(l.color.copy(alpha = a), under)
}

/** [top] laid over an opaque colour, as the screen mixes them. */
fun over(top: Color, under: Color) = Color(top.red * top.alpha + under.red * (1 - top.alpha), top.green * top.alpha + under.green * (1 - top.alpha),
    top.blue * top.alpha + under.blue * (1 - top.alpha))

/** What lies under the glass bars of one screen: drawn once into [layer], which the bars draw again, blurred. */
@Stable
class Glass(internal val layer: GraphicsLayer) {
    internal var at by mutableStateOf(Offset.Zero)
    /** Reads what moves under the bars (a list's layout, a scroll): they are blurred anew only when it changes, so a still screen costs nothing. */
    var moves: () -> Any? by mutableStateOf({ null })
    private var turns by mutableIntStateOf(0)
    /** A change the layout does not show, such as a card getting paler. */
    fun touch() { turns++ }
    internal fun watch() { moves(); turns }
}

val LocalGlass = staticCompositionLocalOf<Glass?> { null }

private val BLUR = 30.dp

private fun blur(d: Density): androidx.compose.ui.graphics.RenderEffect {
    val r = with(d) { BLUR.toPx() }
    return RenderEffect.createChainEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.6f) })),
        RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP)).asComposeRenderEffect()
}

/** A glass bar: what the screen shows under it, blurred, a tint and a thin edge. Without a [LocalGlass] the tint alone. Touches stop at it. */
@Composable
fun Modifier.glassBar(shape: Shape): Modifier {
    val p = LocalPalette.current
    val glass = LocalGlass.current ?: return clip(shape).background(p.surface).border(1.dp, p.edge, shape)
    val density = LocalDensity.current
    val own = rememberGraphicsLayer()
    val effect = remember(density) { blur(density) }
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }
        .graphicsLayer { this.shape = shape; clip = true }      // its own layer: the list below is not drawn again for the bar's sake
        .drawBehind {
            // a picture drawn without the graphics chip (a screenshot test) has no blur: the bar lets nothing through
            if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@drawBehind drawRect(p.sheet)
            glass.watch()
            own.renderEffect = effect
            own.record(density, layoutDirection, size.toIntSize()) { translate(glass.at.x - at.x, glass.at.y - at.y) { drawLayer(glass.layer) } }
            drawLayer(own)
            drawRect(p.bar)
        }
        .border(1.dp, p.edge, shape)
        .pointerInput(Unit) {}
}

/**
 * A screen whose [body] goes on under the glass bars: it gets their heights as padding, so nothing rests under a bar, but it scrolls there.
 */
@Composable
fun GlassScreen(top: @Composable ColumnScope.() -> Unit, bottom: @Composable ColumnScope.() -> Unit = {}, body: @Composable (PaddingValues) -> Unit) {
    val p = LocalPalette.current
    val layer = rememberGraphicsLayer()
    val glass = remember(layer) { Glass(layer) }
    val plain = LocalDensity.current
    CompositionLocalProvider(LocalGlass provides glass) {
        Scaffold(containerColor = Color.Transparent, contentColor = p.text, contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                // the clock and the battery of the phone stay readable over the cards
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(p.bg.copy(alpha = .9f), p.bg.copy(alpha = 0f)))).statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), content = top)
            },
            bottomBar = {
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(p.bg.copy(alpha = 0f), p.bg.copy(alpha = .9f)))).navigationBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp), content = bottom)
            }) { bars ->
            Box(Modifier.fillMaxSize().onGloballyPositioned { glass.at = it.positionInRoot() }.drawWithContent {
                if (!drawContext.canvas.nativeCanvas.isHardwareAccelerated) return@drawWithContent drawContent()
                // the scope turned to the layer's canvas by hand: its own `record` ends in a ring here, where each density asks the other
                val screen = this@drawWithContent
                layer.record(plain, layoutDirection, size.toIntSize()) {
                    screen.draw(plain, layoutDirection, drawContext.canvas, size, layer) { drawBackdrop(p); screen.drawContent() }
                }
                drawLayer(layer)
            }) { body(bars) }
        }
    }
}

/** The bars' and the cards' corners. */
val BarShape = RoundedCornerShape(29.dp)
val KeysShape = RoundedCornerShape(34.dp)
val CardShape = RoundedCornerShape(24.dp)
