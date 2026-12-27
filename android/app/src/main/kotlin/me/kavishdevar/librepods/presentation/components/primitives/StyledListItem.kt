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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.presentation.icons.MaterialIcons

@Composable
fun StyledListItem(
    modifier: Modifier = Modifier,
    title: String? = null,
    onClick: (() -> Unit)?,
    content: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    index: Int = 0,
    count: Int = 1,
    colors: ListItemColors = styledListItemColors()
) {
    Column {
        title?.let { StyledSectionTitle(it) }
        Column(modifier = modifier.fillMaxWidth()) {
            StyledListItemContent(
                onClick = onClick,
                content = content,
                supportingContent = supportingContent,
                enabled = enabled,
                index = index,
                count = count,
                leadingContent = leadingContent,
                trailingContent = trailingContent,
                colors = colors
            )
        }
    }
}

@Composable
fun StyledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    title: String? = null,
    contentText: String,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    index: Int = 0,
    count: Int = 1,
    colors: ListItemColors = styledListItemColors()
) {
    StyledListItem(
        modifier = modifier,
        title = title,
        onClick = onClick,
        content = { StyledListItemLabel(contentText) },
        supportingContent = null,
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        index = index,
        count = count,
        colors = colors
    )
}

@Composable
fun StyledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    title: String? = null,
    contentText: String,
    supportingContent: @Composable () -> Unit,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    index: Int = 0,
    count: Int = 1,
    colors: ListItemColors = styledListItemColors()
) {
    StyledListItem(
        modifier = modifier,
        title = title,
        onClick = onClick,
        content = { StyledListItemLabel(contentText) },
        supportingContent = supportingContent,
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        index = index,
        count = count,
        colors = colors
    )
}

@Composable
fun StyledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    title: String? = null,
    contentText: String,
    supportingText: String? = null,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    index: Int = 0,
    count: Int = 1,
    colors: ListItemColors = styledListItemColors()
) {
    StyledListItem(
        modifier = modifier,
        title = title,
        onClick = onClick,
        content = { StyledListItemLabel(contentText) },
        supportingContent = supportingText?.let {
            { StyledListItemSupportingText(it) }
        },
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        index = index,
        count = count,
        colors = colors
    )
}

@Composable
fun StyledListScope.styledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentText: String,
    enabled: Boolean = onClick != null,
    selected: Boolean? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = styledListItemColors()
) {
    item { index, count ->
        StyledListItemContent(
            onClick = onClick,
            content = { StyledListItemLabel(contentText) },
            enabled = enabled,
            index = index,
            count = count,
            modifier = modifier,
            selected = selected,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            colors = colors
        )
    }
}

@Composable
fun StyledListScope.styledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = onClick != null,
    selected: Boolean? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = styledListItemColors()
) {
    item { index, count ->
        StyledListItemContent(
            onClick = onClick,
            content = content,
            supportingContent = supportingContent,
            enabled = enabled,
            index = index,
            count = count,
            modifier = modifier,
            selected = selected,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            colors = colors
        )
    }
}

@Composable
fun StyledListScope.styledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentText: String,
    supportingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = onClick != null,
    selected: Boolean? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = styledListItemColors()
) {
    item { index, count ->
        StyledListItemContent(
            onClick = onClick,
            content = { StyledListItemLabel(contentText) },
            supportingContent = supportingContent,
            enabled = enabled,
            index = index,
            count = count,
            modifier = modifier,
            selected = selected,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            colors = colors
        )
    }
}

@Composable
fun StyledListScope.styledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentText: String,
    supportingText: String? = null,
    enabled: Boolean = onClick != null,
    selected: Boolean? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = styledListItemColors()
) {
    item { index, count ->
        StyledListItemContent(
            onClick = onClick,
            content = { StyledListItemLabel(contentText) },
            supportingContent = supportingText?.let {
                { StyledListItemSupportingText(it) }
            },
            enabled = enabled,
            index = index,
            count = count,
            modifier = modifier,
            selected = selected,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            colors = colors
        )
    }
}

@Composable
private fun StyledListItemLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyLargeEmphasized)
}

// the list item provides the color, which depends on whether it is selected or disabled
@Composable
private fun StyledListItemSupportingText(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun StyledListItemContent(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?,
    content: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    index: Int,
    count: Int,
    selected: Boolean? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = styledListItemColors()
) {
    val haptics = LocalHapticFeedback.current

    val trailing: (@Composable () -> Unit)? = when {
        trailingContent != null -> trailingContent
        onClick == null || selected == false -> null
        else -> {
            {
                Icon(
                    imageVector = if (selected == true) MaterialIcons.Check else MaterialIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
    val itemModifier = modifier.heightIn(min = GroupedListDefaults.MinItemHeight)
    val shapes = GroupedListDefaults.shapes(index, count)
    val contentPadding = GroupedListDefaults.ContentPadding

    Column {
        when {
            onClick == null -> SegmentedListItem(
                modifier = itemModifier,
                shapes = shapes,
                leadingContent = leadingContent,
                trailingContent = trailing,
                supportingContent = supportingContent,
                content = content,
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = contentPadding,
                colors = colors
            )

            selected == null -> SegmentedListItem(
                modifier = itemModifier,
                shapes = shapes,
                onClick = onClick,
                leadingContent = leadingContent,
                trailingContent = trailing,
                supportingContent = supportingContent,
                content = content,
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = contentPadding,
                colors = colors,
                enabled = enabled
            )

            else -> SegmentedListItem(
                modifier = itemModifier,
                shapes = shapes,
                selected = selected,
                onClick = {
                    if (!selected) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onClick()
                },
                leadingContent = leadingContent,
                trailingContent = trailing,
                supportingContent = supportingContent,
                content = content,
                verticalAlignment = Alignment.CenterVertically,
                contentPadding = contentPadding,
                colors = colors,
                enabled = enabled
            )
        }
        if (index + 1 != count) GroupedItemSeparator(colors.containerColor)
    }
}
