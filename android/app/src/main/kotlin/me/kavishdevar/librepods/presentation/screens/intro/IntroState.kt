package me.kavishdevar.librepods.presentation.screens.intro

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.rememberReducedMotion
import kotlin.math.abs

/** Kept outside of the page: who comes back to it doesn't have to watch everything again. */
@Composable
internal fun rememberIntroState(): IntroState {
    val context = LocalContext.current
    // who listens to the screen can't wait for a text that isn't there yet
    val isListened = remember(context) { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    val isStill = rememberReducedMotion() || isListened
    return rememberSaveable(isStill, saver = Saver(save = { it.time }, restore = { IntroState(it, isStill) })) {
        IntroState(0f, isStill)
    }
}

/** @param isStill only the end is shown */
@Stable
internal class IntroState(startsAt: Float, private val isStill: Boolean) {
    /** In seconds, see [IntroTimeline]. Only to be read while drawing. */
    var time by mutableFloatStateOf(if (isStill) IntroTimeline.REST else startsAt)
        private set

    /** How the finger turned the scene, in radians. */
    val turn = Animatable(Offset.Zero, Offset.VectorConverter)

    /** The window the scene is drawn in, and the part of it that nothing covers. */
    var window by mutableStateOf(IntSize.Zero)
    var freeTop by mutableFloatStateOf(0f)
    var freeHeight by mutableFloatStateOf(0f)

    /** Whether something was drawn. Nothing starts before. */
    var isReady by mutableStateOf(false)

    /** This phone can't draw it. The page has to do without. */
    var hasFailed by mutableStateOf(false)
        private set

    private var speed = 1f

    fun fail() {
        hasFailed = true
        time = IntroTimeline.REST
    }

    /** For who doesn't want to wait. */
    fun hurry() {
        if (time < IntroTimeline.END) speed = 4f
    }

    fun restart() {
        if (isStill || hasFailed) return
        speed = 1f
        time = 0f
    }

    /** Whether it's still going to change by itself. */
    val isPlaying by derivedStateOf { time < IntroTimeline.REST }

    /** Makes the time pass, until nothing moves anymore. */
    suspend fun play(feel: (Feel) -> Unit) {
        var last = withFrameNanos { it }
        while (isPlaying) withFrameNanos { now ->
            // floating slowly doesn't need all the frames of the fastest screens
            if (time > IntroTimeline.END && now - last < SLOW_FRAME) return@withFrameNanos
            val before = time
            // not a jump if the phone was busy
            time = (before + ((now - last) / 1e9f).coerceAtMost(0.05f) * speed).coerceAtMost(IntroTimeline.REST)
            last = now
            if (time >= IntroTimeline.END) speed = 1f
            IntroTimeline.beats.lastOrNull { (at, _) -> at > before && at <= time }?.let { (_, beat) -> feel(beat) }
        }
    }

    /** The scene follows the finger, less and less. */
    suspend fun drag(by: Offset) {
        val turned = turn.value
        turn.snapTo(
            Offset(
                turned.x + by.x * (1 - abs(turned.x) / MAX_TURN).coerceIn(0.05f, 1f),
                turned.y + by.y * (1 - abs(turned.y) / (MAX_TURN / 2)).coerceIn(0.05f, 1f)
            )
        )
    }

    /** It comes back like a spring. */
    suspend fun release() {
        turn.animateTo(Offset.Zero, spring(dampingRatio = 0.45f, stiffness = 120f, visibilityThreshold = Offset(0.001f, 0.001f)))
    }

    private companion object {
        const val SLOW_FRAME = 12_000_000L
        const val MAX_TURN = 1.3f
    }
}
