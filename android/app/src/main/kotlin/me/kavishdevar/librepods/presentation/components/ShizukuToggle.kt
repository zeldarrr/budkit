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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.apple.NoticeCard
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus

/** A toggle for a feature that only works through Shizuku. Turning it on opens Shizuku when it has to. */
@Composable
fun ShizukuToggle(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val status by ShizukuManager.status.collectAsState()
    val context = LocalContext.current

    Column {
        StyledToggle(
            label = label,
            description = description,
            checked = checked,
            onCheckedChange = {
                if (it) ShizukuManager.fix(context)
                onCheckedChange(it)
            },
            enabled = enabled || checked
        )

        AnimatedVisibility(visible = status != ShizukuStatus.READY && (enabled || checked)) {
            // it only matters once the feature is on
            ShizukuNotice(status = status, important = checked, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** What Shizuku needs, with the button that opens it. */
@Composable
internal fun ShizukuNotice(status: ShizukuStatus, important: Boolean, modifier: Modifier = Modifier, title: String? = null) {
    val context = LocalContext.current

    NoticeCard(
        title = title,
        text = stringResource(
            when {
                status == ShizukuStatus.PERMISSION_NEEDED -> R.string.shizuku_permission_needed
                ShizukuManager.isInstalled(context) -> R.string.shizuku_not_running
                else -> R.string.shizuku_not_installed
            }
        ),
        important = important,
        actionLabel = shizukuAction(status),
        onAction = { ShizukuManager.fix(context) },
        modifier = modifier
    )
}

@Composable
internal fun shizukuAction(status: ShizukuStatus): String = stringResource(
    when {
        status == ShizukuStatus.PERMISSION_NEEDED -> R.string.allow
        ShizukuManager.isInstalled(LocalContext.current) -> R.string.open_shizuku
        else -> R.string.get_shizuku
    }
)
