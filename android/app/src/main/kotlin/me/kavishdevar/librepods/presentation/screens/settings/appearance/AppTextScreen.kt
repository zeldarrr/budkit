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

package me.kavishdevar.librepods.presentation.screens.settings.appearance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.AppFont
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.MorphingShape
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

@Composable
fun AppTextScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?
) {
    val uiState by viewModel.uiState.collectAsState()
    val look = uiState.settings.look

    fun updateLook(transform: (Look) -> Look) = viewModel.updateSettings { it.copy(look = transform(it.look)) }

    SettingsPage(
        title = stringResource(R.string.text),
        navigateBack = navigateBack
    ) {
        TextSample()

        StyledChoiceGroup(
            choices = listOf(
                StyledChoice(AppFont.GoogleSansFlex, stringResource(R.string.google_sans_flex)),
                StyledChoice(AppFont.System, stringResource(R.string.phone_font))
            ),
            selected = look.font,
            onSelected = { font -> updateLook { it.copy(font = font) } }
        )

        StyledList {
            styledListItem(
                content = {
                    LookSlider(
                        label = stringResource(R.string.text_size),
                        value = look.textScale * 100,
                        valueRange = 85f..130f,
                        step = 5,
                        onValueChange = { value -> updateLook { it.copy(textScale = value / 100) } }
                    )
                }
            )
        }

        AnimatedVisibility(visible = look.font == AppFont.GoogleSansFlex) {
            StyledList {
                styledListItem(
                    content = {
                        LookSlider(
                            label = stringResource(R.string.font_roundness),
                            value = look.fontRoundness,
                            valueRange = 0f..100f,
                            step = 10,
                            onValueChange = { value -> updateLook { it.copy(fontRoundness = value) } }
                        )
                    }
                )
                styledListItem(
                    content = {
                        LookSlider(
                            label = stringResource(R.string.font_width),
                            value = look.fontWidth,
                            valueRange = 75f..130f,
                            step = 1,
                            onValueChange = { value -> updateLook { it.copy(fontWidth = value) } }
                        )
                    }
                )
                styledListItem(
                    content = {
                        LookSlider(
                            label = stringResource(R.string.title_weight),
                            value = look.titleWeight,
                            valueRange = 400f..1000f,
                            step = 50,
                            unit = "",
                            onValueChange = { value -> updateLook { it.copy(titleWeight = value) } }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun TextSample() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer, roundedShape(28.dp))
            .padding(if (isCompact()) 16.dp else 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphingShape(
            polygon = MaterialShapes.Cookie9Sided,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(if (isCompact()) 64.dp else 84.dp)
        ) {
            Text(
                text = "Aa",
                style = MaterialTheme.typography.headlineMediumEmphasized,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.text_sample_title),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = stringResource(R.string.text_sample),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

/** All the text of the app changes with these, so it only does once the finger slows down. */
@Composable
private fun LookSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Int,
    onValueChange: (Float) -> Unit,
    unit: String = " %"
) {
    var position by remember(value) { mutableFloatStateOf(value) }
    val rounded = (position / step).roundToInt() * step
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentValue by rememberUpdatedState(value)

    LaunchedEffect(step) {
        snapshotFlow { (position / step).roundToInt() * step }.drop(1).collectLatest {
            delay(80.milliseconds)
            if (it != currentValue.roundToInt()) currentOnValueChange(it.toFloat())
        }
    }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyLargeEmphasized)
            Text(
                text = "$rounded$unit",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = position,
            onValueChange = { position = it },
            valueRange = valueRange,
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = "$rounded$unit"
            }
        )
    }
}
