package me.kavishdevar.librepods.presentation.components.primitives

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measured
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.presentation.design.LocalLook
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * How a page that is a bit too tall is made to fit in the screen. In this order: smaller gaps between the groups, a small
 * title, and then smaller items (isCompact()). If that isn't enough, it keeps its normal look and scrolls.
 */
@Stable
internal class PageFit(private val remembered: Remembered) {
    /** What was found the last time, so that a page opens as it will stay. */
    class Remembered {
        var isTight = false
        var isTitleSmall = false
        var isTooTall = false
    }

    var pageHeight by mutableIntStateOf(0)
    var largeTitleHeight by mutableFloatStateOf(0f)

    var isTight by mutableStateOf(remembered.isTight)
        private set

    /** 1 when the title is small. */
    var titleCollapse by mutableFloatStateOf(if (remembered.isTitleSmall) 1f else 0f)
        private set

    // What was decided while measuring. Compose doesn't notice at once the states that are changed there, so apply() does it.
    private val wantsTight = MutableStateFlow(remembered.isTight)
    private val wantsSmallTitle = MutableStateFlow(remembered.isTitleSmall)

    private var isTightEnough = false
    private var openedAt: TimeMark? = null
    private var touchedAt: TimeMark? = null
    private var isTallFromTouch = false

    /** The title is only animated once the page is open. */
    private val isOpening get() = openedAt?.let { it.elapsedNow() < OPENING_DURATION } ?: true

    fun onTouch() {
        touchedAt = TimeSource.Monotonic.markNow()
    }

    suspend fun apply(spec: AnimationSpec<Float>) = coroutineScope {
        launch { wantsTight.collect { isTight = it } }
        wantsSmallTitle.collectLatest { isSmall ->
            val target = if (isSmall) 1f else 0f
            when {
                titleCollapse == target -> {}
                isOpening -> titleCollapse = target
                else -> animate(titleCollapse, target, animationSpec = spec) { value, _ -> titleCollapse = value }
            }
        }
    }

    /** How much higher the content is than with the large title. */
    fun offset(): Int {
        val collapse = if (isOpening && wantsSmallTitle.value) 1f else titleCollapse
        return (collapse * largeTitleHeight).roundToInt()
    }

    /**
     * Finds out what the page needs to fit, and returns the gap to leave between the groups.
     *
     * @param heights the ones of the groups
     * @param padding what is above and below them, with the large title
     */
    fun solve(heights: IntArray, padding: Int, gap: Int, minGap: Int): Int {
        if (openedAt == null) openedAt = TimeSource.Monotonic.markNow()
        val content = heights.sum()
        fun height(gap: Int) = padding + content + gaps(heights, gap)

        val smallTitleHeight = pageHeight + largeTitleHeight.roundToInt()
        val solved = when {
            height(gap) <= pageHeight -> gap.also { setTitle(small = false) }
            height(minGap) <= pageHeight -> largestGap(pageHeight, gap, minGap, ::height).also { setTitle(small = false) }
            height(minGap) <= smallTitleHeight -> largestGap(smallTitleHeight, gap, minGap, ::height).also { setTitle(small = true) }
            else -> {
                val missing = height(minGap) - smallTitleHeight
                // Things must not jump around when something is opened in the page. But they can be loaded at any time.
                if (touchedAt?.let { it.elapsedNow() < TOUCH_EFFECT_DURATION } == true) isTallFromTouch = true

                if (isTight && !isTightEnough) {
                    remembered.isTooTall = true
                    wantsTight.value = false
                } else if (!isTight && !isTallFromTouch && !remembered.isTooTall && missing < content * MAX_TIGHTENING) {
                    wantsTight.value = true
                }
                return gap
            }
        }
        isTallFromTouch = false
        if (isTight) isTightEnough = true
        remembered.isTight = isTight
        return solved
    }

    private fun setTitle(small: Boolean) {
        remembered.isTitleSmall = small
        wantsSmallTitle.value = small
    }

    private inline fun largestGap(available: Int, gap: Int, minGap: Int, height: (Int) -> Int): Int =
        (gap downTo minGap).firstOrNull { height(it) <= available } ?: minGap

    companion object {
        /** How much of the height of its content a page can lose when it gets tight. */
        private const val MAX_TIGHTENING = 0.3f

        private val OPENING_DURATION = 800.milliseconds
        private val TOUCH_EFFECT_DURATION = 1500.milliseconds

        /** The groups that appear or disappear bring their gap progressively. */
        fun gaps(heights: IntArray, gap: Int) = heights.sumOf { min(it, gap) } + gap
    }
}

private val rememberedFits = mutableMapOf<List<Any>, PageFit.Remembered>()

@Composable
internal fun rememberPageFit(page: String, key: Any = Unit): PageFit {
    val look = LocalLook.current
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    return remember(page, key, look, window, density.density, density.fontScale) {
        PageFit(rememberedFits.getOrPut(listOf(page, key, look, window, density.density, density.fontScale)) { PageFit.Remembered() })
    }
}

/** A column that follows what [fit] finds. */
@Composable
internal fun FittingColumn(
    fit: PageFit,
    topPadding: Dp,
    bottomPadding: Dp,
    gap: Dp,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Layout(
        content = { FittingColumnScope.content() },
        modifier = modifier
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val heights = IntArray(placeables.size) { placeables[it].height }
        val top = topPadding.roundToPx()
        val bottom = bottomPadding.roundToPx()
        val solvedGap = fit.solve(heights, top + bottom, gap.roundToPx(), MinGap.roundToPx())
        val offset = fit.offset()

        val height = top - offset + heights.sum() + PageFit.gaps(heights, solvedGap) + bottom
        layout(constraints.maxWidth, max(height, constraints.minHeight)) {
            var y = top - offset
            placeables.forEachIndexed { index, placeable ->
                y += min(solvedGap, placeable.height)
                val alignment = measurables[index].parentData as? Alignment.Horizontal ?: Alignment.Start
                placeable.place(alignment.align(placeable.width, constraints.maxWidth, layoutDirection), y)
                y += placeable.height
            }
        }
    }
}

private val MinGap = 6.dp

private object FittingColumnScope : ColumnScope {
    // the page scrolls, so there's no height to share
    override fun Modifier.weight(weight: Float, fill: Boolean): Modifier = this

    override fun Modifier.align(alignment: Alignment.Horizontal): Modifier = this then AlignmentData(alignment)

    override fun Modifier.alignBy(alignmentLine: VerticalAlignmentLine): Modifier = this

    override fun Modifier.alignBy(alignmentLineBlock: (Measured) -> Int): Modifier = this
}

private data class AlignmentData(val alignment: Alignment.Horizontal) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = alignment
}
