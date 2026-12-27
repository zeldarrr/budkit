package me.kavishdevar.librepods.presentation.screens.apple

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.data.heartrate.HeartRateSample
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.presentation.components.apple.HeartRateHero
import me.kavishdevar.librepods.presentation.components.apple.HeartRateHistorySection
import me.kavishdevar.librepods.presentation.components.apple.ShapedIcon
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledConfirmationDialog
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.presentation.viewmodel.HeartRateHistory
import me.kavishdevar.librepods.presentation.viewmodel.HeartRateRange
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun HeartRateRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val hrmState by viewModel.uiState.collectMappedAsState { it.state.hrmState }
    // only read by what displays it, it changes every second
    val heartRate = viewModel.uiState.collectMappedAsState { it.state.currentHeartRate }
    val settings by viewModel.uiState.collectMappedAsState { it.settings }
    val worn by viewModel.uiState.collectMappedAsState { uiState ->
        uiState.state.componentState.any { it.status == ComponentStatus.IN_EAR }
    }

    val heartRateRange by viewModel.heartRateRange.collectAsState()
    val heartRateHistory by viewModel.heartRateHistory.collectAsState()

    HeartRateScreen(
        hrmState = hrmState,
        worn = worn,
        heartRate = { heartRate.value },
        settings = settings,
        heartRateRange = heartRateRange,
        heartRateHistory = heartRateHistory,
        navigateBack = navigateBack,
        startHr = viewModel::startHr,
        stopHr = viewModel::stopHr,
        setHeartRateRange = viewModel::setHeartRateRange,
        updateSettings = viewModel::updateSettings,
        clearHistory = viewModel::clearHeartRateHistory
    )
}

@Composable
fun HeartRateScreen(
    hrmState: BuddyState,
    worn: Boolean,
    heartRate: () -> HeartRateSample?,
    settings: AppleSettings,
    heartRateRange: HeartRateRange,
    heartRateHistory: HeartRateHistory?,
    navigateBack: (() -> Unit)?,
    startHr: () -> Unit,
    stopHr: () -> Unit,
    setHeartRateRange: (HeartRateRange) -> Unit,
    updateSettings: (transform: (AppleSettings) -> AppleSettings) -> Unit,
    clearHistory: () -> Unit,
) {
    SettingsPage(
        title = stringResource(R.string.heart_rate),
        navigateBack = navigateBack
    ) {
        HeartRateHero(
            hrmState = hrmState,
            worn = worn,
            heartRate = heartRate,
            onStart = startHr,
            onStop = stopHr
        )

        HeartRateHistorySection(
            range = heartRateRange,
            onRangeChange = setHeartRateRange,
            history = heartRateHistory
        )

        HealthConnectPermission()

        HeartRateAlert(
            enabled = settings.hrmAlertEnabled,
            onEnabledChange = { enabled ->
                updateSettings { it.copy(hrmAlertEnabled = enabled) }
                if (enabled && hrmState == BuddyState.INACTIVE) startHr()
            },
            measuring = hrmState != BuddyState.INACTIVE,
            threshold = settings.hrmAlertThreshold,
            onThresholdChange = { threshold -> updateSettings { it.copy(hrmAlertThreshold = threshold) } }
        )

        ClearHistory(onClear = clearHistory)
    }
}

@Composable
private fun ClearHistory(onClear: () -> Unit) {
    val isAsking = remember { mutableStateOf(false) }

    StyledListItem(contentText = stringResource(R.string.clear_heart_rate), onClick = { isAsking.value = true })

    StyledConfirmationDialog(
        showDialog = isAsking,
        title = stringResource(R.string.clear_heart_rate),
        message = stringResource(R.string.clear_heart_rate_description),
        confirmText = stringResource(R.string.erase),
        onConfirm = {
            isAsking.value = false
            onClear()
        }
    )
}

@Composable
private fun HealthConnectPermission() {
    val healthPermissions = rememberPermissionState(HealthPermission.getWritePermission(HeartRateRecord::class))

    AnimatedVisibility(visible = !healthPermissions.status.isGranted) {
        StyledListItem(
            contentText = stringResource(R.string.permission_healthconnect),
            onClick = { healthPermissions.launchPermissionRequest() },
            supportingText = stringResource(R.string.permission_description_healthconnect),
            leadingContent = {
                ShapedIcon(
                    icon = MaterialIcons.VitalSigns,
                    shape = MaterialShapes.SoftBurst,
                    size = 48.dp,
                    iconSize = 24.dp
                )
            }
        )
    }
}

@Composable
private fun HeartRateAlert(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    measuring: Boolean,
    threshold: Int,
    onThresholdChange: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StyledToggle(
            label = stringResource(R.string.heart_rate_alert),
            description = stringResource(R.string.hrm_alert_description),
            checked = enabled,
            onCheckedChange = onEnabledChange,
        )

        AnimatedVisibility(visible = enabled && !measuring) {
            Text(
                text = stringResource(R.string.heart_rate_alerts_disabled_warning),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        val sliderValue = remember { mutableFloatStateOf(threshold.toFloat()) }

        LaunchedEffect(sliderValue) {
            snapshotFlow { sliderValue.floatValue }
                .drop(1)
                .debounce(250.milliseconds)
                .collect { onThresholdChange(it.toInt()) }
        }

        StyledSlider(
            label = stringResource(R.string.heart_rate_alert_threshold),
            value = sliderValue.floatValue,
            onValueChange = { sliderValue.floatValue = it },
            valueRange = 120f..200f,
            description = stringResource(R.string.heart_rate_bpm, sliderValue.floatValue.roundToInt())
        )

        Text(
            text = stringResource(R.string.hrm_alert_warning),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}
