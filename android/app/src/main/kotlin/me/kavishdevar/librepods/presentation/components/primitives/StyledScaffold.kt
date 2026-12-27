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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.navigation.LocalCanGoBack

/**
 * A screen with a title. The content has to leave room for the title and for the navigation bar with
 * the paddings it gets, inside of its scrolling container.
 *
 * @param showTopBar without it, the content only has to leave room for the status bar
 */
/** What the bar and the player cover at the bottom of a page, besides what Android has there. */
val LocalBarSpace = compositionLocalOf { 0.dp }

@Composable
fun StyledScaffold(
    modifier: Modifier = Modifier,
    showTopBar: Boolean = true,
    title: String,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable () -> Unit> = emptyList(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable BoxScope.(topPadding: Dp, bottomPadding: Dp) -> Unit
) {
    val contentScroll = remember { ContentScroll() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        val layoutDirection = LocalLayoutDirection.current

        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(contentScroll)
        ) {
            Box(
                modifier = modifier
                    .padding(
                        start = paddingValues.calculateStartPadding(layoutDirection),
                        end = paddingValues.calculateEndPadding(layoutDirection)
                    )
                    .fillMaxSize()
            ) {
                content(
                    paddingValues.calculateTopPadding() + if (showTopBar) TopBarHeight else 0.dp,
                    paddingValues.calculateBottomPadding() + LocalBarSpace.current
                )
            }

            if (showTopBar) {
                TopBar(
                    title = title,
                    navigateBack = navigateBack,
                    actionButtons = actionButtons,
                    contentScroll = contentScroll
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
        }
    }
}

@Composable
private fun TopBar(
    title: String,
    navigateBack: (() -> Unit)?,
    actionButtons: List<@Composable () -> Unit>,
    contentScroll: ContentScroll
) {
    val canGoBack = navigateBack != null && LocalCanGoBack.current
    val isContentBelow by remember(contentScroll) { derivedStateOf { contentScroll.offset < 0f } }
    val containerColor by animateColorAsState(
        targetValue = if (isContentBelow) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "topBarContainer"
    )

    TopAppBar(
        title = {
            Crossfade(targetState = title, label = "title") {
                val style = MaterialTheme.typography.titleLargeEmphasized
                Text(
                    text = it,
                    autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.55f, maxFontSize = style.fontSize, stepSize = 1.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = style,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        },
        navigationIcon = {
            if (canGoBack) {
                FilledTonalIconButton(
                    onClick = buzzing { navigateBack.invoke() },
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
        },
        actions = {
            Row(
                modifier = Modifier.padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                actionButtons.forEach { actionButton -> actionButton() }
            }
        },
        expandedHeight = TopBarHeight,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = containerColor,
            scrolledContainerColor = containerColor
        )
    )
}

private val TopBarHeight = 64.dp

/** Follows how far the content is scrolled, without taking anything from the scroll. */
private class ContentScroll : NestedScrollConnection {
    /** Negative when a part of the content is above the screen. */
    var offset by mutableFloatStateOf(0f)
        private set

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // When the content can't go further, this is the top. The offset is wrong if the content was also scrolled by
        // something else than a gesture.
        offset = if (consumed.y == 0f && available.y > 0f) 0f else offset + consumed.y
        return Offset.Zero
    }
}
