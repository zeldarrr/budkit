package me.kavishdevar.librepods.presentation.navigation

import android.view.RoundedCorner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.MutatorMutex
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.design.LocalDesign

/** How far the previous screen is shifted while it is covered, as a part of its width. */
private const val PreviousScreenShift = 1f / 3f

private enum class Direction {
    Forward,
    Back,
    None
}

/**
 * Shows the last entry on top of the one before it, and lets the user drag it away.
 *
 * @param backStackSize size of the back stack that is being displayed
 * @param swipeEnabled whether a screen can be dismissed by dragging it from anywhere
 */
class SwipeBackSceneStrategy<T : Any>(
    private val backStackSize: () -> Int,
    private val swipeEnabled: () -> Boolean,
    private val backRequests: Channel<CompletableDeferred<Unit>>,
    private val onDismiss: () -> Unit
) : SceneStrategy<T> {

    private var shownKeys: List<Any> = emptyList()
    private var direction = Direction.None

    override fun SceneStrategyScope<T>.calculateScene(
        entries: List<NavEntry<T>>
    ): Scene<T>? {
        if (entries.isEmpty()) return null

        val keys = entries.map { it.contentKey }

        // NavDisplay also asks for the scenes below the current one, and those must not have an
        // influence on the direction. It asks again for the current one when only the entries were
        // updated: the screen is already there, so it keeps its direction.
        val isCurrentScene = entries.size == backStackSize()
        if (isCurrentScene && keys != shownKeys) {
            direction = when {
                shownKeys.isEmpty() -> Direction.None
                keys.last() in shownKeys -> Direction.Back
                else -> Direction.Forward
            }
            shownKeys = keys
        }

        return SwipeBackScene(
            entries = entries,
            previousEntries = listOfNotNull(entries.getOrNull(entries.lastIndex - 1)),
            direction = if (isCurrentScene) direction else Direction.None,
            swipeEnabled = swipeEnabled,
            backRequests = backRequests,
            onDismiss = onDismiss
        )
    }
}

private data class SwipeBackScene<T : Any>(
    override val entries: List<NavEntry<T>>,
    override val previousEntries: List<NavEntry<T>>,
    val direction: Direction,
    val swipeEnabled: () -> Boolean,
    val backRequests: Channel<CompletableDeferred<Unit>>,
    val onDismiss: () -> Unit
) : Scene<T> {
    // The same for the whole back stack. An entry is only drawn by one scene, and with a scene for
    // each screen, NavDisplay sometimes left the previous entry to one that was already gone.
    override val key: Any = SwipeBackScene::class

    override val content: @Composable () -> Unit = {
        val currentEntry = entries.last()
        key(currentEntry.contentKey) {
            SwipeBackSceneContent(
                previousEntry = previousEntries.lastOrNull(),
                currentEntry = currentEntry,
                depth = entries.size,
                direction = direction,
                swipeEnabled = swipeEnabled,
                backRequests = backRequests,
                onDismiss = onDismiss
            )
        }
    }
}

/** Position of the current screen, in pixels from its resting position. */
@Stable
private class SwipeBackState(private val width: () -> Float, entering: Boolean) {
    private val mutex = MutatorMutex()

    var offset by mutableFloatStateOf(if (entering) width() else 0f)
        private set

    /** False as soon as the user starts to dismiss the screen, even if it was still coming in. */
    var entering by mutableStateOf(entering)
        private set

    var dismissing = false
        private set

    val isMoving by derivedStateOf { offset != 0f }

    /** How much of the previous screen is visible, from 0 to 1. */
    val fraction: Float
        get() = (offset / width().coerceAtLeast(1f)).coerceIn(0f, 1f)

    val transitionProgress: () -> Float = { if (entering) fraction else -fraction }

    suspend fun enter() {
        settle(0f, 0f, EnterStiffness)
        entering = false
    }

    suspend fun cancel(velocity: Float = 0f) = settle(0f, velocity, EnterStiffness)

    suspend fun dismiss(velocity: Float = 0f) {
        dismissing = true
        entering = false
        settle(width(), velocity, DismissStiffness)
    }

    /** Stops the running animation, the screen follows the finger from now on. */
    suspend fun grab() = mutex.mutate(MutatePriority.UserInput) { entering = false }

    fun moveTo(value: Float) {
        offset = value.coerceIn(0f, width())
    }

    private suspend fun settle(target: Float, velocity: Float, stiffness: Float) {
        mutex.mutate {
            // critically damped: a bounce would show what is behind the edge of the screen
            animate(
                initialValue = offset,
                targetValue = target,
                initialVelocity = velocity,
                animationSpec = spring(stiffness = stiffness, visibilityThreshold = 1f)
            ) { value, _ -> moveTo(value) }
        }
    }

    private companion object {
        const val EnterStiffness = 550f
        const val DismissStiffness = 900f
    }
}

