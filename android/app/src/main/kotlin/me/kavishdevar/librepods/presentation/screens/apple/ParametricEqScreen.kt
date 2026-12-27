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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.audio.EqText
import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.data.EqBandType
import me.kavishdevar.librepods.core.data.EqTuning
import me.kavishdevar.librepods.core.data.ParametricEq
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.presentation.components.ShizukuToggle
import me.kavishdevar.librepods.presentation.components.apple.ChoiceGroup
import me.kavishdevar.librepods.presentation.components.apple.EqualizerGraph
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.frequencyToPosition
import me.kavishdevar.librepods.presentation.components.apple.positionToFrequency
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ParametricEqRoute(viewModel: AppleViewModel, navigateBack: (() -> Unit)?, navigateToAirPodsEq: () -> Unit) {
    // what is changed here is kept by the screen
    val settings = remember(viewModel) { viewModel.uiState.value.settings }
    val model by viewModel.uiState.collectMappedAsState { it.metadata.model }
    val hasAirPodsEq by viewModel.uiState.collectMappedAsState { (it.metadata.version3.firstOrNull()?.digitToIntOrNull() ?: 0) >= 9 }

    ParametricEqScreen(
        saved = settings.parametricEq,
        // they are only for this model
        hasTunings = model == AirPodsModel.AIRPODS_PRO_3,
        save = { eq -> viewModel.updateSettings { it.copy(parametricEq = eq) } },
        // it is always exact with the first one, and never with the second one
        canChooseExact = !settings.mediaSpatializerEnabled,
        navigateBack = navigateBack,
        navigateToAirPodsEq = if (hasAirPodsEq) navigateToAirPodsEq else null
    )
}

