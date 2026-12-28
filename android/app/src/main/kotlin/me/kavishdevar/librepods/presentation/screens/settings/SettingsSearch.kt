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

package me.kavishdevar.librepods.presentation.screens.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.presentation.navigation.DeviceScreen
import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.navigation.worksWithoutConnection
import java.text.Normalizer

/** A setting, and the page where it is. */
private class Setting(@param:StringRes val title: Int, @param:StringRes val description: Int?, val screen: (MacAddress) -> Screen)

private val settings = listOf(
    Setting(R.string.media_spatializer, R.string.surround_summary) { Screen.Sound(it) },
    Setting(R.string.equalizer, R.string.parametric_eq_description) { Screen.ParametricEqualizer(it) },
    Setting(R.string.scenes, R.string.scenes_summary) { Screen.Scenes(it) },
    Setting(R.string.spatial_view, R.string.spatial_view_description) { Screen.SpatialView(it) },
    Setting(R.string.conversation_awareness, R.string.conversation_awareness_description) { Screen.Conversation(it) },
    Setting(R.string.conversation_awareness_pause_music, R.string.conversation_awareness_pause_music_description) { Screen.Conversation(it) },
    Setting(R.string.conversation_awareness_volume, null) { Screen.Conversation(it) },
    Setting(R.string.personalized_volume, R.string.personalized_volume_description) { Screen.SoundMore(it) },
    Setting(R.string.noise_cancellation_single_airpod, R.string.noise_cancellation_single_airpod_description) { Screen.SoundMore(it) },
    Setting(R.string.tone_volume, null) { Screen.SoundMore(it) },
    Setting(R.string.press_and_hold, R.string.controls_summary) { Screen.Controls(it) },
    Setting(R.string.head_gestures, null) { Screen.HeadTracking(it) },
    Setting(R.string.camera_remote, null) { Screen.CameraControl(it) },
    Setting(R.string.gesture_speed, null) { Screen.GestureSpeed(it) },
    Setting(R.string.volume_control, null) { Screen.ControlsMore(it) },
    Setting(R.string.hang_up_during_call, null) { Screen.ControlsMore(it) },
    Setting(R.string.microphone, R.string.microphone_mode) { Screen.MicrophoneSettings(it) },
    Setting(R.string.hearing, R.string.hearing_summary) { Screen.HearingProtection(it) },
    Setting(R.string.heart_rate, null) { Screen.HeartRate(it) },
    Setting(R.string.recorder, R.string.recorder_description) { Screen.Recording(it) },
    Setting(R.string.find, R.string.find_summary) { Screen.Find(it) },
    Setting(R.string.lost_bud_alert, null) { Screen.Find(it) },
    Setting(R.string.left_behind_alert, null) { Screen.Find(it) },
    Setting(R.string.intercom, R.string.intercom_summary) { Screen.Intercom(it) },
    Setting(R.string.head_mouse, R.string.head_mouse_summary) { Screen.HeadMouse(it) },
    Setting(R.string.ear_detection, null) { Screen.Connection(it) },
    Setting(R.string.connection_and_battery, R.string.connection_and_battery_summary) { Screen.Connection(it) },
    Setting(R.string.optimized_charging, null) { Screen.Connection(it) },
    Setting(R.string.rename, R.string.name) { Screen.Rename(it) },
    Setting(R.string.popups, R.string.popups_summary) { Screen.Popups(it) },
    Setting(R.string.serial_number, R.string.about) { Screen.About(it) },
    Setting(R.string.appearance, R.string.appearance_summary) { Screen.AppAppearance },
    Setting(R.string.colors, R.string.appearance) { Screen.AppColorSettings },
    Setting(R.string.text_size, R.string.appearance) { Screen.AppAppearance },
    Setting(R.string.compact_display, R.string.appearance) { Screen.AppAppearance },
    Setting(R.string.vibrations, R.string.appearance) { Screen.AppAppearance },
    Setting(R.string.reduced_animations, R.string.appearance) { Screen.AppAppearance },
    Setting(R.string.bar_and_player, null) { Screen.AppBarAndPlayer },
    Setting(R.string.intro_animation, R.string.intro_animation_summary) { Screen.Intro },
    Setting(R.string.external_control, R.string.external_control_summary) { Screen.ExternalControl },
    Setting(R.string.swipe_anywhere_to_go_back, null) { Screen.AdvancedSettings },
    Setting(R.string.reset_app_settings, null) { Screen.AdvancedSettings },
    Setting(R.string.help_and_contact, R.string.help_and_contact_summary) { Screen.Help },
    Setting(R.string.open_source_licenses, null) { Screen.OpenSourceLicenses }
)

internal class SettingResult(val title: String, val description: String?, val screen: Screen, val isAvailable: Boolean) {
    val words = simplify("$title ${description.orEmpty()}")
}

/** Without what people don't type: capitals and accents. */
internal fun simplify(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

/** Those with all the words of [query], first the ones that have them in their name. */
internal fun searchSettings(all: List<SettingResult>, query: String): List<SettingResult> {
    val words = simplify(query).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return all.filter { setting -> words.all { it in setting.words } }.sortedBy { setting -> if (words.all { it in simplify(setting.title) }) 0 else 1 }
}

/** @param device null when there isn't any: only the settings of the app are found then */
@Composable
internal fun rememberSettings(device: MacAddress?, isConnected: Boolean): List<SettingResult> {
    val resources = LocalContext.current.resources
    return remember(device, isConnected, LocalConfiguration.current) {
        settings.mapNotNull { setting ->
            val screen = setting.screen(device ?: NO_DEVICE)
            if (screen is DeviceScreen && device == null) return@mapNotNull null
            SettingResult(
                title = resources.getString(setting.title),
                description = setting.description?.let(resources::getString),
                screen = screen,
                isAvailable = screen !is DeviceScreen || isConnected || screen.worksWithoutConnection
            )
        }
    }
}

private val NO_DEVICE = MacAddress("00:00:00:00:00:00")
