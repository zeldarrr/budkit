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

package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.runtime.Composable
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.design.LocalDesign

/** Something that has to be done before a feature can work. */
@Composable
internal fun SetupNotice(
    title: String,
    text: String,
    important: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    if (LocalDesign.current.system == DesignSystem.Material) {
        NoticeCard(title = title, text = text, important = important, actionLabel = actionLabel, onAction = onAction)
    } else {
        StyledListItem(
            contentText = title,
            supportingText = text,
            onClick = onAction,
            orientation = StyledListItemOrientation.Vertical
        )
    }
}
