package me.kavishdevar.librepods.presentation.components.primitives

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.flow.MutableStateFlow
import me.kavishdevar.librepods.presentation.design.LocalLook
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * How a page that is a bit too tall is made to fit in the screen: first smaller gaps between the groups, and then smaller
 * items (isCompact()). If that isn't enough, it keeps its normal look and scrolls.
 */
@Stable
internal class PageFit(private val remembered: Remembered) {
    /** What was found the last time, so that a page opens as it will stay. */
    class Remembered {
        var isTight = false
        var isTooTall = false
    }

    var pageHeight by mutableIntStateOf(0)

    var isTight by mutableStateOf(remembered.isTight)
        private set

    // What was decided while measuring. Compose doesn't notice at once the states that are changed there, so apply() does it.
    private val wantsTight = MutableStateFlow(remembered.isTight)

    private var isTightEnough = false
    private var touchedAt: TimeMark? = null
    private var isTallFromTouch = false

    fun onTouch() {
        touchedAt = TimeSource.Monotonic.markNow()
    }

    suspend fun apply() {
        wantsTight.collect { isTight = it }
    }

    /**
     * Finds out what the page needs to fit, and returns the gap to leave between the groups.
     *
     * @param heights the ones of the groups
     * @param padding what is above and below them
     */
    fun solve(heights: IntArray, padding: Int, gap: Int, minGap: Int): Int {
        val content = heights.sum()
        fun height(gap: Int) = padding + content + gaps(heights, gap)

        val solved = when {
            height(gap) <= pageHeight -> gap
            height(minGap) <= pageHeight -> largestGap(gap, minGap, ::height)
            else -> {
                val missing = height(minGap) - pageHeight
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

    private inline fun largestGap(gap: Int, minGap: Int, height: (Int) -> Int): Int =
        (gap downTo minGap).firstOrNull { height(it) <= pageHeight } ?: minGap

    companion object {
        /** How much of the height of its content a page can lose when it gets tight. */
        private const val MAX_TIGHTENING = 0.3f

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
    return remember(page, key, look.compact, look.textScale, window, density.density, density.fontScale) {
        PageFit(rememberedFits.getOrPut(listOf(page, key, look.compact, look.textScale, window, density.density, density.fontScale)) { PageFit.Remembered() })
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

        val height = top + heights.sum() + PageFit.gaps(heights, solvedGap) + bottom
        layout(constraints.maxWidth, max(height, constraints.minHeight)) {
            var y = top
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
