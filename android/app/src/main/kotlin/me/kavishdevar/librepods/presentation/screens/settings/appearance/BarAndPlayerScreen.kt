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

import me.kavishdevar.librepods.presentation.icons.iconOf
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.BarColor
import me.kavishdevar.librepods.data.app.BarLabels
import me.kavishdevar.librepods.data.app.BarLook
import me.kavishdevar.librepods.data.app.BarShape
import me.kavishdevar.librepods.data.app.BarStyle
import me.kavishdevar.librepods.data.app.CoverShape
import me.kavishdevar.librepods.data.app.PlayerBackground
import me.kavishdevar.librepods.data.app.PlayerLook
import me.kavishdevar.librepods.data.app.ProgressStyle
import me.kavishdevar.librepods.presentation.components.Section
import me.kavishdevar.librepods.presentation.components.SectionBar
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.screens.music.MusicIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

@Composable
fun BarAndPlayerScreen(viewModel: AppSettingsViewModel, navigateBack: (() -> Unit)?) {
    val uiState by viewModel.uiState.collectAsState()
    val bar = uiState.settings.look.bar
    val player = uiState.settings.look.player
    fun updateBar(transform: (BarLook) -> BarLook) = viewModel.updateSettings { it.copy(look = it.look.copy(bar = transform(it.look.bar))) }
    fun updatePlayer(transform: (PlayerLook) -> PlayerLook) = viewModel.updateSettings { it.copy(look = it.look.copy(player = transform(it.look.player))) }

    SettingsPage(title = stringResource(R.string.bar_and_player), navigateBack = navigateBack) {
        // the real one, to try it out
        var selected by rememberSaveable { mutableIntStateOf(1) }
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(36.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(top = 28.dp, bottom = if (bar.style == BarStyle.Docked) 0.dp else 12.dp)
        ) {
            SectionBar(
                bar,
                listOf(
                    Section(stringResource(R.string.section_airpods), iconOf(null)),
                    Section(stringResource(R.string.music), MusicIcons.Note),
                    Section(stringResource(R.string.settings), MaterialIcons.Settings)
                ),
                selected, onSelected = { selected = it }
            )
        }

        @Composable
        fun <T> choice(title: Int, selected: T, vararg choices: Pair<T, Int>, onSelected: (T) -> Unit) = StyledChoiceGroup(
            title = stringResource(title), choices = choices.map { (value, label) -> StyledChoice(value, stringResource(label)) }, selected = selected, onSelected = onSelected
        )

        choice(
            R.string.bar_style, bar.style, BarStyle.Floating to R.string.bar_floating, BarStyle.Segments to R.string.bar_segments, BarStyle.Docked to R.string.bar_docked
        ) { style -> updateBar { it.copy(style = style) } }
        choice(
            R.string.bar_labels, bar.labels, BarLabels.Selected to R.string.bar_labels_selected, BarLabels.Always to R.string.bar_labels_always,
            BarLabels.Never to R.string.bar_labels_never
        ) { labels -> updateBar { it.copy(labels = labels) } }
        choice(
            R.string.bar_shape, bar.shape, BarShape.Pill to R.string.shape_pill, BarShape.Cookie to R.string.shape_cookie, BarShape.Flower to R.string.shape_flower,
            BarShape.Sun to R.string.shape_sun
        ) { shape -> updateBar { it.copy(shape = shape) } }
        choice(
            R.string.bar_color, bar.color, BarColor.Soft to R.string.bar_color_soft, BarColor.Vivid to R.string.bar_color_vivid, BarColor.Contrast to R.string.bar_color_contrast
        ) { color -> updateBar { it.copy(color = color) } }
        StyledList {
            styledToggle(
                label = stringResource(R.string.bar_hides), checked = bar.hidesOnScroll,
                onCheckedChange = { checked -> updateBar { it.copy(hidesOnScroll = checked) } }
            )
        }
        choice(
            R.string.player_cover, player.cover, CoverShape.Rounded to R.string.shape_rounded, CoverShape.Disc to R.string.shape_disc,
            CoverShape.Cookie to R.string.shape_cookie, CoverShape.Flower to R.string.shape_flower
        ) { cover -> updatePlayer { it.copy(cover = cover) } }
        choice(
            R.string.player_progress, player.progress, ProgressStyle.Wavy to R.string.progress_wavy, ProgressStyle.Thick to R.string.progress_thick,
            ProgressStyle.Thin to R.string.progress_thin
        ) { progress -> updatePlayer { it.copy(progress = progress) } }
        choice(
            R.string.player_background, player.background, PlayerBackground.Gradient to R.string.background_gradient, PlayerBackground.Vivid to R.string.background_vivid,
            PlayerBackground.Plain to R.string.background_plain
        ) { background -> updatePlayer { it.copy(background = background) } }
    }
}
