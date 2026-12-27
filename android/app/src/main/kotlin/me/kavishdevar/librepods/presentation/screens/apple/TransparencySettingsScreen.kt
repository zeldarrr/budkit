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

import android.annotation.SuppressLint
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.att.types.TransparencySettings
import me.kavishdevar.librepods.core.bluetooth.att.types.leftAmplification
import me.kavishdevar.librepods.core.bluetooth.att.types.parseTransparencySettingsResponse
import me.kavishdevar.librepods.core.bluetooth.att.types.rightAmplification
import me.kavishdevar.librepods.core.bluetooth.att.types.sendTransparencySettings
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledSectionTitle
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.design.rememberSliderNotches
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

private const val TAG = "TransparencySettings"

@SuppressLint("DefaultLocale")
@Composable
fun TransparencySettingsScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }

    val state = uiState.state

    val enabled = rememberSaveable { mutableStateOf(false) }
    val amplificationSliderValue = rememberSaveable { mutableFloatStateOf(0.5f) }
    val balanceSliderValue = rememberSaveable { mutableFloatStateOf(0.5f) }
    val toneSliderValue = rememberSaveable { mutableFloatStateOf(0.5f) }
    val ambientNoiseReductionSliderValue = rememberSaveable { mutableFloatStateOf(0.0f) }
    val conversationBoostEnabled = rememberSaveable { mutableStateOf(false) }
    val eq = rememberSaveable(
        saver = Saver(
            save = { it.value.toList() },
            restore = { mutableStateOf(it.toFloatArray()) }
        )
    ) { mutableStateOf(FloatArray(8)) }

