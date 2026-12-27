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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.design.sectionHeader

/** Shapes, sizes and colors of the grouped lists in the Material rendering. */
internal object GroupedListDefaults {
    val OuterCorner = 28.dp
    val InnerCorner = 6.dp
    val Gap = 2.dp
    val MinItemHeight = 68.dp

    private val FullShape = RoundedCornerShape(OuterCorner)

    fun shape(index: Int, count: Int): RoundedCornerShape {
        val top = if (index == 0) OuterCorner else InnerCorner
        val bottom = if (index == count - 1) OuterCorner else InnerCorner
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }

    /**
     * Large corners on the outside of the group, small ones inside. An item morphs to large corners
     * on every side while it is pressed, and stays that way while it is selected.
     */
    @Composable
    fun shapes(index: Int, count: Int, morphWhenSelected: Boolean = true): ListItemShapes {
        val defaults = ListItemDefaults.shapes()
        return remember(defaults, index, count, morphWhenSelected) {
            val shape = shape(index, count)
            defaults.copy(
                shape = shape,
                selectedShape = if (morphWhenSelected) FullShape else shape,
                pressedShape = FullShape,
                focusedShape = FullShape,
                hoveredShape = FullShape,
            )
        }
    }
}

/** Default colors of a list item. Only the container color is used in the Apple rendering. */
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
    appleStyle: TextStyle,
    modifier: Modifier = Modifier,
    appleBackground: Color = MaterialTheme.colorScheme.surface
) {
    val m3eEnabled = LocalDesign.current.system == DesignSystem.Material

    Box(
        modifier = modifier
            .then(if (m3eEnabled) Modifier else Modifier.background(appleBackground))
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = if (m3eEnabled) 10.dp else 4.dp)
            .semantics { heading() }
    ) {
        Text(
            text = text,
            color = if (m3eEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.sectionHeader,
            style = if (m3eEnabled) MaterialTheme.typography.labelLargeEmphasized else appleStyle
        )
    }
}

/**
 * An icon inside a tonal container with one of the Material shapes, to be used as leading content
 * in the Material rendering.
 */
@Composable
fun ShapedIcon(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = contentColorFor(containerColor),
    size: Dp = 44.dp,
    contentDescription: String? = null
) {
    ShapedIcon(
        imageVector = imageVector,
        shape = polygon.toShape(),
        modifier = modifier,
        containerColor = containerColor,
        contentColor = contentColor,
        size = size,
        contentDescription = contentDescription
    )
}

@Composable
private fun ShapedIcon(
    imageVector: ImageVector,
    shape: Shape,
    modifier: Modifier,
    containerColor: Color,
    contentColor: Color,
    size: Dp,
    contentDescription: String?
) {
    Box(
        modifier = modifier
            .size(size)
            .background(containerColor, shape),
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

/**
 * Leading content for a list item: a [ShapedIcon] in the Material rendering, nothing in the Apple
 * rendering, where items don't have an icon.
 */
@Composable
fun leadingShapedIcon(
    imageVector: ImageVector,
    polygon: RoundedPolygon = MaterialShapes.Cookie9Sided,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer
): (@Composable () -> Unit)? {
    if (LocalDesign.current.system != DesignSystem.Material) return null
    return { ShapedIcon(imageVector = imageVector, polygon = polygon, containerColor = containerColor) }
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
 * This is a connected button group in the Material rendering. It falls back to a list in the Apple
 * rendering, and when the text is too large for the options to fit next to each other.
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
    val m3eEnabled = LocalDesign.current.system == DesignSystem.Material

    if (!m3eEnabled || LocalDensity.current.fontScale > 1.3f) {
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

    Column(modifier = modifier.fillMaxWidth()) {
        title?.let {
            StyledSectionTitle(text = it, appleStyle = MaterialTheme.typography.labelMediumEmphasized)
        }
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
                        .heightIn(min = 56.dp)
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
                    contentPadding = ChoicePadding,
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

private val ChoicePadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)

/** Explanation shown between the title and the items of a group in the Material rendering. */
@Composable
internal fun StyledListDescription(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
    )
}
