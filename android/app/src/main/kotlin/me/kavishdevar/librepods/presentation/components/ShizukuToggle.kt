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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.NoticeCard
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus

/** A toggle for a feature that only works through Shizuku, which it explains and asks permission for. */
@Composable
fun ShizukuToggle(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val status by ShizukuManager.status.collectAsState()
    val material = LocalDesign.current.system == DesignSystem.Material

    val problem = when (status) {
        ShizukuStatus.NOT_RUNNING -> stringResource(R.string.shizuku_not_running)
        ShizukuStatus.PERMISSION_NEEDED -> stringResource(R.string.shizuku_permission_needed)
        ShizukuStatus.READY -> null
    }

    Column {
        StyledToggle(
            label = label,
            description = if (problem != null && !material) "$description\n\n$problem" else description,
            checked = checked,
            onCheckedChange = {
                if (it) ShizukuManager.requestPermission()
                onCheckedChange(it)
            },
            enabled = enabled || checked
        )

        if (material) {
            AnimatedVisibility(visible = problem != null && (enabled || checked)) {
                NoticeCard(
                    text = problem.orEmpty(),
                    // it only matters once the feature is on
                    important = checked,
                    actionLabel = if (status == ShizukuStatus.PERMISSION_NEEDED) stringResource(R.string.allow) else null,
                    onAction = ShizukuManager::requestPermission,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )
            }
        }
    }
}
