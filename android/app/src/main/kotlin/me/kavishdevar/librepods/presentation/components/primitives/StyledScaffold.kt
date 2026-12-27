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

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.navigation.LocalCanGoBack

/**
 * A screen with a title. The content has to leave room for the title and for the navigation bar with
 * the paddings it gets, inside of its scrolling container.
 *
 * @param showTopBar without it, the content only has to leave room for the status bar
 * @param collapsingTopBar whether the title starts large and shrinks while the content scrolls. Turn it off if the
 * screen as a whole doesn't scroll.
 */
@Composable
fun StyledScaffold(
    modifier: Modifier = Modifier,
    showTopBar: Boolean = true,
    title: String,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable () -> Unit> = emptyList(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    collapsingTopBar: Boolean = true,
    content: @Composable BoxScope.(topPadding: Dp, bottomPadding: Dp) -> Unit
) = StyledScaffold(
    modifier = modifier,
    showTopBar = showTopBar,
    title = title,
    navigateBack = navigateBack,
    actionButtons = actionButtons,
    snackbarHostState = snackbarHostState,
    collapsingTopBar = collapsingTopBar,
    fit = null,
    content = content
)

/** @param fit makes the title small when the content would fit in the screen without the large one */
@Composable
internal fun StyledScaffold(
    modifier: Modifier,
    showTopBar: Boolean,
    title: String,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable () -> Unit>,
    snackbarHostState: SnackbarHostState,
    collapsingTopBar: Boolean,
    fit: PageFit?,
    content: @Composable BoxScope.(topPadding: Dp, bottomPadding: Dp) -> Unit
) {
    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = remember(topAppBarState, fit) { ContentFollowingScrollBehavior(topAppBarState, fit) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        val layoutDirection = LocalLayoutDirection.current
        val largeTitle = if (showTopBar && collapsingTopBar && LocalLook.current.largeTitles) rememberLargeTitle(title) else null
        // The height of the expanded title is always reserved, whatever its current height
        // is, so scrolling neither recomposes nor remeasures the content.
        val largeTitleHeight = largeTitle?.height ?: 0.dp
        fit?.largeTitleHeight = with(LocalDensity.current) { largeTitleHeight.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        ) {
            Box(
                modifier = modifier
                    .padding(
                        start = paddingValues.calculateStartPadding(layoutDirection),
                        end = paddingValues.calculateEndPadding(layoutDirection)
                    )
                    .fillMaxSize()
            ) {
                val barHeight = if (showTopBar) CollapsedTopBarHeight else 0.dp
                content(
                    paddingValues.calculateTopPadding() + barHeight + largeTitleHeight,
                    paddingValues.calculateBottomPadding()
                )
            }

            if (showTopBar) {
                TopBar(
                    title = title,
                    largeTitle = largeTitle,
                    navigateBack = navigateBack,
                    actionButtons = actionButtons,
                    scrollBehavior = scrollBehavior
                )
            } else {
                // the time and the battery stay readable above what scrolls
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(paddingValues.calculateTopPadding())
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                )
            }

            if (fit != null) {
                LaunchedEffect(scrollBehavior) {
                    snapshotFlow { fit.titleCollapse * fit.largeTitleHeight }.collect { scrollBehavior.update() }
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    title: String,
    largeTitle: LargeTitle?,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable () -> Unit>,
    scrollBehavior: ContentFollowingScrollBehavior
) {
    val canGoBack = navigateBack != null && LocalCanGoBack.current
    val isContentBelow by remember(scrollBehavior) { derivedStateOf { scrollBehavior.state.contentOffset < 0f } }
    val containerColor by animateColorAsState(
        targetValue = if (isContentBelow) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "topBarContainer"
    )
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = containerColor,
        scrolledContainerColor = containerColor
    )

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
            actionButtons.forEach { actionButton -> actionButton() }
        }
    }
    val smallTitle = @Composable {
        Crossfade(targetState = title, label = "title") {
            val style = MaterialTheme.typography.titleLargeEmphasized
            Text(
                text = it,
                autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.7f, maxFontSize = style.fontSize, stepSize = 1.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = style,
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
            colors = colors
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
            scrollBehavior = scrollBehavior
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
    override val state: TopAppBarState,
    private val fit: PageFit?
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
            update()
            return Offset.Zero
        }
    }

    fun update() {
        val collapsedByFit = if (fit == null) 0f else fit.titleCollapse * fit.largeTitleHeight
        // the state keeps this between 0 and the limit
        state.heightOffset = min(state.contentOffset, -collapsedByFit)
    }
}
