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

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.presentation.design.LocalPageIsTight
import me.kavishdevar.librepods.presentation.design.isCompact

/**
 * A page of settings: groups under each other, that scroll together.
 *
 * Having to scroll for the last few centimeters is annoying, so when the content is only a bit too tall, everything gets
 * closer until it fits: see [PageFit].
 *
 * @param fitKey when this changes, the page becomes a different one, and finds again how to fit
 */
@Composable
fun SettingsPage(
    title: String,
    navigateBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showTopBar: Boolean = true,
    actionButtons: List<@Composable () -> Unit> = emptyList(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    fitKey: Any = Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val fit = rememberPageFit(title, fitKey)
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(fit, spec) { fit.apply(spec) }

    StyledScaffold(
        modifier = modifier,
        showTopBar = showTopBar,
        title = title,
        navigateBack = navigateBack,
        actionButtons = actionButtons,
        snackbarHostState = snackbarHostState,
        collapsingTopBar = true,
        fit = fit
    ) { topPadding, bottomPadding ->
        val scrollState = rememberScrollState()
        val canScroll by remember(scrollState) { derivedStateOf { scrollState.maxValue > 0 } }
        val gap = if (isCompact()) 12.dp else 16.dp

        CompositionLocalProvider(LocalPageIsTight provides fit.isTight) {
            FittingColumn(
                fit = fit,
                topPadding = topPadding,
                bottomPadding = bottomPadding,
                gap = gap,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(fit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                fit.onTouch()
                            }
                        }
                    }
                    .layout { measurable, constraints ->
                        fit.pageHeight = constraints.maxHeight
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .verticalScroll(scrollState, enabled = canScroll)
                    .padding(horizontal = 16.dp),
                content = content
            )
        }
    }
}
