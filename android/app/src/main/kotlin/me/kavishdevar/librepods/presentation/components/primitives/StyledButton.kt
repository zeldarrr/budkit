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

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.presentation.design.buzzing

private val ButtonHeight = 56.dp

enum class MaterialButtonStyle {
    Tonal,
    Normal,
    Outlined,
    Filled
}

@Composable
fun StyledButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    surfaceColor: Color = Color.Unspecified,
    enabled: Boolean = true,
    materialButtonStyle: MaterialButtonStyle = MaterialButtonStyle.Tonal,
    content: @Composable RowScope.() -> Unit,
) {
    val click = buzzing(onClick = onClick)
    // a minimum and not a fixed height, so that long labels can wrap
    val buttonModifier = modifier.heightIn(min = ButtonHeight)
    val shapes = ButtonDefaults.shapesFor(ButtonHeight)
    val contentPadding = ButtonDefaults.contentPaddingFor(ButtonHeight)

    when (materialButtonStyle) {
        MaterialButtonStyle.Filled -> {
            Button(
                onClick = click,
                shapes = shapes,
                modifier = buttonModifier,
                enabled = enabled,
                contentPadding = contentPadding,
                content = content
            )
        }

        MaterialButtonStyle.Tonal -> {
            FilledTonalButton(
                onClick = click,
                shapes = shapes,
                modifier = buttonModifier,
                enabled = enabled,
                colors = if (surfaceColor.isSpecified) {
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = surfaceColor,
                        contentColor = contentColorFor(surfaceColor)
                    )
                } else ButtonDefaults.filledTonalButtonColors(),
                contentPadding = contentPadding,
                content = content
            )
        }

        MaterialButtonStyle.Outlined -> {
            OutlinedButton(
                onClick = click,
                shapes = shapes,
                modifier = buttonModifier,
                enabled = enabled,
                contentPadding = contentPadding,
                content = content
            )
        }

        MaterialButtonStyle.Normal -> {
            TextButton(
                onClick = click,
                shapes = shapes,
                modifier = buttonModifier,
                enabled = enabled,
                content = content
            )
        }
    }
}
