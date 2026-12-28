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

package me.kavishdevar.librepods.presentation.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.screens.music.MusicIcons
import me.kavishdevar.librepods.sleep.SleepGuard

private val CHOICES = listOf(0, 30, 60, 120)

@Composable
private fun durationOf(minutes: Int) =
    if (minutes < 60) stringResource(R.string.music_minutes, minutes) else stringResource(R.string.hours, minutes / 60)

/** What [me.kavishdevar.librepods.sleep.SleepGuard] does, in a line. */
@Composable
internal fun sleepStopSummary(minutes: Int) =
    if (minutes == 0) stringResource(R.string.off) else stringResource(R.string.sleep_stop_after, durationOf(minutes))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SleepStopDialog(minutes: Int, onChanged: (Int) -> Unit, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(MusicIcons.Sleep, null) },
        title = { Text(stringResource(R.string.sleep_stop)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.sleep_stop_description))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (choice in CHOICES) ToggleButton(
                        checked = choice == minutes,
                        onCheckedChange = {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            onChanged(choice)
                        }
                    ) {
                        Text(if (choice == 0) stringResource(R.string.off) else durationOf(choice))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss(); SleepGuard.tryNow() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.sleep_stop_try)) }
        },
        confirmButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.close)) } }
    )
}
