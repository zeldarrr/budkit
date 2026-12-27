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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.AppFont
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.data.app.MotionStyle
import me.kavishdevar.librepods.data.app.NightTheme
import me.kavishdevar.librepods.database.app.AppSettingsEntity
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

@Composable
fun AppAppearanceScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?,
    navigateToColors: () -> Unit,
    navigateToText: () -> Unit,
    navigateToShapes: () -> Unit,
    navigateToMoreOptions: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings
    val look = settings.look

    SettingsPage(
        title = stringResource(R.string.appearance),
        navigateBack = navigateBack
    ) {
        LookPresetPicker(
            selected = look,
            onSelected = { preset ->
                // the size of the text depends on the eyes of the user, not on their taste
                viewModel.updateSettings { it.copy(look = preset.copy(textScale = it.look.textScale)) }
            }
        )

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
                contentText = stringResource(R.string.text),
                supportingText = stringResource(
                    when (look.font) {
                        AppFont.GoogleSansFlex -> R.string.google_sans_flex
                        AppFont.System -> R.string.phone_font
                    }
                ),
                onClick = navigateToText,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Font,
                    polygon = MaterialShapes.Clover4Leaf,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            )
            styledListItem(
                contentText = stringResource(R.string.shapes_and_lists),
                supportingText = "${stringResource(look.corners.label)} · ${stringResource(look.listStyle.label)}",
                onClick = navigateToShapes,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Shapes,
                    polygon = MaterialShapes.Pentagon
                )
            )
            styledListItem(
                contentText = stringResource(R.string.more_options),
                supportingText = stringResource(R.string.appearance_more_options_summary),
                onClick = navigateToMoreOptions,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Tune,
                    polygon = MaterialShapes.Cookie6Sided
                )
            )
        }
    }
}

/** Animations, and what only a few people change. */
@Composable
fun AppAppearanceMoreScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings
    val look = settings.look

    fun updateLook(transform: (Look) -> Look) = viewModel.updateSettings { it.copy(look = transform(it.look)) }

    SettingsPage(
        title = stringResource(R.string.more_options),
        navigateBack = navigateBack
    ) {
        StyledChoiceGroup(
            title = stringResource(R.string.animations),
            choices = listOf(
                StyledChoice(MotionStyle.Expressive, stringResource(R.string.motion_expressive)),
                StyledChoice(MotionStyle.Standard, stringResource(R.string.motion_standard)),
                StyledChoice(MotionStyle.Reduced, stringResource(R.string.motion_reduced))
            ),
            selected = look.motion,
            onSelected = { motion -> updateLook { it.copy(motion = motion) } }
        )

        StyledList {
            styledToggle(
                label = stringResource(R.string.animated_shapes),
                description = stringResource(R.string.animated_shapes_description),
                checked = look.animatedShapes && look.motion != MotionStyle.Reduced,
                enabled = look.motion != MotionStyle.Reduced,
                onCheckedChange = { checked -> updateLook { it.copy(animatedShapes = checked) } }
            )
            styledToggle(
                label = stringResource(R.string.use_highest_refresh_rate),
                checked = settings.useHighestRefreshRate,
                onCheckedChange = { checked -> viewModel.updateSettings { it.copy(useHighestRefreshRate = checked) } }
            )
        }

        StyledList {
            styledToggle(
                label = stringResource(R.string.swipe_anywhere_to_go_back),
                checked = settings.swipeAnywhereForBack,
                onCheckedChange = { checked -> viewModel.updateSettings { it.copy(swipeAnywhereForBack = checked) } }
            )
            styledToggle(
                label = stringResource(R.string.differentiate_without_color),
                description = stringResource(R.string.differentiate_without_color_description),
                checked = settings.accessibilitySettings.differentiateWithoutColor,
                onCheckedChange = { checked ->
                    viewModel.updateSettings {
                        it.copy(accessibilitySettings = it.accessibilitySettings.copy(differentiateWithoutColor = checked))
                    }
                }
            )
        }

        StyledList {
            styledListItem(
                contentText = stringResource(R.string.reset_appearance),
                onClick = { viewModel.updateSettings { it.withDefaultAppearance() } }
            )
        }
    }
}

private fun AppSettingsEntity.withDefaultAppearance(): AppSettingsEntity {
    val defaults = AppSettingsEntity()
    return copy(
        nightMode = defaults.nightMode,
        look = defaults.look,
        colorStyle = defaults.colorStyle,
        paletteStyle = defaults.paletteStyle,
        overrideMaterialColor = defaults.overrideMaterialColor,
        contrastLevel = defaults.contrastLevel,
        amoledMode = defaults.amoledMode
    )
}
