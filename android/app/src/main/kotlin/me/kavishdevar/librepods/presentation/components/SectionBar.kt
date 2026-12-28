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

package me.kavishdevar.librepods.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.data.app.BarColor
import me.kavishdevar.librepods.data.app.BarLabels
import me.kavishdevar.librepods.data.app.BarLook
import me.kavishdevar.librepods.data.app.BarShape
import me.kavishdevar.librepods.data.app.BarStyle
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LocalBuzz

@Immutable
data class Section(val label: String, val icon: ImageVector)

private class BarColors(val container: Color, val content: Color, val selected: Color, val onSelected: Color)

@Composable
private fun colorsOf(color: BarColor) = MaterialTheme.colorScheme.run {
    when (color) {
        BarColor.Soft -> BarColors(surfaceContainerHigh, onSurfaceVariant, primaryContainer, onPrimaryContainer)
        BarColor.Vivid -> BarColors(primaryContainer, onPrimaryContainer, primary, onPrimary)
        BarColor.Contrast -> BarColors(inverseSurface, inverseOnSurface, inversePrimary, if (inversePrimary.isDark()) Color.White else Color.Black)
    }
}

private fun Color.isDark() = 0.299f * red + 0.587f * green + 0.114f * blue < 0.5f

/** Without the space under it for the gestures of Android. */
fun BarLook.height(): Dp = when (style) {
    BarStyle.Floating -> 80.dp
    BarStyle.Segments -> 76.dp
    BarStyle.Docked -> if (labels == BarLabels.Never) 68.dp else 84.dp
}

/** Leads to each part of the app. */
@Composable
fun SectionBar(look: BarLook, sections: List<Section>, selected: Int, onSelected: (Int) -> Unit, modifier: Modifier = Modifier, bottomInset: Dp = 0.dp) {
    val colors = colorsOf(look.color)
    val buzz = LocalBuzz.current
    val select = { index: Int ->
        if (index != selected) {
            buzz(Feel.TAP)
            onSelected(index)
        }
    }

    when (look.style) {
        BarStyle.Floating -> Box(modifier.fillMaxWidth().padding(bottom = bottomInset).height(look.height()), contentAlignment = Alignment.TopCenter) {
            Row(
                Modifier
                    .shadow(8.dp, CircleShape)
                    .background(colors.container, CircleShape)
                    .padding(8.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                sections.forEachIndexed { index, section ->
                    Item(look, colors, section, index == selected, { select(index) }, Modifier.height(52.dp).clip(CircleShape), isWide = false)
                }
            }
        }

        BarStyle.Segments -> Row(
            modifier.fillMaxWidth().padding(bottom = bottomInset).height(look.height()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            sections.forEachIndexed { index, section ->
                val isSelected = index == selected
                val weight by animateFloatAsState(if (isSelected) 1.6f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "weight")
                val start by animateDpAsState(if (isSelected || index == 0) 32.dp else 10.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "start")
                val end by animateDpAsState(if (isSelected || index == sections.lastIndex) 32.dp else 10.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "end")
                val shape = RoundedCornerShape(
                    topStart = start.coerceAtLeast(0.dp), bottomStart = start.coerceAtLeast(0.dp), topEnd = end.coerceAtLeast(0.dp), bottomEnd = end.coerceAtLeast(0.dp)
                )
                Item(
                    look, colors, section, isSelected, { select(index) },
                    Modifier.weight(weight.coerceAtLeast(0.1f)).fillMaxHeight().shadow(4.dp, shape).background(colors.container).clip(shape), isWide = true
                )
            }
        }

        BarStyle.Docked -> Row(
            modifier
                .fillMaxWidth()
                .background(colors.container, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                .padding(bottom = bottomInset)
                .height(look.height())
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            sections.forEachIndexed { index, section ->
                Item(look, colors, section, index == selected, { select(index) }, Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(26.dp)), isWide = true)
            }
        }
    }
}

@Composable
private fun Item(look: BarLook, colors: BarColors, section: Section, isSelected: Boolean, onClick: () -> Unit, modifier: Modifier, isWide: Boolean) {
    val isStacked = look.labels == BarLabels.Always || look.style == BarStyle.Docked
    // the whole item, or only what's behind the icon
    val isFilled = look.shape == BarShape.Pill && !(isStacked && look.style == BarStyle.Docked)
    val background by animateColorAsState(if (isSelected) colors.selected else colors.selected.copy(alpha = 0f), label = "selected")
    val content by animateColorAsState(if (isSelected) colors.onSelected else colors.content, label = "content")
    val textColor = if (isFilled) content else colors.content
    val hasLabel = look.labels == BarLabels.Always || (look.labels == BarLabels.Selected && isSelected)

    val icon = @Composable { Mark(look.shape, if (isFilled) Color.Transparent else background, isSelected, section.icon, content, look.style == BarStyle.Docked, section.label.takeIf { !hasLabel }) }
    val label = @Composable { modifier: Modifier ->
        val style = if (isStacked) MaterialTheme.typography.labelMediumEmphasized else MaterialTheme.typography.labelLargeEmphasized
        Text(
            section.label, modifier, color = textColor, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = style,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
        )
    }
    val base = modifier
        .then(if (isFilled) Modifier.background(background) else Modifier)
        .selectable(isSelected, role = Role.Tab, onClick = onClick)

    if (isStacked) Column(
        base.then(if (isWide) Modifier else Modifier.width(92.dp)).padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        icon()
        AnimatedVisibility(hasLabel) { label(Modifier.padding(top = 2.dp)) }
    } else Row(
        base.padding(horizontal = if (isWide) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        icon()
        AnimatedVisibility(hasLabel, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) { label(Modifier.padding(start = 8.dp)) }
    }
}

@Composable
private fun shapeOf(shape: BarShape): Shape = when (shape) {
    BarShape.Pill -> CircleShape
    BarShape.Cookie -> MaterialShapes.Cookie9Sided.toShape()
    BarShape.Flower -> MaterialShapes.Clover8Leaf.toShape()
    BarShape.Sun -> MaterialShapes.Sunny.toShape()
}

/** The icon on a shape, that turns into place. */
@Composable
private fun Mark(shape: BarShape, background: Color, isSelected: Boolean, icon: ImageVector, tint: Color, isLarge: Boolean, description: String?) {
    if (shape == BarShape.Pill) {
        Box(
            Modifier.then(if (isLarge) Modifier.size(width = 56.dp, height = 32.dp).background(background, CircleShape) else Modifier),
            contentAlignment = Alignment.Center
        ) { Icon(icon, description, Modifier.size(if (icon.defaultWidth > icon.defaultHeight) 30.dp else 24.dp), tint = tint) }
        return
    }
    val turn by animateFloatAsState(if (isSelected) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "turn")
    val outline = shapeOf(shape)
    Box(Modifier.size(if (isLarge) 40.dp else 38.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.matchParentSize().graphicsLayer {
                rotationZ = turn * 90
                scaleX = 0.5f + turn * 0.5f
                scaleY = scaleX
            }.background(background, outline)
        )
        Icon(icon, description, Modifier.size(if (icon.defaultWidth > icon.defaultHeight) 30.dp else 24.dp), tint = tint)
    }
}
