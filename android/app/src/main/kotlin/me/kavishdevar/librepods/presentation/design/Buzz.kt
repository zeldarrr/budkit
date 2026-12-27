package me.kavishdevar.librepods.presentation.design

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import me.kavishdevar.librepods.data.app.HapticLevel

private const val TAG = "Buzz"

/** What a vibration means. Each one is meant to be told apart without looking. */
enum class Feel {
    /** A notch going by under the finger. */
    TICK,
    TAP,
    ON,
    OFF,

    /** Something reached the end of its travel. */
    LIMIT,

    /** A bigger decision than a tap. */
    CONFIRM,
    DONE,
    FAIL
}

/** Plays a [Feel], as strong as the user wants it. It does nothing in the windows shown over other apps. */
val LocalBuzz: ProvidableCompositionLocal<(Feel) -> Unit> = staticCompositionLocalOf { {} }

/** What to do on a tap, felt under the finger. */
@Composable
fun buzzing(feel: Feel = Feel.TAP, onClick: () -> Unit): () -> Unit {
    val buzz = LocalBuzz.current
    return {
        buzz(feel)
        onClick()
    }
}

/** Gives [content] the vibrations of the app, also for what Compose does by itself, like a long press. */
@Composable
internal fun ProvideBuzz(level: HapticLevel, content: @Composable () -> Unit) {
    val context = LocalContext.current
    // null in the windows shown over other apps, which must not surprise who is doing something else
    val isInApp = LocalActivity.current != null
    val buzz = remember(context, level) { Buzz(context, level) }
    val play = remember(buzz) { buzz::play }

    when {
        isInApp -> CompositionLocalProvider(LocalBuzz provides play, LocalHapticFeedback provides buzz, content = content)
        level == HapticLevel.Off -> CompositionLocalProvider(LocalHapticFeedback provides NoHaptics, content = content)
        else -> content()
    }
}

private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {}
}

/**
 * Vibrations driven straight at the motor.
 *
 * The system's ready-made ones ([android.view.HapticFeedbackConstants]) are tuned to go unnoticed: 20 to 50 ms at a low
 * scale. Playing the motor's own primitives at full scale, with a [Composition.PRIMITIVE_THUD] underneath, is what gives
 * them punch.
 *
 * Sent as touch feedback, so the strength chosen in the system's settings still applies on top, and so does turning
 * touch vibrations off there.
 */
private class Buzz(context: Context, private val level: HapticLevel) : HapticFeedback {
    /** A primitive, its strength, and the pause before it in milliseconds. */
    private class Beat(val primitive: Int, val scale: Float, val after: Int = 0)

    private val vibrator: Vibrator? by lazy {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator?.takeIf { it.hasVibrator() }
    }
    private val effects = mutableMapOf<Feel, VibrationEffect>()

    fun play(feel: Feel) {
        if (level == HapticLevel.Off) return
        val vibrator = vibrator ?: return
        try {
            vibrator.vibrate(effects.getOrPut(feel) { effect(vibrator, feel) }, TOUCH)
        } catch (e: RuntimeException) {
            // some phones announce primitives that they then refuse
            Log.w(TAG, "couldn't vibrate for $feel", e)
        }
    }

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = play(
        when (hapticFeedbackType) {
            HapticFeedbackType.LongPress, HapticFeedbackType.Confirm -> Feel.CONFIRM
            HapticFeedbackType.Reject -> Feel.FAIL
            HapticFeedbackType.ToggleOn -> Feel.ON
            HapticFeedbackType.ToggleOff -> Feel.OFF
            HapticFeedbackType.TextHandleMove, HapticFeedbackType.SegmentTick,
            HapticFeedbackType.SegmentFrequentTick -> Feel.TICK
            HapticFeedbackType.GestureThresholdActivate -> Feel.LIMIT
            else -> Feel.TAP
        }
    )

    private fun effect(vibrator: Vibrator, feel: Feel): VibrationEffect {
        val isStrong = level == HapticLevel.Strong
        // A failure is the one that must feel like a buzzer rather than a knock.
        if (feel == Feel.FAIL && vibrator.hasAmplitudeControl()) {
            val peak = if (isStrong) 255 else 90
            return VibrationEffect.createWaveform(
                longArrayOf(0, 70, 55, 70, 55, 150),
                intArrayOf(0, peak, 0, peak, 0, peak),
                -1
            )
        }
        // The thud is what makes it strong; without it the same rhythm stays light.
        val beats = beats(feel).filter { isStrong || it.primitive != Composition.PRIMITIVE_THUD }
        if (beats.all { vibrator.areAllPrimitivesSupported(it.primitive) }) {
            val composition = VibrationEffect.startComposition()
            beats.forEach { composition.addPrimitive(it.primitive, if (isStrong) it.scale else it.scale * LIGHT_SCALE, it.after) }
            return composition.compose()
        }
        return VibrationEffect.createPredefined(
            when {
                feel == Feel.TICK -> VibrationEffect.EFFECT_TICK
                feel == Feel.DONE -> VibrationEffect.EFFECT_DOUBLE_CLICK
                isStrong -> VibrationEffect.EFFECT_HEAVY_CLICK
                else -> VibrationEffect.EFFECT_CLICK
            }
        )
    }

    private fun beats(feel: Feel): List<Beat> = when (feel) {
        // No thud: it lasts 300 ms and a slider sends ten of these a second.
        Feel.TICK -> listOf(Beat(Composition.PRIMITIVE_TICK, 0.9f))
        Feel.TAP -> listOf(Beat(Composition.PRIMITIVE_CLICK, 1f))
        Feel.ON -> listOf(Beat(Composition.PRIMITIVE_TICK, 0.6f), Beat(Composition.PRIMITIVE_CLICK, 1f, 45))
        Feel.OFF -> listOf(Beat(Composition.PRIMITIVE_CLICK, 1f), Beat(Composition.PRIMITIVE_TICK, 0.5f, 45))
        Feel.LIMIT -> listOf(Beat(Composition.PRIMITIVE_CLICK, 1f), Beat(Composition.PRIMITIVE_THUD, 0.5f))
        Feel.CONFIRM -> listOf(Beat(Composition.PRIMITIVE_CLICK, 1f), Beat(Composition.PRIMITIVE_THUD, 0.8f, 20))
        Feel.DONE -> listOf(
            Beat(Composition.PRIMITIVE_CLICK, 1f),
            Beat(Composition.PRIMITIVE_CLICK, 1f, 80),
            Beat(Composition.PRIMITIVE_THUD, 1f, 50)
        )
        // Only where the motor has no amplitude control.
        Feel.FAIL -> listOf(
            Beat(Composition.PRIMITIVE_CLICK, 1f),
            Beat(Composition.PRIMITIVE_CLICK, 1f, 60),
            Beat(Composition.PRIMITIVE_CLICK, 1f, 60)
        )
    }

    private companion object {
        const val LIGHT_SCALE = 0.45f
        val TOUCH: VibrationAttributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
    }
}