@Composable
private fun <T : Any> SwipeBackSceneContent(
    previousEntry: NavEntry<T>?,
    currentEntry: NavEntry<T>,
    depth: Int,
    direction: Direction,
    swipeEnabled: () -> Boolean,
    backRequests: Channel<CompletableDeferred<Unit>>,
    onDismiss: () -> Unit
) {
    val width by rememberUpdatedState(LocalWindowInfo.current.containerSize.width.toFloat())
    val scope = rememberCoroutineScope()
    val state = remember {
        SwipeBackState(width = { width }, entering = direction == Direction.Forward)
    }

    LaunchedEffect(state) {
        if (state.entering) state.enter()
    }

    val currentPreviousEntry by rememberUpdatedState(previousEntry)
    LaunchedEffect(backRequests) {
        for (completed in backRequests) {
            if (currentPreviousEntry != null) {
                state.dismiss()
                onDismiss()
                // a second tap while the screen was leaving is not meant for the next one
                while (true) backRequests.tryReceive().getOrNull()?.complete(Unit) ?: break
            }
            completed.complete(Unit)
        }
    }

    PredictiveBackHandler(enabled = previousEntry != null) { progressFlow ->
        if (!state.dismissing) state.grab()

        try {
            progressFlow.collect { backEvent ->
                if (!state.dismissing) state.moveTo(backEvent.progress * width)
            }
        } catch (e: CancellationException) {
            // the handler is cancelled together with the gesture, it can't run the animation
            if (!state.dismissing) scope.launch { state.cancel() }
            throw e
        }

        if (!state.dismissing) {
            state.dismiss()
            onDismiss()
        }
    }

    val isMaterial = LocalDesign.current.system == DesignSystem.Material
    val backgroundColor = MaterialTheme.colorScheme.surface
    val shadowColor = if (backgroundColor.luminance() > 0.5f) Color.Black else Color.Gray
    val flingVelocity = with(LocalDensity.current) { 400.dp.toPx() }
    val screenShape = rememberScreenShape(state.isMoving)

    CompositionLocalProvider(
        LocalTransitionProgress provides state.transitionProgress
    ) {
        // the box that detects the drag does not move, so the distance is the one of the finger
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    enabled = swipeEnabled() && previousEntry != null,
                    state = rememberDraggableState { delta ->
                        if (!state.dismissing) state.moveTo(state.offset + delta)
                    },
                    orientation = Orientation.Horizontal,
                    onDragStarted = { if (!state.dismissing) state.grab() },
                    onDragStopped = { velocity ->
                        if (state.dismissing) return@draggable

                        val shouldDismiss = velocity > flingVelocity ||
                                (state.fraction > 0.35f && velocity > -flingVelocity)

                        if (shouldDismiss) {
                            state.dismiss(velocity)
                            onDismiss()
                        } else {
                            state.cancel(velocity)
                        }
                    }
                )
        ) {
            if (previousEntry != null) {
                CompositionLocalProvider(
                    LocalIsCurrentEntry provides false,
                    LocalCanGoBack provides (depth > 2)
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            // it is composed to be ready for the back gesture, but there is no
                            // need to draw it while it is covered
                            .graphicsLayer { alpha = if (state.fraction == 0f) 0f else 1f }
                            .drawWithContent {
                                val hidden = 1f - state.fraction
                                val gap = size.width * PreviousScreenShift * hidden
                                drawRect(
                                    color = backgroundColor,
                                    topLeft = Offset(size.width - gap, 0f),
                                    size = Size(gap, size.height)
                                )
                                drawContent()
                                if (isMaterial) drawRect(Color.Black, alpha = 0.32f * hidden)
                            }
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = -size.width * PreviousScreenShift * (1f - state.fraction)
                                }
                        ) {
                            previousEntry.Content()
                        }
                    }
                }
            }

            CompositionLocalProvider(
                LocalIsCurrentEntry provides true,
                LocalCanGoBack provides (depth > 1)
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (previousEntry == null) {
                                // there is nothing to slide over
                                alpha = 1f - state.fraction
                                return@graphicsLayer
                            }

                            translationX = state.offset

                            // the shadow and the rounded corners are only visible while it moves
                            if (state.offset != 0f) {
                                shape = screenShape
                                clip = true
                                shadowElevation = 36.dp.toPx()
                                ambientShadowColor = shadowColor
                                spotShadowColor = shadowColor

                                if (isMaterial && !state.entering) {
                                    val scale = 1f - 0.06f * (state.fraction * 3f).coerceAtMost(1f)
                                    scaleX = scale
                                    scaleY = scale
                                }
                            }
                        }
                ) {
                    currentEntry.Content()
                }
            }
        }
    }
}

/** The shape of the display. The insets are read again when [isMoving] changes. */
@Composable
private fun rememberScreenShape(isMoving: Boolean): Shape {
    val view = LocalView.current
    return remember(view, isMoving) {
        val insets = view.rootWindowInsets
        fun radius(position: Int) = insets?.getRoundedCorner(position)?.radius?.toFloat() ?: 0f

        RoundedCornerShape(
            topStart = radius(RoundedCorner.POSITION_TOP_LEFT),
            topEnd = radius(RoundedCorner.POSITION_TOP_RIGHT),
            bottomEnd = radius(RoundedCorner.POSITION_BOTTOM_RIGHT),
            bottomStart = radius(RoundedCorner.POSITION_BOTTOM_LEFT)
        )
    }
}
