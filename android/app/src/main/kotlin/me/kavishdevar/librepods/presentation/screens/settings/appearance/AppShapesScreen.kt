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

package me.kavishdevar.librepods.presentation.screens.settings.appearance

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.Corners
import me.kavishdevar.librepods.data.app.IconShape
import me.kavishdevar.librepods.data.app.ListStyle
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledSectionTitle
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.design.MorphingShape
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.polygon
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

@Composable
fun AppShapesScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?
) {
    val uiState by viewModel.uiState.collectAsState()
    val look = uiState.settings.look

    fun updateLook(transform: (Look) -> Look) = viewModel.updateSettings { it.copy(look = transform(it.look)) }

    SettingsPage(
        title = stringResource(R.string.shapes_and_lists),
        navigateBack = navigateBack
    ) {
        PickerCard(title = stringResource(R.string.corners)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Corners.entries.forEach { corners ->
                    CornerChoice(
                        corners = corners,
                        isSelected = look.corners == corners,
                        onSelected = { updateLook { it.copy(corners = corners) } },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        PickerCard(title = stringResource(R.string.icon_shape)) {
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconShape.entries.chunked(4).forEach { shapes ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        shapes.forEach { shape ->
                            IconShapeChoice(
                                shape = shape,
                                isSelected = look.iconShape == shape,
                                onSelected = { updateLook { it.copy(iconShape = shape) } },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        StyledChoiceGroup(
            title = stringResource(R.string.lists),
            choices = ListStyle.entries.map { StyledChoice(it, stringResource(it.label)) },
            selected = look.listStyle,
            onSelected = { listStyle -> updateLook { it.copy(listStyle = listStyle) } }
        )

        StyledList {
            styledToggle(
                label = stringResource(R.string.large_titles),
                checked = look.largeTitles,
                onCheckedChange = { checked -> updateLook { it.copy(largeTitles = checked) } },
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Font,
                    polygon = MaterialShapes.Cookie9Sided
                )
            )
            styledToggle(
                label = stringResource(R.string.compact_display),
                checked = look.compact,
                onCheckedChange = { checked -> updateLook { it.copy(compact = checked) } },
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Resize,
                    polygon = MaterialShapes.Clover4Leaf
                )
            )
        }
    }
}

@get:StringRes
internal val Corners.label: Int
    get() = when (this) {
        Corners.Sharp -> R.string.corners_sharp
        Corners.Soft -> R.string.corners_soft
        Corners.Round -> R.string.corners_round
        Corners.ExtraRound -> R.string.corners_extra_round
    }

@get:StringRes
internal val ListStyle.label: Int
    get() = when (this) {
        ListStyle.Segmented -> R.string.list_segmented
        ListStyle.Card -> R.string.list_card
        ListStyle.Separate -> R.string.list_separate
    }

@get:StringRes
private val IconShape.label: Int
    get() = when (this) {
        IconShape.Mixed -> R.string.icon_shape_mixed
        IconShape.Circle -> R.string.icon_shape_circle
        IconShape.Square -> R.string.icon_shape_square
        IconShape.Cookie -> R.string.icon_shape_cookie
        IconShape.Clover -> R.string.icon_shape_clover
        IconShape.Sunny -> R.string.icon_shape_sunny
        IconShape.Pill -> R.string.icon_shape_pill
        IconShape.Gem -> R.string.icon_shape_gem
    }

@Composable
private fun PickerCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        StyledSectionTitle(text = title)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, roundedShape(28.dp))
                .padding(if (isCompact()) 8.dp else 12.dp),
            content = content
        )
    }
}

@Composable
private fun CornerChoice(
    corners: Corners,
    isSelected: Boolean,
    onSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "cornersContainer"
    )

    Column(
        modifier = modifier
            .clip(roundedShape(18.dp))
            .background(containerColor)
            .selectable(selected = isSelected, role = Role.RadioButton) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onSelected()
            }
            .padding(vertical = if (isCompact()) 8.dp else 12.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // one corner, drawn larger than the others
        Box(
            Modifier
                .size(if (isCompact()) 32.dp else 40.dp)
                .background(
                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(topStart = 28.dp * corners.scale, topEnd = 3.dp, bottomEnd = 3.dp, bottomStart = 3.dp)
                )
        )
        Text(
            text = stringResource(corners.label),
            style = MaterialTheme.typography.labelMedium,
            color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun IconShapeChoice(
    shape: IconShape,
    isSelected: Boolean,
    onSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(shape.label)
    val color by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "iconShape"
    )

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(roundedShape(18.dp))
            .selectable(selected = isSelected, role = Role.RadioButton) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onSelected()
            }
            .semantics { contentDescription = label }
            .padding(vertical = if (isCompact()) 2.dp else 6.dp),
        contentAlignment = Alignment.Center
    ) {
        val polygon = shape.polygon
        if (polygon != null) {
            MorphingShape(polygon = polygon, color = color, modifier = Modifier.size(44.dp))
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                MixedShapes.forEach { Box(Modifier.size(20.dp).background(color, it.toShape())) }
            }
        }
    }
}
