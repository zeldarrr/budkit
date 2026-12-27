/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.presentation.components.primitives

import android.annotation.SuppressLint
import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.material3.TwoRowsTopAppBar
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.navigation.LocalCanGoBack
import me.kavishdevar.librepods.presentation.navigation.LocalIsCurrentEntry
import me.kavishdevar.librepods.presentation.navigation.LocalSharedTransitionScope
import me.kavishdevar.librepods.presentation.navigation.LocalTransitionProgress

/**
 * A screen with a title. The content has to leave room for the title and for the navigation bar with
 * the paddings it gets, inside of its scrolling container.
 *
 * @param collapsingTopBar whether the title starts large and shrinks while the content scrolls, in
 * the Material rendering. Turn it off if the screen as a whole doesn't scroll.
 * @param liveContent whether the content never stops moving. Blurring it again for each frame is too slow.
 */
@Composable
fun StyledScaffold(
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    title: String,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable (hazeInput: HazeInput) -> Unit> = emptyList(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    collapsingTopBar: Boolean = true,
    liveContent: Boolean = false,
    content: @Composable BoxScope.(topPadding: Dp, bottomPadding: Dp) -> Unit
) {
    val design = LocalDesign.current

    val hazeState = rememberHazeState()

    when (design.system) {
        DesignSystem.Material -> {
            MaterialScaffold(
                modifier = modifier,
                visible = visible,
                title = title,
                navigateBack = navigateBack,
                actionButtons = actionButtons,
                snackbarHostState = snackbarHostState,
                collapsingTopBar = collapsingTopBar,
                liveContent = liveContent,
                hazeState = hazeState,
                content = content
            )
        }
        DesignSystem.Apple -> {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { paddingValues ->
                val topPadding = paddingValues.calculateTopPadding()
                val bottomPadding = paddingValues.calculateBottomPadding()
                val startPadding = paddingValues.calculateLeftPadding(LocalLayoutDirection.current)
                val endPadding = paddingValues.calculateRightPadding(LocalLayoutDirection.current)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = startPadding, end = endPadding)
                ) {
                    val density = LocalDensity.current
                    val screenWidthPx = with(density) {
                        LocalWindowInfo.current.containerDpSize.width.toPx()
                    }

                    val isCurrentEntry = LocalIsCurrentEntry.current
                    val transitionProgress = LocalTransitionProgress.current
                    var sharedTransitionScope = LocalSharedTransitionScope.current

                    val isTransitioning by remember(transitionProgress) { derivedStateOf { transitionProgress() != 0f } }
                    val showBackButton = if (isTransitioning) !isCurrentEntry else navigateBack != null

                    @SuppressLint("UnusedSharedTransitionModifierParameter")
                    if (sharedTransitionScope == null) {
                        SharedTransitionScope {
                            sharedTransitionScope = this
                        }
                    }

                    sharedTransitionScope = sharedTransitionScope!!


                    with(sharedTransitionScope) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .renderInSharedTransitionScopeOverlay(
                                    zIndexInOverlay = 1f,
                                    renderInOverlay = { isTransitioning }
                                )
                                .hazeSource(hazeState)
                        )
                    }

                    if (showBackButton) {
                        with(sharedTransitionScope) {
                            Box(
                                modifier = Modifier
                                    .zIndex(3f)
                                    .padding(top = topPadding, start = 8.dp)
                                    .align(Alignment.TopStart)
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitFirstDown(requireUnconsumed = false)

                                                do {
                                                    val event = awaitPointerEvent()

                                                    event.changes.forEach { change ->
                                                        change.consume()
                                                    }
                                                } while (event.changes.any { it.pressed })
                                            }
                                        }
                                    }
                                    .renderInSharedTransitionScopeOverlay(
                                        zIndexInOverlay = 3f,
                                        renderInOverlay = {
                                            !isCurrentEntry && isTransitioning
                                        }
                                    )
                                    .graphicsLayer { // AI generated
                                        val transition = transitionProgress()
                                        if (!isCurrentEntry && transition < 0f) {
                                            val progress = (-transition).coerceIn(0f, 1f)

                                            translationX = (screenWidthPx / 3f) * (1f - progress)

                                            if (navigateBack == null) {
                                                val eased = progress * progress * (3f - 2f * progress)

                                                val scale = 1f - 0.18f * eased
                                                scaleX = scale
                                                scaleY = scale

                                                alpha = 1f - 0.28f * eased

                                                val blur = 8f * progress
                                                renderEffect = RenderEffect.createBlurEffect(
                                                    blur,
                                                    blur,
                                                    Shader.TileMode.DECAL
                                                ).asComposeRenderEffect()
                                            }
                                        }
                                    }
                            ) {
                                StyledIconButton(
                                    onClick = { navigateBack?.invoke() },
                                    hazeInput = HazeInput.Sources(hazeState)
                                ) {
                                    Icon(
                                        imageVector = LocalIcons.current.ArrowBack,
                                        contentDescription = stringResource(R.string.back),
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onBackground,
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = visible,
                        enter = fadeIn() + scaleIn(
                            initialScale = 0f,
                            animationSpec = tween()
                        ),
                        exit = fadeOut() + scaleOut(
                            targetScale = 0.5f,
                            animationSpec = tween(100)
                        ),
                        modifier = Modifier
                            .zIndex(2f)
                            .height(64.dp + topPadding)
                            .fillMaxWidth()
                    ){
                        Box(
                            modifier = Modifier
                                .hazeSource(state = hazeState, zIndex = 1f, key = "titleBar")
                                .hazeBlur(
                                    input = HazeInput.Sources(state = hazeState)
                                )
                        ) {

                            Column(modifier = Modifier.fillMaxSize()) {
                                Spacer(modifier = Modifier.height(topPadding + 12.dp))
                                Crossfade(targetState = title) {
                                    Text(
                                        text = it,
                                        style = MaterialTheme.typography.titleLarge,
                                        // the buttons are drawn over it on both sides
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 64.dp),
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = visible && actionButtons.isNotEmpty(),
                        enter = fadeIn() + scaleIn(
                            initialScale = 0f,
                            animationSpec = tween()
                        ),
                        exit = fadeOut() + scaleOut(
                            targetScale = 0.5f,
                            animationSpec = tween(100)
                        ),
                        modifier = Modifier
                            .zIndex(3f)
                            .padding(top = topPadding, end = 8.dp)
                            .align(Alignment.TopEnd)
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        awaitFirstDown(requireUnconsumed = false)

                                        do {
                                            val event = awaitPointerEvent()

                                            event.changes.forEach { change ->
                                                change.consume()
                                            }
                                        } while (event.changes.any { it.pressed })
                                    }
                                }
                            }
                    ) {
                        Row{
                            actionButtons.forEach { actionButton ->
                                actionButton(HazeInput.Sources(hazeState))
                            }
                        }
                    }

                    Box(
                        modifier = modifier
                            .hazeSource(hazeState)
                            .fillMaxSize()
                    ) {
                        content(topPadding + 64.dp, bottomPadding)
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialScaffold(
    modifier: Modifier,
    visible: Boolean,
    title: String,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable (hazeInput: HazeInput) -> Unit>,
    snackbarHostState: SnackbarHostState,
    collapsingTopBar: Boolean,
    liveContent: Boolean,
    hazeState: HazeState,
    content: @Composable BoxScope.(topPadding: Dp, bottomPadding: Dp) -> Unit
) {
    val topAppBarState = rememberTopAppBarState()
    // At the top there's nothing to blur, but it would still be done each time something moves in the content
    val isContentBelowBar by remember(topAppBarState) { derivedStateOf { topAppBarState.contentOffset < 0f } }
    val blurTopBar = LocalDesign.current.blurTopBarInMaterial && isContentBelowBar && !liveContent
    val scrollBehavior = remember(topAppBarState) { ContentFollowingScrollBehavior(topAppBarState) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        val layoutDirection = LocalLayoutDirection.current
        val largeTitle = if (collapsingTopBar) rememberLargeTitle(title) else null

        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        ) {
            Box(
                modifier = modifier
                    .then(
                        if (visible) Modifier.padding(
                            start = paddingValues.calculateStartPadding(layoutDirection),
                            end = paddingValues.calculateEndPadding(layoutDirection)
                        ) else Modifier
                    )
                    .fillMaxSize()
                    // recording the content is only worth it if something blurs it
                    .then(if (blurTopBar) Modifier.hazeSource(hazeState) else Modifier)
            ) {
                // The height of the expanded title is always reserved, whatever its current height
                // is, so scrolling neither recomposes nor remeasures the content.
                val titleHeight = if (visible) CollapsedTopBarHeight + (largeTitle?.height ?: 0.dp) else 0.dp
                content(paddingValues.calculateTopPadding() + titleHeight, paddingValues.calculateBottomPadding())
            }

            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + slideInVertically(initialOffsetY = { -it }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { -it })
            ) {
                MaterialTopBar(
                    title = title,
                    largeTitle = largeTitle,
                    navigateBack = navigateBack,
                    actionButtons = actionButtons,
                    scrollBehavior = scrollBehavior,
                    hazeInput = HazeInput.Sources(hazeState),
                    blur = blurTopBar
                )
            }
        }
    }
}

@Composable
private fun MaterialTopBar(
    title: String,
    largeTitle: LargeTitle?,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable (hazeInput: HazeInput) -> Unit>,
    scrollBehavior: TopAppBarScrollBehavior,
    hazeInput: HazeInput,
    blur: Boolean
) {
    val canGoBack = navigateBack != null && LocalCanGoBack.current
    // large text can still be read through the blur, and would mix with the title
    val veil = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = if (blur) veil else MaterialTheme.colorScheme.surface,
        scrolledContainerColor = if (blur) veil else MaterialTheme.colorScheme.surfaceContainer
    )
    val modifier = if (blur) Modifier.hazeBlur(input = hazeInput) else Modifier

    val navigationIcon = @Composable {
        if (canGoBack) {
            FilledTonalIconButton(
                onClick = { navigateBack.invoke() },
                shapes = IconButtonDefaults.shapes(
                    shape = IconButtonDefaults.mediumRoundShape,
                    pressedShape = IconButtonDefaults.mediumPressedShape
                ),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Default.ArrowBack,
                    contentDescription = stringResource(R.string.back)
                )
            }
        }
    }
    val actions = @Composable {
        Row(
            modifier = Modifier.padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            actionButtons.forEach { actionButton -> actionButton(hazeInput) }
        }
    }
    val smallTitle = @Composable {
        Crossfade(targetState = title, label = "title") {
            Text(
                text = it,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLargeEmphasized,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }

    if (largeTitle == null) {
        TopAppBar(
            title = smallTitle,
            navigationIcon = navigationIcon,
            actions = { actions() },
            expandedHeight = CollapsedTopBarHeight,
            colors = colors,
            modifier = modifier
        )
    } else {
        TwoRowsTopAppBar(
            title = { expanded ->
                if (expanded) {
                    Crossfade(targetState = title, label = "largeTitle") {
                        Text(
                            text = it,
                            style = largeTitle.style,
                            maxLines = LargeTitleMaxLines,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(
                                start = LargeTitlePadding,
                                end = LargeTitlePadding,
                                top = LargeTitleTopPadding,
                                bottom = LargeTitleBottomPadding
                            )
                        )
                    }
                } else {
                    smallTitle()
                }
            },
            navigationIcon = navigationIcon,
            actions = { actions() },
            collapsedHeight = CollapsedTopBarHeight,
            expandedHeight = CollapsedTopBarHeight + largeTitle.height,
            colors = colors,
            scrollBehavior = scrollBehavior,
            modifier = modifier
        )
    }
}

private val CollapsedTopBarHeight = 64.dp
private val LargeTitlePadding = 8.dp
private val LargeTitleTopPadding = 12.dp
private val LargeTitleBottomPadding = 20.dp

// the app bar adds 24 dp around the title, on top of the padding of the text
private val LargeTitleMargin = 24.dp + LargeTitlePadding * 2
private const val LargeTitleMaxLines = 3

@Immutable
private data class LargeTitle(
    val style: TextStyle,
    val height: Dp
)

/**
 * Picks the largest style in which [title] fits on two lines without breaking a word, and finds out
 * how much height it needs.
 */
@Composable
private fun rememberLargeTitle(title: String): LargeTitle {
    val textMeasurer = rememberTextMeasurer(cacheSize = 4)
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val insets = TopAppBarDefaults.windowInsets
    val layoutDirection = LocalLayoutDirection.current
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val horizontalInsets = insets.getLeft(density, layoutDirection) + insets.getRight(density, layoutDirection)

    return remember(textMeasurer, title, typography, density, windowWidth, horizontalInsets) {
        with(density) {
            val width = (windowWidth - horizontalInsets - LargeTitleMargin.roundToPx()).coerceAtLeast(0)
            val styles = listOf(
                typography.headlineLargeEmphasized,
                typography.headlineMediumEmphasized,
                typography.headlineSmallEmphasized
            )

            var style = styles.last()
            var layout: TextLayoutResult? = null
            for (candidate in styles) {
                val result = textMeasurer.measure(
                    text = title,
                    style = candidate,
                    maxLines = LargeTitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    constraints = Constraints(maxWidth = width)
                )
                style = candidate
                layout = result
                if (result.lineCount <= 2 && result.multiParagraph.intrinsics.minIntrinsicWidth <= width) break
            }

            LargeTitle(
                style = style,
                height = (layout?.size?.height ?: 0).toDp() + LargeTitleTopPadding + LargeTitleBottomPadding
            )
        }
    }
}

/**
 * Collapses the title at the same speed as the content scrolls, without taking anything from the
 * scroll. The top of the content is behind the title, so both move together.
 */
private class ContentFollowingScrollBehavior(
    override val state: TopAppBarState
) : TopAppBarScrollBehavior {
    // only follows the content, the bar itself can't be dragged
    override val isPinned = true
    override val snapAnimationSpec: AnimationSpec<Float>? = null
    override val flingAnimationSpec: DecayAnimationSpec<Float>? = null

    override val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y != 0f) {
                state.contentOffset += consumed.y
            } else if (available.y > 0f) {
                // The content can't go further, so this is the top. The offset is wrong if the
                // content was also scrolled by something else than a gesture.
                state.contentOffset = (state.contentOffset.coerceAtLeast(state.heightOffsetLimit) + available.y).coerceAtMost(0f)
            }
            // the state keeps this between 0 and the limit
            state.heightOffset = state.contentOffset
            return Offset.Zero
        }
    }
}