@Composable
fun ParametricEqScreen(
    saved: ParametricEq,
    hasTunings: Boolean,
    save: (ParametricEq) -> Unit,
    canChooseExact: Boolean,
    navigateBack: (() -> Unit)?,
    navigateToAirPodsEq: (() -> Unit)?
) {
    var eq by remember { mutableStateOf(saved) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val currentSave by rememberUpdatedState(save)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    // heard while dragging, but not saved for each pixel
    LaunchedEffect(Unit) {
        snapshotFlow { eq }.drop(1).conflate().collect {
            currentSave(it)
            delay(80.milliseconds)
        }
    }
    DisposableEffect(Unit) {
        onDispose { currentSave(eq) }
    }

    val index = selected.coerceIn(0, eq.bands.lastIndex.coerceAtLeast(0))
    val band = eq.bands.getOrNull(index)

    fun setBands(bands: List<EqBand>) {
        // nobody changes it to not hear it
        eq = eq.copy(isEnabled = eq.isEnabled || bands.isNotEmpty(), bands = bands, tuning = null)
    }

    fun change(at: Int, transform: (EqBand) -> EqBand) =
        setBands(eq.bands.mapIndexed { i, band -> if (i == at) transform(band).coerced() else band })

    SettingsPage(
        title = stringResource(R.string.equalizer),
        navigateBack = navigateBack,
        snackbarHostState = snackbar,
        fitKey = eq.bands.isEmpty() to eq.tuning
    ) {
        StyledToggle(
            label = stringResource(R.string.parametric_eq_use),
            checked = eq.isEnabled,
            onCheckedChange = { eq = eq.copy(isEnabled = it) },
            header = true
        )

        val tuning = eq.tuning
        if (hasTunings || tuning != null) {
            ChoiceGroup(
                title = stringResource(R.string.eq_tuning),
                description = stringResource(
                    when (tuning) {
                        null -> R.string.eq_tuning_description
                        EqTuning.HARMAN -> R.string.eq_tuning_harman_description
                        EqTuning.IEF -> R.string.eq_tuning_ief_description
                        EqTuning.JM1 -> R.string.eq_tuning_jm1_description
                    }
                ),
                options = mapOf(
                    null to stringResource(R.string.eq_tuning_mine),
                    EqTuning.HARMAN to "Harman",
                    EqTuning.IEF to "Crinacle",
                    EqTuning.JM1 to "JM-1"
                ),
                selected = tuning,
                onSelected = { eq = eq.copy(tuning = it, isEnabled = it != null || eq.isEnabled) }
            )
        }

        EqualizerGraph(
            bands = tuning?.bands ?: eq.bands,
            editable = tuning == null,
            selected = index,
            onSelected = { selected = it },
            onBandChange = { at, frequency, gain -> change(at) { it.copy(frequency = frequency, gain = gain) } },
            enabled = eq.isEnabled,
            height = if (isCompact()) 180.dp else 220.dp,
            description = stringResource(if (tuning == null) R.string.parametric_eq_graph else R.string.eq_tuning_graph)
        )

        if (tuning == null) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExpressiveButton(
                    text = stringResource(R.string.eq_add_band),
                    icon = ExpressiveIcons.Add,
                    onClick = {
                        setBands(eq.bands + EqBand(frequency = widestGap(eq.bands)))
                        selected = eq.bands.lastIndex
                    },
                    enabled = eq.bands.size < ParametricEq.MAX_BANDS,
                    modifier = Modifier.weight(1f)
                )
                if (band != null) {
                    ExpressiveButton(
                        text = stringResource(R.string.eq_remove_band, index + 1),
                        icon = ExpressiveIcons.Delete,
                        onClick = {
                            setBands(eq.bands.filterIndexed { i, _ -> i != index })
                            selected = (index - 1).coerceAtLeast(0)
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (band != null) BandEditor(number = index + 1, band = band, onChange = { new -> change(index) { new } })

            val presets = presets()
            ChoiceGroup(
                title = stringResource(R.string.eq_presets),
                options = presets.mapValues { stringResource(it.value) },
                selected = eq.bands,
                onSelected = {
                    setBands(it)
                    selected = 0
                }
            )
        } else {
            val replaced = stringResource(R.string.eq_replaced)
            val undo = stringResource(R.string.undo)
            ExpressiveButton(
                text = stringResource(R.string.eq_customize),
                icon = ExpressiveIcons.Tune,
                onClick = {
                    val previous = eq
                    eq = eq.copy(bands = tuning.bands, tuning = null)
                    selected = 0
                    if (previous.bands.isNotEmpty() && previous.bands != tuning.bands) scope.launch {
                        val result = snackbar.showSnackbar(replaced, undo, duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) eq = previous
                    }
                },
                colors = ButtonDefaults.filledTonalButtonColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (canChooseExact) {
            ShizukuToggle(
                label = stringResource(R.string.eq_exact),
                description = stringResource(R.string.eq_exact_description),
                checked = eq.isExact,
                onCheckedChange = { eq = eq.copy(isExact = it) }
            )
        }

        val shownBands = tuning?.bands ?: eq.bands
        val copied = stringResource(R.string.eq_copied)
        val nothingToPaste = stringResource(R.string.eq_nothing_to_paste)
        val clipboard = remember { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
        StyledList(key = shownBands.isEmpty()) {
            styledListItem(
                contentText = stringResource(R.string.eq_paste),
                supportingText = stringResource(R.string.eq_paste_description),
                onClick = {
                    val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                    val bands = text?.let { EqText.parse(it.toString()) }
                    if (bands != null) {
                        setBands(bands.take(ParametricEq.MAX_BANDS))
                        selected = 0
                    } else scope.launch { snackbar.showSnackbar(nothingToPaste) }
                }
            )
            if (shownBands.isNotEmpty()) {
                styledListItem(
                    contentText = stringResource(R.string.eq_copy),
                    onClick = {
                        clipboard.setPrimaryClip(ClipData.newPlainText("EQ", EqText.format(shownBands)))
                        scope.launch { snackbar.showSnackbar(copied) }
                    }
                )
            }
            if (navigateToAirPodsEq != null) {
                styledListItem(
                    contentText = stringResource(R.string.equalizer_airpods),
                    supportingText = stringResource(R.string.equalizer_airpods_description),
                    onClick = navigateToAirPodsEq
                )
            }
        }
    }
}

@Composable
private fun BandEditor(number: Int, band: EqBand, onChange: (EqBand) -> Unit) {
    val locale = LocalLocale.current.platformLocale

    ChoiceGroup(
        title = stringResource(R.string.eq_band, number),
        options = mapOf(
            EqBandType.LOW_SHELF to stringResource(R.string.eq_low_shelf),
            EqBandType.PEAK to stringResource(R.string.eq_peak),
            EqBandType.HIGH_SHELF to stringResource(R.string.eq_high_shelf)
        ),
        selected = band.type,
        onSelected = { onChange(band.copy(type = it)) }
    )

    Column {
        StyledSlider(
            startLabel = stringResource(R.string.eq_frequency),
            endLabel = frequencyText(band.frequency, locale),
            value = frequencyToPosition(band.frequency),
            onValueChange = { onChange(band.copy(frequency = roundFrequency(positionToFrequency(it)))) },
            valueRange = 0f..1f,
            index = 0,
            count = 3
        )
        StyledSlider(
            startLabel = stringResource(R.string.eq_gain),
            endLabel = String.format(locale, "%+.1f dB", band.gain),
            value = band.gain,
            onValueChange = { onChange(band.copy(gain = (it * 10).roundToInt() / 10f)) },
            valueRange = -EqBand.MAX_GAIN..EqBand.MAX_GAIN,
            snapPoints = listOf(0f),
            index = 1,
            count = 3
        )
        StyledSlider(
            startLabel = stringResource(R.string.eq_q),
            endLabel = String.format(locale, "Q %.2f", band.q),
            value = ln(band.q / EqBand.MIN_Q) / ln(Q_RATIO),
            onValueChange = { onChange(band.copy(q = (EqBand.MIN_Q * Q_RATIO.pow(it) * 100).roundToInt() / 100f)) },
            valueRange = 0f..1f,
            index = 2,
            count = 3
        )
    }
}

private const val Q_RATIO = EqBand.MAX_Q / EqBand.MIN_Q

/** Two digits are more precise than what can be heard. */
private fun roundFrequency(frequency: Float): Float {
    val step = if (frequency < 200) 1 else if (frequency < 2_000) 10 else 100
    return (frequency / step).roundToInt() * step.toFloat()
}

private fun frequencyText(frequency: Float, locale: Locale) =
    if (frequency < 1_000) "${frequency.roundToInt()} Hz" else String.format(locale, "%.2f kHz", frequency / 1_000)

/** Where a new band doesn't cover another one. */
private fun widestGap(bands: List<EqBand>): Float {
    if (bands.isEmpty()) return 1_000f
    val positions = listOf(0f) + bands.map { frequencyToPosition(it.frequency) }.sorted() + 1f
    val (start, end) = positions.zipWithNext().maxBy { (start, end) -> end - start }
    return roundFrequency(positionToFrequency((start + end) / 2))
}

private fun presets(): Map<List<EqBand>, Int> = linkedMapOf(
    emptyList<EqBand>() to R.string.eq_preset_flat,
    listOf(EqBand(EqBandType.LOW_SHELF, 100f, 5f, 0.7f)) to R.string.eq_preset_bass,
    listOf(EqBand(EqBandType.LOW_SHELF, 150f, -3f, 0.7f), EqBand(EqBandType.PEAK, 2_800f, 4f, 0.8f)) to R.string.eq_preset_voice,
    listOf(EqBand(EqBandType.HIGH_SHELF, 7_000f, 4f, 0.7f)) to R.string.eq_preset_treble,
    listOf(EqBand(EqBandType.PEAK, 3_500f, -3f, 1f), EqBand(EqBandType.HIGH_SHELF, 7_000f, -4f, 0.7f)) to R.string.eq_preset_soft
)

@Preview
@Composable
private fun ParametricEqScreenPreview() {
    LibrePodsTheme {
        ParametricEqScreen(
            saved = ParametricEq(
                isEnabled = true,
                bands = listOf(
                    EqBand(EqBandType.LOW_SHELF, 100f, 5f, 0.7f), EqBand(EqBandType.PEAK, 2_800f, -4f, 1.4f),
                    EqBand(EqBandType.HIGH_SHELF, 9_000f, 3f, 0.7f)
                )
            ),
            hasTunings = true,
            save = {},
            canChooseExact = true,
            navigateBack = {},
            navigateToAirPodsEq = {}
        )
    }
}
