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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.icons.richText

@Composable
fun StyledListItem(
    modifier: Modifier = Modifier,
    title: String? = null,
    onClick: (() -> Unit)?,
    content: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null,
    height: Dp = 58.dp,
    enabled: Boolean = true,
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    index: Int = 0,
    count: Int = 1,
    colors: ListItemColors = styledListItemColors()
) {
    val m3eEnabled = LocalDesign.current.system == DesignSystem.Material
    Column {
        title?.let {
            StyledSectionTitle(text = it, appleStyle = MaterialTheme.typography.bodyMediumEmphasized)
        }
        Column(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(
                    if (m3eEnabled) Modifier else Modifier
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(28.dp))
                        .clip(RoundedCornerShape(28.dp))
                )
        ) {
            StyledListItemContent(
                onClick = onClick,
                content = content,
                supportingContent = supportingContent,
                height = height,
                enabled = enabled,
                index = index,
                count = count,
                orientation = orientation,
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
    height: Dp = 58.dp,
    enabled: Boolean = true,
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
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
        height = height,
        enabled = enabled,
        orientation = orientation,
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
    height: Dp = 58.dp,
    enabled: Boolean = true,
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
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
        height = height,
        enabled = enabled,
        orientation = orientation,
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
    height: Dp = 58.dp,
    enabled: Boolean = true,
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    index: Int = 0,
    count: Int = 1,
    colors: ListItemColors = styledListItemColors()
) {
    val supportingBelow = supportingText != null && LocalDesign.current.system == DesignSystem.Apple && orientation == StyledListItemOrientation.Vertical
    Column {
        StyledListItem(
            modifier = modifier,
            title = title,
            onClick = onClick,
            content = { StyledListItemLabel(contentText) },
            supportingContent = if (supportingText != null && !supportingBelow) {
                { StyledListItemSupportingText(supportingText, orientation) }
            } else null,
            height = height,
            enabled = enabled,
            orientation = orientation,
            leadingContent = leadingContent,
            trailingContent = trailingContent,
            index = index,
            count = count,
            colors = colors
        )
        if (supportingText != null && supportingBelow) {
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(0.7f),
                )
            }
        }
    }
}

