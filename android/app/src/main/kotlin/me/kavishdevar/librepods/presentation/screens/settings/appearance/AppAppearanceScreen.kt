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
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.data.app.FontFamilyOption
import me.kavishdevar.librepods.data.app.IconStyle
import me.kavishdevar.librepods.data.app.NightTheme
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.AppleIcons
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

@Composable
fun AppAppearanceScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?,
    navigateToColors: () -> Unit,
    navigateToMoreOptions: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings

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

        StyledChoiceGroup(
            title = stringResource(R.string.design_system),
            choices = listOf(
                StyledChoice(DesignSystem.Apple, stringResource(R.string.apple)),
                StyledChoice(DesignSystem.Material, stringResource(R.string.material3e))
            ),
            selected = settings.designSystem,
            // the font and the icons go with it, but can be changed after
            onSelected = { designSystem ->
                val isApple = designSystem == DesignSystem.Apple
                viewModel.updateSettings {
                    it.copy(
                        designSystem = designSystem,
                        iconStyle = if (isApple) IconStyle.Apple else IconStyle.Material,
                        fontSettings = it.fontSettings.copy(
                            fontFamilyOption = if (isApple) FontFamilyOption.Inter else FontFamilyOption.RobotoFlexExpressive
                        )
                    )
                }
            }
        )

        StyledList {
            styledListItem(
                contentText = stringResource(R.string.color),
                onClick = navigateToColors,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Palette,
                    polygon = MaterialShapes.Cookie9Sided,
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
            styledListItem(
                contentText = stringResource(R.string.more_options),
                supportingText = stringResource(R.string.appearance_more_options_summary),
                orientation = StyledListItemOrientation.Vertical,
                onClick = navigateToMoreOptions,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Tune,
                    polygon = MaterialShapes.Cookie6Sided
                )
            )
        }
    }
}

/** What only a few people change. */
@Composable
fun AppAppearanceMoreScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?,
    navigateToBlur: () -> Unit,
    navigateToAccessibility: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val settings = uiState.settings

    SettingsPage(
        title = stringResource(R.string.more_options),
        navigateBack = navigateBack
    ) {
        StyledChoiceGroup(
            title = stringResource(R.string.icons),
            choices = listOf(
                StyledChoice(IconStyle.Material, stringResource(R.string.material_symbols), MaterialIcons.Settings),
                StyledChoice(IconStyle.Apple, stringResource(R.string.apple), AppleIcons.Settings)
            ),
            selected = settings.iconStyle,
            onSelected = { iconStyle -> viewModel.updateSettings { it.copy(iconStyle = iconStyle) } }
        )

        val fonts = listOf(
            FontFamilyOption.SystemDefault to R.string.system,
            FontFamilyOption.RobotoFlex to R.string.roboto_flex,
            FontFamilyOption.RobotoFlexExpressive to R.string.roboto_flex_expressive,
            FontFamilyOption.Inter to R.string.inter
        )
        StyledList(title = stringResource(R.string.font)) {
            fonts.forEach { (font, label) ->
                styledListItem(
                    contentText = stringResource(label),
                    selected = settings.fontSettings.fontFamilyOption == font,
                    onClick = { viewModel.updateSettings { it.copy(fontSettings = it.fontSettings.copy(fontFamilyOption = font)) } }
                )
            }
        }

        StyledList {
            styledListItem(
                contentText = stringResource(R.string.accessibility),
                onClick = navigateToAccessibility
            )
            styledListItem(
                contentText = stringResource(R.string.blur_and_glass_effects),
                onClick = navigateToBlur
            )
        }

        StyledList {
            styledToggle(
                label = stringResource(R.string.swipe_anywhere_to_go_back),
                checked = settings.swipeAnywhereForBack,
                onCheckedChange = { checked -> viewModel.updateSettings { it.copy(swipeAnywhereForBack = checked) } }
            )
            styledToggle(
                label = stringResource(R.string.use_highest_refresh_rate),
                checked = settings.useHighestRefreshRate,
                onCheckedChange = { checked -> viewModel.updateSettings { it.copy(useHighestRefreshRate = checked) } }
            )
        }
    }
}
