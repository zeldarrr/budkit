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

import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.data.app.HapticLevel
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.data.app.NightTheme
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.screens.music.MusicIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun AppAppearanceScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?,
    navigateToColors: () -> Unit,
    navigateToBarAndPlayer: () -> Unit,
    navigateToIntro: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings
    val look = settings.look

    fun updateLook(transform: (Look) -> Look) = viewModel.updateSettings { it.copy(look = transform(it.look)) }

    SettingsPage(
        title = stringResource(R.string.appearance),
        navigateBack = navigateBack
    ) {
        StyledChoiceGroup(
            choices = listOf(
                StyledChoice(NightTheme.Light, stringResource(R.string.light), SettingsIcons.LightMode),
                StyledChoice(NightTheme.System, stringResource(R.string.system), SettingsIcons.AutoMode),
                StyledChoice(NightTheme.Dark, stringResource(R.string.dark), SettingsIcons.DarkMode)
            ),
            selected = settings.nightMode,
            onSelected = { nightMode -> viewModel.updateSettings { it.copy(nightMode = nightMode) } }
        )

        StyledList {
            styledListItem(
                contentText = stringResource(R.string.colors),
                supportingText = stringResource(
                    when (settings.colorStyle) {
                        ColorStyle.Default -> R.string.default_option
                        ColorStyle.Wallpaper -> R.string.wallpaper
                        ColorStyle.Custom -> R.string.custom
                    }
                ),
                onClick = navigateToColors,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Palette,
                    polygon = MaterialShapes.Cookie9Sided,
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
            styledListItem(
                contentText = stringResource(R.string.bar_and_player),
                supportingText = stringResource(R.string.bar_and_player_summary),
                onClick = navigateToBarAndPlayer,
                leadingContent = leadingShapedIcon(
                    imageVector = MusicIcons.Queue,
                    polygon = MaterialShapes.Clover8Leaf,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            )
            styledListItem(
                contentText = stringResource(R.string.intro_animation),
                supportingText = stringResource(R.string.intro_animation_summary),
                onClick = navigateToIntro,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Sparkle,
                    polygon = MaterialShapes.SoftBurst,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            )
            styledToggle(
                label = stringResource(R.string.black_background),
                checked = settings.amoledMode,
                // it only changes the dark theme
                enabled = settings.nightMode != NightTheme.Light,
                onCheckedChange = { checked -> viewModel.updateSettings { it.copy(amoledMode = checked) } }
            )
            styledToggle(
                label = stringResource(R.string.compact_display),
                checked = look.compact,
                onCheckedChange = { checked -> updateLook { it.copy(compact = checked) } }
            )
            styledToggle(
                label = stringResource(R.string.reduced_animations),
                checked = look.reducedMotion,
                onCheckedChange = { checked -> updateLook { it.copy(reducedMotion = checked) } }
            )
        }

        TextSizeSlider(scale = look.textScale, onScaleChange = { scale -> updateLook { it.copy(textScale = scale) } })

        StyledChoiceGroup(
            title = stringResource(R.string.vibrations),
            choices = listOf(
                StyledChoice(HapticLevel.Off, stringResource(R.string.vibrations_off)),
                StyledChoice(HapticLevel.Light, stringResource(R.string.vibrations_light)),
                StyledChoice(HapticLevel.Strong, stringResource(R.string.vibrations_strong))
            ),
            selected = look.haptics,
            onSelected = { haptics -> updateLook { it.copy(haptics = haptics) } }
        )
    }
}

private val TextSizes = (85..130 step 5).map { it.toFloat() }

/** All the text of the app changes with it, so it only does once the finger slows down. */
@Composable
private fun TextSizeSlider(scale: Float, onScaleChange: (Float) -> Unit) {
    var percent by remember(scale) { mutableFloatStateOf((scale * 100).roundToInt().toFloat()) }
    val currentScale by rememberUpdatedState(scale)
    val currentOnScaleChange by rememberUpdatedState(onScaleChange)

    // the state is another one each time a size is applied
    val currentPercent by rememberUpdatedState(percent)
    LaunchedEffect(Unit) {
        snapshotFlow { currentPercent }.drop(1).collectLatest {
            delay(80.milliseconds)
            if (it != (currentScale * 100).roundToInt().toFloat()) currentOnScaleChange(it / 100)
        }
    }

    StyledSlider(
        label = stringResource(R.string.text_size),
        startLabel = "${percent.roundToInt()} %",
        value = percent,
        onValueChange = { percent = it },
        valueRange = TextSizes.first()..TextSizes.last(),
        snapPoints = TextSizes,
        // always on one of them
        snapThreshold = 2.5f
    )
}
