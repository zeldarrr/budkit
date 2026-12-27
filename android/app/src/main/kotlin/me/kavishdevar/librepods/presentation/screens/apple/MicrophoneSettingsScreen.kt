package me.kavishdevar.librepods.presentation.screens.apple

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.ShizukuToggle
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.PageHero
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

@Composable
fun MicrophoneSettingsRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val id = ControlCommandIdentifier.MIC_MODE

    val selectedMode by viewModel.uiState.collectMappedAsState { it.state.controlStates[id]?.getOrNull(0)?.toInt() ?: 0 }
    val virtualMicrophoneEnabled by viewModel.uiState.collectMappedAsState { it.settings.virtualMicrophoneEnabled }

    MicrophoneSettingsScreen(
        navigateBack = navigateBack,
        selectedMode = selectedMode,
        onMicrophoneSettingsChanged = {
            viewModel.setControlCommand(id, it)
        },
        virtualMicrophoneEnabled = virtualMicrophoneEnabled,
        onVirtualMicrophoneEnabledChanged = { enabled ->
            viewModel.updateSettings { it.copy(virtualMicrophoneEnabled = enabled) }
        }
    )
}

@Composable
fun MicrophoneSettingsScreen(
    navigateBack: (() -> Unit)?,
    selectedMode: Int,
    onMicrophoneSettingsChanged: (Int) -> Unit,
    virtualMicrophoneEnabled: Boolean,
    onVirtualMicrophoneEnabledChanged: (Boolean) -> Unit
) {
    val scrollState = rememberScrollState()

    StyledScaffold(
        title = stringResource(R.string.microphone),
        navigateBack = navigateBack
    ) { topPadding, bottomPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(top = 8.dp)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(topPadding))

            if (LocalDesign.current.system == DesignSystem.Material) {
                PageHero(icon = ExpressiveIcons.Mic)
            }

            StyledList(title = stringResource(R.string.microphone_mode)) {
                styledListItem(
                    contentText = stringResource(R.string.microphone_automatic),
                    selected = selectedMode == 0,
                    onClick = { onMicrophoneSettingsChanged(0) }
                )

                styledListItem(
                    contentText = stringResource(R.string.microphone_always_right),
                    selected = selectedMode == 1,
                    onClick = { onMicrophoneSettingsChanged(1) }
                )

                styledListItem(
                    contentText = stringResource(R.string.microphone_always_left),
                    selected = selectedMode == 2,
                    onClick = { onMicrophoneSettingsChanged(2) }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            ShizukuToggle(
                label = stringResource(R.string.virtual_microphone),
                description = stringResource(R.string.virtual_microphone_description),
                checked = virtualMicrophoneEnabled,
                onCheckedChange = onVirtualMicrophoneEnabledChanged
            )

            Spacer(modifier = Modifier.height(bottomPadding))
        }
    }
}