//        val phoneMediaEQ = rememberSaveable(
//            saver = Saver(
//                save = { it.value.toList() },
//                restore = { mutableStateOf(it.toFloatArray()) }
//            )
//        ) { mutableStateOf(FloatArray(8) { 0.5f }) }

    fun currentValues() = listOf(
        enabled.value,
        amplificationSliderValue.floatValue,
        balanceSliderValue.floatValue,
        toneSliderValue.floatValue,
        conversationBoostEnabled.value,
        ambientNoiseReductionSliderValue.floatValue,
        eq.value
    )

    // What AirPods are known to have. Only a difference with it, so an edit of the user, is ever sent.
    val syncedValues = remember { mutableStateOf<List<Any>?>(null) }

    val transparencySettings = remember {
        mutableStateOf(
            TransparencySettings(
                enabled = enabled.value,
                leftEQ = eq.value,
                rightEQ = eq.value,
                leftAmplification = amplificationSliderValue.floatValue + (0.5f - balanceSliderValue.floatValue) * amplificationSliderValue.floatValue * 2,
                rightAmplification = amplificationSliderValue.floatValue + (balanceSliderValue.floatValue - 0.5f) * amplificationSliderValue.floatValue * 2,
                leftTone = toneSliderValue.floatValue,
                rightTone = toneSliderValue.floatValue,
                leftConversationBoost = conversationBoostEnabled.value,
                rightConversationBoost = conversationBoostEnabled.value,
                leftAmbientNoiseReduction = ambientNoiseReductionSliderValue.floatValue,
                rightAmbientNoiseReduction = ambientNoiseReductionSliderValue.floatValue,
                netAmplification = amplificationSliderValue.floatValue,
                balance = balanceSliderValue.floatValue
            )
        )
    }

    LaunchedEffect(
        enabled.value,
        amplificationSliderValue.floatValue,
        balanceSliderValue.floatValue,
        toneSliderValue.floatValue,
        conversationBoostEnabled.value,
        ambientNoiseReductionSliderValue.floatValue,
        eq.value
    ) {
        val values = currentValues()
        if (syncedValues.value == null || syncedValues.value == values) return@LaunchedEffect
        syncedValues.value = values
        transparencySettings.value = TransparencySettings(
            enabled = enabled.value,
            leftEQ = eq.value,
            rightEQ = eq.value,
            leftAmplification = leftAmplification(amplificationSliderValue.floatValue, balanceSliderValue.floatValue),
            rightAmplification = rightAmplification(amplificationSliderValue.floatValue, balanceSliderValue.floatValue),
            leftTone = toneSliderValue.floatValue,
            rightTone = toneSliderValue.floatValue,
            leftConversationBoost = conversationBoostEnabled.value,
            rightConversationBoost = conversationBoostEnabled.value,
            leftAmbientNoiseReduction = ambientNoiseReductionSliderValue.floatValue,
            rightAmbientNoiseReduction = ambientNoiseReductionSliderValue.floatValue,
            netAmplification = amplificationSliderValue.floatValue,
            balance = balanceSliderValue.floatValue
        )
        Log.d("TransparencySettings", "Updated settings: ${transparencySettings.value}")
        sendTransparencySettings(viewModel::writeATTCharacteristic, transparencySettings.value)
    }

    LaunchedEffect(state.transparencyData) {
        val parsedSettings = parseTransparencySettingsResponse(data = state.transparencyData) ?: return@LaunchedEffect
        Log.d(TAG, "Initial transparency settings: $parsedSettings")
        enabled.value = parsedSettings.enabled
        amplificationSliderValue.floatValue = parsedSettings.netAmplification
        balanceSliderValue.floatValue = parsedSettings.balance
        toneSliderValue.floatValue = parsedSettings.leftTone
        ambientNoiseReductionSliderValue.floatValue =
            parsedSettings.leftAmbientNoiseReduction
        conversationBoostEnabled.value = parsedSettings.leftConversationBoost
        if (!eq.value.contentEquals(parsedSettings.leftEQ)) {
            eq.value = parsedSettings.leftEQ.copyOf()
        }
        syncedValues.value = currentValues()
    }

    SettingsPage(
        title = stringResource(R.string.customize_transparency_mode),
        navigateBack = navigateBack
    ) {
        if (uiState.vendorIdHook) {
            StyledToggle(
                label = stringResource(R.string.transparency_mode),
                checked = enabled.value,
                description = stringResource(R.string.customize_transparency_mode_description),
                onCheckedChange = { enabled.value = it }
            )

            StyledSlider(
                label = stringResource(R.string.amplification),
                valueRange = -1f..1f,
                value = amplificationSliderValue.floatValue,
                onValueChange = {
                    amplificationSliderValue.floatValue = it
                },
                startImageVector = MaterialIcons.SpeakerMin,
                endImageVector = MaterialIcons.SpeakerMax
            )

            StyledSlider(
                label = stringResource(R.string.balance),
                valueRange = -1f..1f,
                value = balanceSliderValue.floatValue,
                onValueChange = {
                    balanceSliderValue.floatValue = it
                },
                snapPoints = listOf(-1f, 0f, 1f),
                startLabel = stringResource(R.string.left),
                endLabel = stringResource(R.string.right)
            )

            StyledSlider(
                label = stringResource(R.string.tone),
                valueRange = -1f..1f,
                value = toneSliderValue.floatValue,
                onValueChange = {
                    toneSliderValue.floatValue = it
                },
                startLabel = stringResource(R.string.darker),
                endLabel = stringResource(R.string.brighter)
            )

            StyledSlider(
                label = stringResource(R.string.ambient_noise_reduction),
                valueRange = 0f..1f,
                value = ambientNoiseReductionSliderValue.floatValue,
                onValueChange = {
                    ambientNoiseReductionSliderValue.floatValue = it
                },
                startLabel = stringResource(R.string.less),
                endLabel = stringResource(R.string.more)
            )

            StyledToggle(
                label = stringResource(R.string.conversation_boost),
                checked = conversationBoostEnabled.value,
                description = stringResource(R.string.conversation_boost_description),
                onCheckedChange = { conversationBoostEnabled.value = it }
            )

            Column {
                StyledSectionTitle(text = stringResource(R.string.equalizer))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, roundedShape(28.dp))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    for (i in 0 until 8) {
                        EqualizerBandSlider(
                            label = stringResource(R.string.band_label, i + 1),
                            value = eq.value[i],
                            onValueChange = { newVal ->
                                val newEQ = eq.value.copyOf()
                                newEQ[i] = newVal
                                eq.value = newEQ
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerBandSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val buzz = LocalBuzz.current
    val notches = rememberSliderNotches(0f..100f)
    val valueText = String.format(LocalLocale.current.platformLocale, "%.2f", value)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value,
            onValueChange = {
                notches.feel(from = value, to = it)?.let(buzz)
                onValueChange(it)
            },
            onValueChangeFinished = notches::reset,
            valueRange = 0f..100f,
            modifier = Modifier.semantics { contentDescription = label }
        )
    }
}
