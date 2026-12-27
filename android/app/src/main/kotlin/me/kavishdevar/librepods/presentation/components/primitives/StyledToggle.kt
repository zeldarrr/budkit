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

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.roundedShape

@Composable
fun StyledToggle(
    modifier: Modifier = Modifier,
    title: String? = null,
    label: String,
    description: String? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    header: Boolean = false,
    colors: ListItemColors = styledToggleColors(header),
    leadingContent: (@Composable () -> Unit)? = null
) {
    Column {
        title?.let { StyledSectionTitle(it) }
        StyledToggleContent(
            modifier = modifier.fillMaxWidth(),
            label = label,
            description = description,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            index = 0,
            count = 1,
            header = header,
            colors = colors,
            leadingContent = leadingContent
        )
    }
}

@Composable
fun StyledListScope.styledToggle(
    modifier: Modifier = Modifier,
    label: String,
    description: String? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    colors: ListItemColors = styledToggleColors(),
    leadingContent: (@Composable () -> Unit)? = null
) {
    item { index, count ->
        StyledToggleContent(
            modifier = modifier,
            label = label,
            description = description,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            index = index,
            count = count,
            colors = colors,
            leadingContent = leadingContent
        )
    }
}

@Composable
private fun StyledToggleContent(
    modifier: Modifier,
    label: String,
    description: String?,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    index: Int,
    count: Int,
    header: Boolean = false,
    colors: ListItemColors,
    leadingContent: (@Composable () -> Unit)?
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val compact = isCompact()

    Column(modifier = modifier) {
        SegmentedListItem(
            shapes = if (header) headerToggleShapes() else GroupedListDefaults.shapes(index, count, morphWhenSelected = false),
            checked = checked,
            onCheckedChange = {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onCheckedChange(it)
            },
            leadingContent = leadingContent,
            trailingContent = {
                // the whole item can be toggled, so the switch only shows the state
                StyledSwitch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    interactionSource = interactionSource
                )
            },
            supportingContent = description?.let {
                {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            content = {
                Text(
                    text = label,
                    style = if (header) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.bodyLargeEmphasized,
                )
            },
            enabled = enabled,
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = if (header) {
                PaddingValues(horizontal = 24.dp, vertical = if (compact) 10.dp else 16.dp)
            } else GroupedListDefaults.ContentPadding,
            interactionSource = interactionSource,
            modifier = Modifier
                .heightIn(min = if (!header) GroupedListDefaults.MinItemHeight else if (compact) 64.dp else 80.dp)
                .semantics { role = Role.Switch },
            colors = colors
        )
        if (index + 1 != count) GroupedItemSeparator(colors.containerColor)
    }
}

/** The main toggle of a screen is rounder than the others, and gets smaller corners while it is pressed. */
@Composable
private fun headerToggleShapes(): ListItemShapes {
    val defaults = ListItemDefaults.shapes()
    val shape = roundedShape(40.dp)
    val pressedShape = roundedShape(20.dp)
    return remember(defaults, shape, pressedShape) {
        defaults.copy(
            shape = shape,
            selectedShape = shape,
            pressedShape = pressedShape,
            focusedShape = pressedShape,
            hoveredShape = shape
        )
    }
}

@Preview(name = "List")
@Composable
fun StyledToggleListPreview() {
    val checked = remember { mutableStateOf(false) }
    LibrePodsTheme {
        StyledList {
            styledToggle(
                label = "Toggle in a list",
                checked = checked.value,
                onCheckedChange = { checked.value = !checked.value }
            )
        }
    }
}

@Preview(name = "Normal")
@Composable
fun StyledTogglePreview() {
    val checked = remember { mutableStateOf(false) }
    LibrePodsTheme {
        StyledToggle(
            label = "Toggle",
            description = "This is an example description for the styled toggle.",
            checked = checked.value,
            onCheckedChange = { checked.value = !checked.value }
        )
    }
}
