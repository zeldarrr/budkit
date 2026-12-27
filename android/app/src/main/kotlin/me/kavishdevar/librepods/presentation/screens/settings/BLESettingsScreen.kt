package me.kavishdevar.librepods.presentation.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.ShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

@Composable
fun BLESettingsScreenRoute(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings

    BLESettingsScreen(
        navigateBack = navigateBack,
        scanMode = settings.bleScanMode,
        onScanModeChanged = { scanMode ->
            viewModel.updateSettings {
                it.copy(bleScanMode = scanMode)
            }
        },
        reportDelay = settings.bleReportDelay,
        onReportDelayChanged = { reportDelay ->
            viewModel.updateSettings {
                it.copy(bleReportDelay = reportDelay)
            }
        },
    )
}

@Composable
fun BLESettingsScreen(
    navigateBack: (() -> Unit)? = null,
    scanMode: Int,
    onScanModeChanged: (Int) -> Unit,
    reportDelay: Long,
    onReportDelayChanged: (Long) -> Unit,
) {
    val sliderValue = remember { mutableFloatStateOf(reportDelay.toFloat()) }

    LaunchedEffect(sliderValue) {
        snapshotFlow { sliderValue.floatValue }
            .drop(1)
            .debounce(1.seconds)
            .collect { newValue ->
                onReportDelayChanged(newValue.toLong())
            }
    }

    SettingsPage(
        title = stringResource(R.string.ble_settings),
        navigateBack = navigateBack
    ) {
        StyledListItem(
            contentText = stringResource(R.string.do_not_change),
            leadingContent = {
                ShapedIcon(
                    imageVector = Icons.Default.Warning,
                    polygon = MaterialShapes.SoftBurst,
                    containerColor = MaterialTheme.colorScheme.error
                )
            },
            colors = ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        )

        StyledList(title = stringResource(R.string.scanMode)) {
            styledListItem(
                onClick = { onScanModeChanged(0) },
                contentText = stringResource(R.string.low_power),
                supportingText = stringResource(R.string.ble_scan_mode_low_power_description),
                selected = scanMode == 0
            )
            styledListItem(
                onClick = { onScanModeChanged(1) },
                contentText = stringResource(R.string.balanced),
                supportingText = stringResource(R.string.ble_scan_mode_balanced_description),
                selected = scanMode == 1
            )
            styledListItem(
                onClick = { onScanModeChanged(2) },
                contentText = stringResource(R.string.low_latency),
                supportingText = stringResource(R.string.ble_scan_mode_low_latency_description),
                selected = scanMode == 2
            )
        }

        StyledSlider(
            label = stringResource(R.string.ble_report_delay),
            value = sliderValue.floatValue,
            onValueChange = { sliderValue.floatValue = it },
            valueRange = 50f..2500f,
            snapPoints = listOf(50f, 100f, 250f, 500f, 750f, 1000f, 1500f, 2000f, 2500f),
            description = "${sliderValue.floatValue.roundToInt()} ms"
        )
    }
}
