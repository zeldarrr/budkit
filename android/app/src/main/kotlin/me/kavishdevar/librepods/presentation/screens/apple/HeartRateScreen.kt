package me.kavishdevar.librepods.presentation.screens.apple

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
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
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.HeartRateHero
import me.kavishdevar.librepods.presentation.components.apple.HeartRateHistorySection
import me.kavishdevar.librepods.presentation.components.apple.RollingNumber
import me.kavishdevar.librepods.presentation.components.apple.ShapedIcon
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.StyledIconButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.presentation.viewmodel.HeartRateHistory
import me.kavishdevar.librepods.presentation.viewmodel.HeartRateRange
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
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
        updateSettings = viewModel::updateSettings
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
) {
    val material = LocalDesign.current.system == DesignSystem.Material

    StyledScaffold(
        title = stringResource(R.string.heart_rate),
        navigateBack = navigateBack,
        // the hero has a button with the Material design
        actionButtons = if (material) emptyList() else listOf(
            { hazeInput ->
                StyledIconButton(
                    onClick = { if (hrmState == BuddyState.INACTIVE) startHr() else stopHr() },
                    hazeInput = hazeInput,
                ) {
                    AnimatedContent(
                        when (hrmState) {
                            BuddyState.INACTIVE -> LocalIcons.current.Play
                            BuddyState.WAITING -> LocalIcons.current.Circle
                            BuddyState.ACTIVE -> LocalIcons.current.Pause
                        }
                    ) {
                        Icon(
                            imageVector = it,
                            contentDescription = stringResource(
                                if (hrmState == BuddyState.INACTIVE) R.string.heart_rate_start else R.string.heart_rate_stop
                            ),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        )
    ) { topPadding, bottomPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding + 16.dp, bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (material) 24.dp else 16.dp)
        ) {
            item(key = "heart_rate") {
                if (material) {
                    HeartRateHero(
                        hrmState = hrmState,
                        worn = worn,
                        heartRate = heartRate,
                        onStart = startHr,
                        onStop = stopHr
                    )
                } else {
                    HeartRateItem(hrmState = hrmState, worn = worn, heartRate = heartRate)
                }
            }

            fun history() = item(key = "history") {
                HeartRateHistorySection(
                    range = heartRateRange,
                    onRangeChange = setHeartRateRange,
                    history = heartRateHistory
                )
            }

            if (material) history()

            item(key = "permission") { HealthConnectPermission() }

            item(key = "alert") {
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
            }

            if (!material) history()
        }
    }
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
                    icon = LocalIcons.current.VitalSigns,
                    shape = MaterialShapes.SoftBurst,
                    size = 48.dp,
                    iconSize = 24.dp
                )
            },
            orientation = StyledListItemOrientation.Vertical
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
            description = stringResource(R.string.heart_rate_bpm, sliderValue.floatValue.roundToInt()),
            independent = true
        )

        Text(
            text = stringResource(R.string.hrm_alert_warning),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

/** The current heart rate with the Apple design. */
@Composable
private fun HeartRateItem(hrmState: BuddyState, worn: Boolean, heartRate: () -> HeartRateSample?) {
    val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    AnimatedContent(
        targetState = hrmState,
        transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
        label = "hrm_state"
    ) { buddyState ->
        when (buddyState) {
            BuddyState.INACTIVE -> {}
            BuddyState.WAITING -> {
                Text(
                    text = stringResource(if (worn) R.string.waiting_ellipsis else R.string.heart_rate_not_worn),
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }

            BuddyState.ACTIVE -> {
                val sample = heartRate()
                val locale = LocalLocale.current.platformLocale
                val formatter = remember(locale) {
                    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "jms"), locale)
                }

                StyledListItem(
                    onClick = null,
                    content = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RollingNumber(
                                value = sample?.bpm ?: 0,
                                description = (sample?.bpm ?: 0).toString(),
                                style = MaterialTheme.typography.headlineMediumEmphasized
                            )
                            Text(
                                text = " bpm",
                                style = MaterialTheme.typography.headlineMediumEmphasized
                            )
                        }
                    },
                    supportingContent = {
                        if (sample != null) {
                            Text(
                                text = formatter.format(
                                    Instant.ofEpochMilli(sample.timestamp.toEpochMilliseconds()).atZone(ZoneId.systemDefault())
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    },
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.SoftBurst.toShape()),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LocalIcons.current.VitalSigns,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    },
                    orientation = StyledListItemOrientation.Vertical
                )
            }
        }
    }
}
