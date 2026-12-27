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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import me.kavishdevar.librepods.data.app.ListStyle
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.design.corner
import me.kavishdevar.librepods.presentation.design.iconPolygon
import me.kavishdevar.librepods.presentation.design.isCompact

/** Shapes, sizes and colors of the grouped lists. They follow the look that the user chose. */
internal object GroupedListDefaults {
    val OuterCorner: Dp
        @Composable
        @ReadOnlyComposable
        get() = corner(28.dp)

    /** The corners between two items of a group. */
    val InnerCorner: Dp
        @Composable
        @ReadOnlyComposable
        get() = when (LocalLook.current.listStyle) {
            ListStyle.Segmented -> corner(6.dp)
            ListStyle.Card -> 0.dp
            ListStyle.Separate -> OuterCorner
        }

    val Gap: Dp
        @Composable
        @ReadOnlyComposable
        get() = when (LocalLook.current.listStyle) {
            ListStyle.Segmented -> 2.dp
            ListStyle.Card -> 0.dp
            ListStyle.Separate -> 8.dp
        }

    val MinItemHeight: Dp
        @Composable
        @ReadOnlyComposable
        get() = if (isCompact()) 56.dp else 68.dp

    val ContentPadding: PaddingValues
        @Composable
        @ReadOnlyComposable
        get() = if (isCompact()) CompactContentPadding else ListItemDefaults.ContentPadding

    private val CompactContentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)

    @Composable
    @ReadOnlyComposable
    fun shape(index: Int, count: Int): RoundedCornerShape {
        val top = if (index == 0) OuterCorner else InnerCorner
        val bottom = if (index == count - 1) OuterCorner else InnerCorner
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }

    /**
     * Large corners on the outside of the group, small ones inside. An item morphs to large corners
     * on every side while it is pressed, and stays that way while it is selected. In a card, the
     * items keep their shape.
     */
    @Composable
    fun shapes(index: Int, count: Int, morphWhenSelected: Boolean = true): ListItemShapes {
        val defaults = ListItemDefaults.shapes()
        val shape = shape(index, count)
        val activeShape = if (LocalLook.current.listStyle == ListStyle.Card) shape else RoundedCornerShape(OuterCorner)
        return remember(defaults, shape, activeShape, morphWhenSelected) {
            defaults.copy(
                shape = shape,
                selectedShape = if (morphWhenSelected) activeShape else shape,
                pressedShape = activeShape,
                focusedShape = activeShape,
                hoveredShape = activeShape,
            )
        }
    }
}

/** What is between two items of a group: a line if they are in one card, else a gap. */
@Composable
internal fun GroupedItemSeparator(containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh) {
    if (LocalLook.current.listStyle == ListStyle.Card) {
        HorizontalDivider(
            modifier = Modifier
                .background(containerColor)
                .padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    } else {
        Spacer(modifier = Modifier.height(GroupedListDefaults.Gap))
    }
}

/** Default colors of a list item. */
@Composable
internal fun styledListItemColors(): ListItemColors {
    val defaults = ListItemDefaults.segmentedColors()
    val colorScheme = MaterialTheme.colorScheme
    return remember(defaults, colorScheme) {
        defaults.copy(
            containerColor = colorScheme.surfaceContainerHigh,
            disabledContainerColor = colorScheme.surfaceContainerLow
        )
    }
}

/**
 * Default colors of a toggle. The switch shows the state, so the container keeps its color, except
 * for the main toggle of a screen ([header]).
 */
@Composable
internal fun styledToggleColors(header: Boolean = false): ListItemColors {
    val defaults = ListItemDefaults.segmentedColors()
    val colorScheme = MaterialTheme.colorScheme
    return remember(defaults, colorScheme, header) {
        val container = if (header) colorScheme.surfaceContainerHighest else colorScheme.surfaceContainerHigh
        defaults.copy(
            containerColor = container,
            selectedContainerColor = if (header) colorScheme.primaryContainer else container,
            selectedContentColor = if (header) colorScheme.onPrimaryContainer else defaults.contentColor,
            selectedSupportingContentColor = if (header) colorScheme.onPrimaryContainer else defaults.supportingContentColor,
            selectedLeadingContentColor = defaults.leadingContentColor,
            selectedTrailingContentColor = defaults.trailingContentColor,
            disabledContainerColor = colorScheme.surfaceContainerLow
        )
    }
}

/** Title above a group of items. */
@Composable
internal fun StyledSectionTitle(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLargeEmphasized,
        modifier = modifier
            .padding(horizontal = 16.dp)
            .padding(
                top = if (isCompact()) 0.dp else 4.dp,
                bottom = if (isCompact()) 6.dp else 10.dp
            )
            .semantics { heading() }
    )
}

/** An icon inside a tonal container with one of the Material shapes, to be used as leading content. */
@Composable
fun ShapedIcon(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = contentColorFor(containerColor),
    size: Dp = if (isCompact()) 38.dp else 44.dp,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .background(containerColor, iconPolygon(polygon).toShape()),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(size * 0.5f)
        )
    }
}

/** A [ShapedIcon] as the leading content of a list item. */
@Composable
fun leadingShapedIcon(
    imageVector: ImageVector,
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer
): @Composable () -> Unit = {
    ShapedIcon(imageVector = imageVector, polygon = polygon, containerColor = containerColor)
}

@Immutable
data class StyledChoice<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null
)

/**
 * Lets the user pick one of a few short options.
 *
 * This is a connected button group. It falls back to a list when the text is too large for the
 * options to fit next to each other.
 */
@Composable
fun <T> StyledChoiceGroup(
    choices: List<StyledChoice<T>>,
    selected: T,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    description: String? = null
) {
    if (LocalDensity.current.fontScale * LocalLook.current.textScale > 1.3f) {
        StyledList(modifier = modifier, title = title, description = description) {
            choices.forEach { choice ->
                styledListItem(
                    contentText = choice.label,
                    selected = choice.value == selected,
                    onClick = { onSelected(choice.value) }
                )
            }
        }
        return
    }

    val haptics = LocalHapticFeedback.current
    val compact = isCompact()

    Column(modifier = modifier.fillMaxWidth()) {
        title?.let { StyledSectionTitle(it) }
        description?.let { StyledListDescription(it) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            choices.forEachIndexed { index, choice ->
                val isSelected = choice.value == selected
                ToggleButton(
                    checked = isSelected,
                    onCheckedChange = {
                        if (!isSelected) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelected(choice.value)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (compact) 48.dp else 56.dp)
                        .semantics { role = Role.RadioButton },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        choices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = if (compact) 4.dp else 8.dp),
                    icon = choice.icon?.let { icon ->
                        { Icon(imageVector = icon, contentDescription = null) }
                    }
                ) {
                    Text(
                        text = choice.label,
                        style = MaterialTheme.typography.labelLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Explanation shown between the title and the items of a group. */
@Composable
internal fun StyledListDescription(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = if (isCompact()) 8.dp else 12.dp)
    )
}
