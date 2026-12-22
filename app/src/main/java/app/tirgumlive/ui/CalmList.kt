package app.tirgumlive.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The palest card, far from the bright one. */
const val PALEST = .15f
/** The card next to the bright one. */
const val NEXT = .72f
/** The open phrase at the bottom: grey, never bright. */
const val OPEN = .8f
/** Seconds a card takes to its new place. */
private const val SMOOTH_S = .7f

/** One item of [CalmList]. [bright]: it can be the bright one (a finished phrase). [shown]: false folds it away. */
class CalmItem(val key: String, val bright: Boolean, val open: Boolean = false, val shown: Boolean = true, val content: @Composable (lit: State<Float>) -> Unit)

/**
 * The key of a phrase's card. The phrase was said in the open card at the bottom, so its card goes on in that one's place on the
 * screen and the open card gets a new key below it: one card that rises, not one that goes and another that comes.
 */
class CalmKeys {
    private val keys = HashMap<Int, String>()
    private var number = 0
    private var newest = Int.MIN_VALUE
    val open get() = "open$number"

    /** [ids] of the phrases on the screen, in order; [opened]: the open card is there to be taken over. */
    fun take(ids: List<Int>, opened: Boolean): List<String> {
        // several at once (a session read back): only the last was in the open card
        val last = ids.lastOrNull()
        for (id in ids) if (id !in keys) {
            keys[id] = if (opened && id == last && id > newest) open.also { number++ } else "c$id"
        }
        if (last != null) newest = max(newest, last)
        return ids.map(keys::getValue)
    }
}

/**
 * How bright a card is: 1 the [focus] one, then paler with the distance [gap] (in heights of the list) down to [PALEST].
 */
fun brightness(focus: Boolean, gap: Float): Float =
    if (focus) 1f else max(PALEST, NEXT - (NEXT - PALEST) * min(1f, max(0f, gap) / .55f))

/**
 * The line of the list the bright card is on while it is read back: the middle, and near an end of the text that end, so that its
 * first and last cards can be bright too. [above], [below]: how much text is hidden there.
 */
fun focusLine(height: Float, above: Float, below: Float): Float {
    val middle = height / 2
    return when {
        above < middle && above <= below -> above
        below < middle -> height - below
        else -> middle
    }
}

/**
 * A spring without a swing: it starts and ends softly and goes on from where it is when its goal changes. «Animation speed» of the
 * phone's developer settings (0.5 on many phones) is taken out, or the text would run; 0 (animations off) stays: no motion.
 */
@Composable
private fun <V> calm(threshold: V? = null): FiniteAnimationSpec<V> {
    val context = LocalContext.current
    val scale = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
    val w = 5.5f / SMOOTH_S * (if (scale > 0f) scale else 1f)
    return remember(scale) { spring(Spring.DampingRatioNoBouncy, w * w, threshold) }
}

private class Place(val top: Float, val bottom: Float)

/** The height of the list that no bar covers. */
private fun LazyListLayoutInfo.open() = max(1, viewportEndOffset - afterContentPadding).toFloat()

private fun LazyListLayoutInfo.places(): Map<Any, Place> {
    // laid out from the bottom: an item's offset is the distance of its lower edge from the bottom; the bars over the list are left out
    val end = open()
    return visibleItemsInfo.associate { it.key to Place(end - it.offset - it.size, end - it.offset) }
}

/** The key of the bright card: the last finished one while the list [follow]s, else the one on [focusLine]. */
private fun LazyListLayoutInfo.bright(items: List<CalmItem>, follow: Boolean): String? {
    val can = items.filter { it.bright }
    if (follow || visibleItemsInfo.isEmpty()) return can.lastOrNull()?.key
    val height = open()
    val places = places()
    val first = visibleItemsInfo.minBy { it.index }
    val last = visibleItemsInfo.maxBy { it.index }
    val below = if (first.index == 0) max(0f, -first.offset.toFloat()) else height
    val above = if (last.index == totalItemsCount - 1) max(0f, -places.getValue(last.key).top) else height
    val y = focusLine(height, above, below)
    return can.filter { it.key in places }.minByOrNull { places.getValue(it.key).let { p -> max(max(p.top - y, y - p.bottom), 0f) } }?.key
}

/**
 * Cards that rise calmly. The list is laid out from its bottom, so while a card opens or grows, everything above it moves by the same
 * amount in the same frame, and following the last phrase needs no scrolling. One card is bright, the others pale with distance.
 */
@Composable
fun CalmList(list: LazyListState, items: List<CalmItem>, follow: Boolean, modifier: Modifier = Modifier, bars: PaddingValues = PaddingValues()) {
    val now by rememberUpdatedState(items)
    val following by rememberUpdatedState(follow)
    // what has been on the screen: it does not open again when it is scrolled back to
    val seen = remember { items.mapTo(HashSet()) { it.key } }
    val bottom = items.lastOrNull()?.key
    val was = remember { arrayOf(bottom) }
    // a new card at the bottom: stay at the bottom, where it opens from nothing
    SideEffect { if (bottom != was[0]) { was[0] = bottom; if (follow) list.requestScrollToItem(0) } }
    val glass = LocalGlass.current
    SideEffect { glass?.moves = { list.layoutInfo } }
    val focus = remember(list) { derivedStateOf { list.layoutInfo.bright(now, following) } }
    LazyColumn(modifier.fillMaxSize(), state = list, reverseLayout = true, contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = bars.calculateTopPadding(), bottom = bars.calculateBottomPadding())) {
        items(items.asReversed(), key = { it.key }) { item ->
            val shown = remember { MutableTransitionState(item.key in seen) }
            shown.targetState = item.shown
            SideEffect { seen += item.key }
            val goal by remember(item.key, item.open) {
                derivedStateOf {
                    if (item.open) return@derivedStateOf if (following) OPEN else PALEST
                    val info = list.layoutInfo
                    val places = info.places()
                    val me = places[item.key]
                    val lead = focus.value?.let { places[it] }
                    val gap = when {
                        me == null || lead == null -> 1f
                        else -> max(lead.top - me.bottom, me.top - lead.bottom) / info.open()
                    }
                    // steps of 5 %: a scroll does not compose every card in every frame
                    (brightness(item.key == focus.value, gap) * 20).roundToInt() / 20f
                }
            }
            val alpha = animateFloatAsState(goal, calm(.005f), label = "alpha")
            val lit = animateFloatAsState(if (item.bright && focus.value == item.key) 1f else 0f, calm(.005f), label = "lit")
            if (glass != null) LaunchedEffect(glass, alpha, lit) { snapshotFlow { alpha.value to lit.value }.collect { glass.touch() } }
            // never of no height: the list leaves out an empty first item for good, and the card opening at the bottom would stay below the edge
            Box(Modifier.layout { it, c -> it.measure(c).run { layout(width, max(1, height)) { place(0, 0) } } }) { AnimatedVisibility(shown, enter = expandVertically(calm(IntSize(1, 1)), Alignment.Top) + fadeIn(calm(.005f)),
                exit = shrinkVertically(calm(IntSize(1, 1)), Alignment.Top) + fadeOut(calm(.005f))) {
                Box(Modifier.fillMaxWidth().animateContentSize(calm(IntSize(1, 1)), Alignment.TopStart).padding(bottom = 10.dp).graphicsLayer {
                    this.alpha = alpha.value
                    scaleX = .97f + .03f * lit.value
                    scaleY = scaleX
                }) { item.content(lit) }
            } }
        }
    }
}
