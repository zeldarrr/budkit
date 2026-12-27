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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.Corners
import me.kavishdevar.librepods.data.app.IconShape
import me.kavishdevar.librepods.data.app.ListStyle
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.data.app.MotionStyle
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.polygon
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.presentation.design.typography

/** Looks that go well together, to start from. */
private enum class LookPreset(@param:StringRes val label: Int, val look: Look) {
    Expressive(R.string.look_expressive, Look()),
    Bubble(
        R.string.look_bubble,
        Look(
            corners = Corners.ExtraRound,
            iconShape = IconShape.Sunny,
            listStyle = ListStyle.Separate,
            fontWidth = 112f,
            titleWeight = 850f
        )
    ),
    Garden(
        R.string.look_garden,
        Look(
            iconShape = IconShape.Clover,
            listStyle = ListStyle.Card,
            fontRoundness = 60f,
            titleWeight = 600f,
            motion = MotionStyle.Standard
        )
    ),
    Sharp(
        R.string.look_sharp,
        Look(
            corners = Corners.Sharp,
            iconShape = IconShape.Square,
            fontRoundness = 0f,
            fontWidth = 92f,
            titleWeight = 800f,
            motion = MotionStyle.Standard
        )
    ),
    Quiet(
        R.string.look_quiet,
        Look(
            corners = Corners.Soft,
            iconShape = IconShape.Circle,
            listStyle = ListStyle.Card,
            compact = true,
            fontRoundness = 30f,
            titleWeight = 500f,
            motion = MotionStyle.Standard,
            animatedShapes = false
        )
    )
}

@Composable
internal fun LookPresetPicker(selected: Look, onSelected: (Look) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val current = LookPreset.entries.find { it.look == selected.copy(textScale = it.look.textScale) }

    LazyRow(
        state = rememberLazyListState(initialFirstVisibleItemIndex = current?.ordinal ?: 0),
        modifier = Modifier
            .fillMaxWidth()
            .clip(roundedShape(28.dp))
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(LookPreset.entries, key = { it.name }) { preset ->
            val isSelected = preset == current
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "presetContainer"
            )

            Column(
                modifier = Modifier
                    .width(116.dp)
                    // each one shows its own corners
                    .clip(RoundedCornerShape(28.dp * preset.look.corners.scale))
                    .background(containerColor)
                    .selectable(selected = isSelected, role = Role.RadioButton) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelected(preset.look)
                    }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PresetPicture(preset.look, isSelected)
                val style = remember(preset) { typography(preset.look) }.titleSmall
                Text(
                    text = stringResource(preset.label),
                    autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.5f, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                    style = style,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

/** A tiny page with this look. */
@Composable
private fun PresetPicture(look: Look, isSelected: Boolean) {
    val colorScheme = MaterialTheme.colorScheme
    val card = if (isSelected) colorScheme.surfaceContainerLowest else colorScheme.surfaceContainerHighest
    val outer = 12.dp * look.corners.scale
    val gap = when (look.listStyle) {
        ListStyle.Segmented -> 2.dp
        ListStyle.Card -> 0.dp
        ListStyle.Separate -> 5.dp
    }
    val inner = when (look.listStyle) {
        ListStyle.Segmented -> 3.dp
        ListStyle.Card -> 0.dp
        ListStyle.Separate -> outer
    }
    val rows = if (isCompact()) 2 else 3

    Column(
        // the same height for all of them
        modifier = Modifier.height(if (isCompact()) 53.dp else 82.dp),
        verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically)
    ) {
        repeat(rows) { index ->
            val top = if (index == 0) outer else inner
            val bottom = if (index == rows - 1) outer else inner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (look.compact) 20.dp else 24.dp)
                    .background(card, RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val polygon = look.iconShape.polygon ?: MixedShapes[index % MixedShapes.size]
                Box(
                    Modifier
                        .size(14.dp)
                        .background(
                            when (index) {
                                0 -> colorScheme.primary
                                1 -> colorScheme.tertiary
                                else -> colorScheme.secondary
                            },
                            polygon.toShape()
                        )
                )
                Box(
                    Modifier
                        .size(width = 40.dp - 8.dp * index, height = 5.dp)
                        .background(colorScheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape)
                )
            }
        }
    }
}

internal val MixedShapes = listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Pentagon)
