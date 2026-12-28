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

package me.kavishdevar.librepods.presentation.screens.apple

import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.guide.MapGuide
import me.kavishdevar.librepods.guide.SoundGuide
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.tools.HeadMouse
import me.kavishdevar.librepods.tools.Intercom
import me.kavishdevar.librepods.tools.Tool

/** What to do with AirPods besides listening to music. */
@Composable
fun ToolsScreen(
    running: Tool?,
    hasHeadTracking: Boolean,
    hasHeartRate: Boolean,
    hasRecorder: Boolean,
    isConnected: Boolean,
    navigateToFind: () -> Unit,
    navigateToHeartRate: () -> Unit,
    navigateToRecorder: () -> Unit,
    navigateToIntercom: () -> Unit,
    navigateToHeadMouse: () -> Unit,
    navigateToSoundGuide: () -> Unit,
    navigateBack: (() -> Unit)?
) {
    val active = stringResource(R.string.tool_running)

    SettingsPage(
        title = stringResource(R.string.tools),
        navigateBack = navigateBack
    ) {
        StyledList {
            styledListItem(
                contentText = stringResource(R.string.find),
                supportingText = stringResource(R.string.find_summary),
                onClick = navigateToFind,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.MyLocation, MaterialShapes.Cookie12Sided)
            )
            if (hasHeartRate) {
                styledListItem(
                    contentText = stringResource(R.string.heart_rate),
                    supportingText = stringResource(R.string.heart_rate_summary),
                    onClick = navigateToHeartRate,
                    leadingContent = shapedLeadingIcon(MaterialIcons.VitalSigns, MaterialShapes.Heart)
                )
            }
            if (hasRecorder) {
                styledListItem(
                    contentText = stringResource(R.string.recorder),
                    supportingText = stringResource(if (isConnected) R.string.recorder_description else R.string.once_connected),
                    enabled = isConnected,
                    onClick = navigateToRecorder,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Mic, MaterialShapes.Cookie6Sided)
                )
            }
            styledListItem(
                contentText = stringResource(R.string.intercom),
                supportingText = if (running is Intercom) active else stringResource(R.string.intercom_summary),
                onClick = navigateToIntercom,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Hearing, MaterialShapes.Cookie9Sided)
            )
            if (hasHeadTracking) {
                styledListItem(
                    contentText = stringResource(R.string.head_mouse),
                    supportingText = if (running is HeadMouse) active else stringResource(R.string.head_mouse_summary),
                    onClick = navigateToHeadMouse,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Mouse, MaterialShapes.Clover4Leaf)
                )
            }
            if (SoundGuide.isSupported) {
                styledListItem(
                    contentText = stringResource(R.string.sound_guide),
                    supportingText = if (running is SoundGuide || running is MapGuide) active else stringResource(R.string.sound_guide_summary),
                    onClick = navigateToSoundGuide,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Walk, MaterialShapes.SoftBurst)
                )
            }
        }
    }
}
