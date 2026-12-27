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

import android.content.res.Configuration.UI_MODE_NIGHT_NO
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.icons.MaterialIcons

private val IconButtonSize = 48.dp

@Composable
fun StyledIconButton(
    modifier: Modifier = Modifier,
    surfaceColor: Color = Color.Unspecified,
    onClick: () -> Unit,
    enabled: Boolean = true,
    materialButtonStyle: MaterialButtonStyle = MaterialButtonStyle.Normal,
    content: @Composable () -> Unit,
) {
    val click = buzzing(onClick = onClick)
    val buttonModifier = modifier.size(IconButtonSize)
    val shapes = IconButtonDefaults.shapes(
        shape = IconButtonDefaults.mediumRoundShape,
        pressedShape = IconButtonDefaults.mediumPressedShape
    )

    when (materialButtonStyle) {
        MaterialButtonStyle.Tonal -> {
            FilledTonalIconButton(
                onClick = click,
                shapes = shapes,
                enabled = enabled,
                modifier = buttonModifier,
                content = content
            )
        }

        MaterialButtonStyle.Filled -> {
            FilledIconButton(
                onClick = click,
                shapes = shapes,
                enabled = enabled,
                modifier = buttonModifier,
                content = content
            )
        }

        MaterialButtonStyle.Outlined -> {
            OutlinedIconButton(
                onClick = click,
                shapes = shapes,
                enabled = enabled,
                modifier = buttonModifier,
                content = content
            )
        }

        MaterialButtonStyle.Normal -> {
            // callers give the icon the "onBackground" color, so the container stays neutral
            FilledTonalIconButton(
                onClick = click,
                shapes = shapes,
                enabled = enabled,
                modifier = buttonModifier,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (surfaceColor.isSpecified) surfaceColor else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (surfaceColor.isSpecified) contentColorFor(surfaceColor) else MaterialTheme.colorScheme.onSurface
                ),
                content = content
            )
        }
    }
}

@Preview(uiMode = UI_MODE_NIGHT_NO, name = "Light")
@Preview(uiMode = UI_MODE_NIGHT_YES, name = "Dark")
@Composable
fun StyledIconButtonPreview() {
    LibrePodsTheme {
        Box(
            modifier = Modifier
                .height(120.dp)
                .width(200.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            StyledIconButton(
                onClick = { }
            ) {
                Icon(
                    imageVector = MaterialIcons.Settings,
                    contentDescription = "Settings",
                )
            }
        }
    }
}
