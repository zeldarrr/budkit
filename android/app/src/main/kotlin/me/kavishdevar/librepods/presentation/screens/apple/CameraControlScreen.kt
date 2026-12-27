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

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.SetupNotice
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.StyledButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.services.LibrePodsAccessibilityService
import me.kavishdevar.librepods.shizuku.SHIZUKU_PACKAGE
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus

@Composable
fun CameraControlRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val context = LocalContext.current
    val cameraAction by viewModel.uiState.collectMappedAsState { it.settings.cameraAction }
    val accessibilityService by LibrePodsAccessibilityService.instance.collectAsState()
    val shizukuStatus by ShizukuManager.status.collectAsState()

    CameraControlScreen(
        navigateBack = navigateBack,
        cameraAction = cameraAction,
        onCameraActionChanged = { action -> viewModel.updateSettings { it.copy(cameraAction = action) } },
        openCamera = { openCamera(context, cameraAction) },
        accessibilityServiceEnabled = accessibilityService != null,
        shizukuStatus = shizukuStatus,
        openAccessibilitySettings = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        fixShizuku = {
            if (shizukuStatus == ShizukuStatus.PERMISSION_NEEDED) ShizukuManager.requestPermission()
            else context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { context.startActivity(it) }
                ?: Toast.makeText(context, R.string.shizuku_not_installed, Toast.LENGTH_LONG).show()
        }
    )
}

private fun openCamera(context: Context, cameraAction: StemPressType?) {
    try {
        context.startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        // the page isn't there anymore to tell what to do
        if (cameraAction != null) Toast.makeText(context, pressInstruction(cameraAction), Toast.LENGTH_LONG).show()
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.camera_remote_no_app, Toast.LENGTH_LONG).show()
    }
}

private fun pressInstruction(cameraAction: StemPressType): Int =
    if (cameraAction == StemPressType.LONG_PRESS) R.string.camera_remote_step_hold else R.string.camera_remote_step_press

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CameraControlScreen(
    navigateBack: (() -> Unit)?,
    cameraAction: StemPressType?,
    onCameraActionChanged: (StemPressType?) -> Unit,
    openCamera: () -> Unit,
    accessibilityServiceEnabled: Boolean,
    shizukuStatus: ShizukuStatus,
    openAccessibilitySettings: () -> Unit,
    fixShizuku: () -> Unit
) {
    val material = LocalDesign.current.system == DesignSystem.Material
    val scrollState = rememberScrollState()
    // so that turning it off and on again keeps the gesture
    var lastAction by rememberSaveable { mutableStateOf(StemPressType.SINGLE_PRESS) }

    StyledScaffold(
        title = stringResource(R.string.camera_remote),
        navigateBack = navigateBack
    ) { topPadding, bottomPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Spacer(modifier = Modifier.height(topPadding))

            StyledToggle(
                label = stringResource(R.string.camera_remote_toggle),
                description = stringResource(R.string.camera_remote_toggle_description),
                checked = cameraAction != null,
                onCheckedChange = { isEnabled ->
                    if (cameraAction != null) lastAction = cameraAction
                    onCameraActionChanged(if (isEnabled) lastAction else null)
                },
                header = true
            )

            if (cameraAction != null) {
                if (shizukuStatus != ShizukuStatus.READY) {
                    SetupNotice(
                        title = stringResource(R.string.camera_control_shizuku_needed),
                        text = stringResource(
                            if (shizukuStatus == ShizukuStatus.PERMISSION_NEEDED) R.string.shizuku_permission_needed else R.string.shizuku_not_running
                        ),
                        important = true,
                        actionLabel = stringResource(
                            if (shizukuStatus == ShizukuStatus.PERMISSION_NEEDED) R.string.allow else R.string.open_shizuku
                        ),
                        onAction = fixShizuku
                    )
                }

                StyledList(title = stringResource(R.string.camera_remote_how)) {
                    listOf(
                        R.string.camera_remote_step_open,
                        pressInstruction(cameraAction),
                        R.string.camera_remote_step_done
                    ).forEachIndexed { index, step ->
                        styledListItem(
                            contentText = stringResource(step),
                            leadingContent = { StepNumber(index + 1) }
                        )
                    }
                }

                if (material) {
                    Button(
                        onClick = openCamera,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    ) {
                        Icon(
                            imageVector = ExpressiveIcons.PhotoCamera,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp).size(20.dp)
                        )
                        Text(text = stringResource(R.string.camera_remote_open), style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    StyledButton(onClick = openCamera, modifier = Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.camera_remote_open), style = MaterialTheme.typography.labelMedium)
                    }
                }

                StyledChoiceGroup(
                    title = stringResource(R.string.camera_remote_gesture),
                    description = stringResource(R.string.camera_remote_gesture_description),
                    choices = listOf(
                        StyledChoice(StemPressType.SINGLE_PRESS, stringResource(R.string.one_press)),
                        StyledChoice(StemPressType.LONG_PRESS, stringResource(R.string.long_press))
                    ),
                    selected = cameraAction,
                    onSelected = { onCameraActionChanged(it) }
                )

                if (!accessibilityServiceEnabled) {
                    SetupNotice(
                        title = stringResource(R.string.accessibility_service),
                        text = stringResource(R.string.camera_control_accessibility_service_needed),
                        important = false,
                        actionLabel = stringResource(R.string.open_settings),
                        onAction = openAccessibilitySettings
                    )
                }
            }

            Spacer(modifier = Modifier.height(bottomPadding))
        }
    }
}

@Composable
private fun StepNumber(number: Int) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}