@Composable
fun StyledListScope.styledListItem(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentText: String,
    enabled: Boolean = onClick != null,
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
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
            orientation = orientation,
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
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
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
            orientation = orientation,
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
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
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
            orientation = orientation,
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
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
    selected: Boolean? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = styledListItemColors()
) {
    item { index, count ->
        StyledListItemContent(
            onClick = onClick,
            content = { StyledListItemLabel(contentText) },
            supportingContent = if (supportingText != null) {
                @Composable { StyledListItemSupportingText(supportingText, orientation) }
            } else null,
            enabled = enabled,
            index = index,
            count = count,
            orientation = orientation,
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
    val m3eEnabled = LocalDesign.current.system == DesignSystem.Material
    Text(
        text = text,
        style = if (m3eEnabled) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyMedium,
        color = if (m3eEnabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun StyledListItemSupportingText(
    text: String,
    orientation: StyledListItemOrientation
) {
    if (LocalDesign.current.system == DesignSystem.Material) {
        // the list item provides the color, which depends on whether it is selected or disabled
        Text(text = text, style = MaterialTheme.typography.bodyMedium)
    } else {
        Text(
            text = text,
            style = if (orientation == StyledListItemOrientation.Horizontal) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(0.7f), // TODO: move to color scheme
        )
    }
}

// TODO: get rid of this, Apple dynamically arranges
enum class StyledListItemOrientation{
    Horizontal,
    Vertical
}

@Composable
private fun StyledListItemContent(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)?,
    content: @Composable () -> Unit,
    supportingContent: (@Composable () -> Unit)? = null,
    height: Dp = 58.dp,
    enabled: Boolean = true,
    index: Int,
    count: Int,
    orientation: StyledListItemOrientation = StyledListItemOrientation.Horizontal,
    selected: Boolean? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = styledListItemColors()
) {
    val design = LocalDesign.current

    val haptics = LocalHapticFeedback.current

    when (design.system) {
        DesignSystem.Apple -> {
            val scope = rememberCoroutineScope()
            val surfaceColor = colors.containerColor
            val pressedColor = MaterialTheme.colorScheme.surfaceContainerLow

            var backgroundColor by remember(surfaceColor) { mutableStateOf(surfaceColor) }
            val animatedBackgroundColor by animateColorAsState(targetValue = backgroundColor, animationSpec = tween(durationMillis = 500))

            val trailingContentDefault: @Composable () -> Unit = {
                if (trailingContent == null) {
                    if (onClick != null) {
                        if (selected != null) {
                            val floatAnimateState by animateFloatAsState(
                                targetValue = if (selected) 1f else 0f,
                                animationSpec = tween(durationMillis = 300)
                            )

                            val color = MaterialTheme.colorScheme.primary.copy(alpha = floatAnimateState)

                            val richText = richText(
                                source = "\\icon{Check,${String.format("#%08X", color.toArgb())}}",
                            )
                            Text(
                                text = richText.text,
                                inlineContent = richText.inlineContent,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = if (supportingContent != null) 6.dp else 0.dp)
                            )
                        } else {
                            val color = MaterialTheme.colorScheme.onSurface.copy(0.7f)

                            val richText = richText(
                                source = "\\icon{ChevronRight,#${String.format("%08X", color.toArgb())}}",
                            )
                            Text(
                                text = richText.text,
                                inlineContent = richText.inlineContent,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = if (supportingContent != null) 6.dp else 0.dp)
                            )
                        }
                    }
                } else {
                    trailingContent()
                }
            }

            val currentOnClick by rememberUpdatedState(onClick)
            val currentEnabled by rememberUpdatedState(enabled)

            val leadingContentWidth = remember { mutableStateOf(0.dp) }
            val trailingContentWidth = remember { mutableStateOf(0.dp) }

            Column (
                modifier = Modifier
                    .background(
                        animatedBackgroundColor,
                        when {
                            (index == 0 && count == 1) -> {
                                RoundedCornerShape(28.dp)
                            }

                            (index == 0) -> {
                                RoundedCornerShape(
                                    topStart = 28.dp,
                                    topEnd = 28.dp,
                                    bottomStart = 0.dp,
                                    bottomEnd = 0.dp
                                )
                            }

                            (index + 1 == count) -> {
                                RoundedCornerShape(
                                    topStart = 0.dp,
                                    topEnd = 0.dp,
                                    bottomStart = 28.dp,
                                    bottomEnd = 28.dp
                                )
                            }

                            else -> {
                                RectangleShape
                            }
                        }
                    )
                    .semantics(mergeDescendants = true) {
                        if (onClick != null) {
                            role = if (selected != null) Role.RadioButton else Role.Button
                            if (selected != null) this.selected = selected
                            if (!enabled) disabled()
                            onClick {
                                if (currentEnabled) currentOnClick?.invoke()
                                currentEnabled
                            }
                        }
                    }
                    .pointerInput(onClick != null, surfaceColor, pressedColor) {
                        if (onClick != null) {
                            detectTapGestures(
                                onPress = {
                                    if (currentEnabled) {
                                        backgroundColor = pressedColor
                                        tryAwaitRelease()
                                        backgroundColor = surfaceColor
                                    }
                                },
                                onTap = {
                                    if (currentEnabled) {
                                        scope.launch {
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.ContextClick
                                            )
                                        }
                                        currentOnClick?.invoke()
                                    }
                                }
                            )
                        }
                    }
                    .heightIn(min = height)
                    .padding(start = if (leadingContentWidth.value == 0.dp) 16.dp else 8.dp, end = if (trailingContentWidth.value == 0.dp) 16.dp else 8.dp)
            ) {
                val density = LocalDensity.current
                Row(
                    modifier = Modifier
                        .heightIn(min = height)
                        .padding(vertical = if (orientation == StyledListItemOrientation.Vertical) 12.dp else 0.dp)
                        .alpha(if (enabled || onClick == null) 1f else 0.4f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leadingContent != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.onGloballyPositioned { coordinates ->
                                with(density) {
                                    leadingContentWidth.value = coordinates.size.width.toDp()
                                }
                            }
                        ) {
                            leadingContent()
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.weight(1f)
                    ) {
                        content()
                        supportingContent?.let {
                            if (orientation == StyledListItemOrientation.Vertical) {
                                Spacer(modifier = Modifier.height(8.dp))
                                it()
                            }
                        }
                    }

                    supportingContent?.let {
                        if (orientation == StyledListItemOrientation.Horizontal) {
                            it()
                        }
                    }

                    Box(
                        modifier = Modifier.onGloballyPositioned { coordinates ->
                            with (density) {
                                if (trailingContent != null) trailingContentWidth.value = coordinates.size.width.toDp()
                            }
                        }
                    ) {
                        trailingContentDefault()
                    }
                }
                if (index+1 != count) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = Color(0x40888888),
                        modifier = Modifier.padding(start = leadingContentWidth.value, end = trailingContentWidth.value)
                    )
                }
            }
        }

        DesignSystem.Material -> {
            val trailing: (@Composable () -> Unit)? = when {
                trailingContent != null -> trailingContent
                onClick == null || selected == false -> null
                else -> {
                    {
                        Icon(
                            imageVector = if (selected == true) LocalIcons.current.Check else LocalIcons.current.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            val itemModifier = modifier.heightIn(min = GroupedListDefaults.MinItemHeight)
            val shapes = GroupedListDefaults.shapes(index, count)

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
                        colors = colors,
                        enabled = enabled
                    )
                }
                if (index + 1 != count) {
                    Spacer(modifier = Modifier.height(GroupedListDefaults.Gap))
                }
            }
        }
    }
}
