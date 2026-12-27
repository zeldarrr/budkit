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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.ActiveScene
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.presentation.components.primitives.StyledSectionTitle
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.scenes.label

internal val SceneKind.icon: ImageVector
    get() = when (this) {
        SceneKind.FOCUS -> MaterialIcons.Headphones
        SceneKind.OUTSIDE -> ExpressiveIcons.Walk
        SceneKind.CINEMA -> ExpressiveIcons.Movie
        SceneKind.MUSIC -> ExpressiveIcons.MusicNote
    }

/** One tap to start a scene, another one to go back to what there was. Says why when it started by itself. */
@Composable
internal fun ScenesRow(active: ActiveScene?, onChanged: (SceneKind?) -> Unit, modifier: Modifier = Modifier) {
    val buzz = LocalBuzz.current
    // the names don't fit next to each other with a bigger text
    val columns = if (LocalDensity.current.fontScale * LocalLook.current.textScale > 1.3f) 2 else SceneKind.entries.size

    Column(modifier.fillMaxWidth()) {
        StyledSectionTitle(stringResource(R.string.scenes))
        FlowRow(
            maxItemsInEachRow = columns,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            SceneKind.entries.forEachIndexed { index, kind ->
                ToggleButton(
                    checked = active?.kind == kind,
                    onCheckedChange = {
                        buzz(Feel.TAP)
                        onChanged(kind.takeIf { it != active?.kind })
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (isCompact()) 56.dp else 68.dp),
                    shapes = when {
                        columns < SceneKind.entries.size -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        index == SceneKind.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(kind.icon, contentDescription = null, modifier = Modifier.size(24.dp))
                        Text(stringResource(kind.label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }

        AnimatedVisibility(visible = active?.app != null) {
            val app = active?.app ?: return@AnimatedVisibility
            NoticeCard(
                text = stringResource(R.string.scene_started_by, stringResource(active.kind.label), rememberAppName(app) ?: app),
                actionLabel = stringResource(R.string.undo),
                onAction = { onChanged(null) },
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}
