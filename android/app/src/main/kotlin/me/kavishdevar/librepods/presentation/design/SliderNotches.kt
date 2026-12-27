package me.kavishdevar.librepods.presentation.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.roundToInt

/** Finds out what is felt while something slides: its ends, the values that matter, and small notches in between. */
internal class SliderNotches(
    private val range: ClosedFloatingPointRange<Float>,
    private val stops: List<Float> = emptyList()
) {
    private var last: Any? = null

    /** What to play when the finger goes from [from] to [to], null if no notch went by. */
    fun feel(from: Float, to: Float): Feel? {
        // the rounding of the value must not make the same notch count twice, so it's remembered during the gesture
        val previous = last ?: notchAt(from)
        val notch = notchAt(to)
        last = notch
        return when {
            notch == previous -> null
            notch is End -> Feel.LIMIT
            notch is Stop -> Feel.TAP
            else -> Feel.TICK
        }
    }

    /** The finger is gone: the value can be changed by something else before the next gesture. */
    fun reset() {
        last = null
    }

    private fun notchAt(value: Float): Any {
        val span = range.endInclusive - range.start
        if (span <= 0f || value <= range.start) return End(isStart = true)
        if (value >= range.endInclusive) return End(isStart = false)
        val stop = stops.indexOf(value)
        return if (stop >= 0) Stop(stop) else ((value - range.start) / span * COUNT).roundToInt()
    }

    private data class End(val isStart: Boolean)
    private data class Stop(val index: Int)

    private companion object {
        /** Close enough to feel the movement, far enough to be told apart. */
        const val COUNT = 20
    }
}

@Composable
internal fun rememberSliderNotches(range: ClosedFloatingPointRange<Float>, stops: List<Float> = emptyList()): SliderNotches =
    remember(range, stops) { SliderNotches(range, stops) }
