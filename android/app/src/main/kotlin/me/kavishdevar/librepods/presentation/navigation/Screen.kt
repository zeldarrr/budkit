package me.kavishdevar.librepods.presentation.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.bluetooth.MacAddress

@Serializable
sealed interface Screen: NavKey {
    val showTopBar: Boolean
        get() = true

    @Serializable
    data object Onboarding: Screen {
        override val showTopBar: Boolean = false
    }

    @Serializable
    data object DeviceList: Screen

    @Serializable
    data object Music: Screen

    @Serializable
    data object MusicSearch: Screen

    /** @param id of the album or the playlist, or the name of the artist */
    @Serializable
    data class MusicCollection(val kind: CollectionKind, val id: String = ""): Screen

    @Serializable
    data class AppleScreen(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Rename(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data object AppSettings: Screen

    @Serializable
    data class HeadTracking(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class TransparencyCustomization(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class HearingAid(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class HearingAidAdjustments(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class CameraControl(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Sound(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Scenes(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class SceneSettings(
        override val macAddress: MacAddress,
        val kind: SceneKind
    ): DeviceScreen

    @Serializable
    data class Conversation(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class SoundMore(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Controls(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class ControlsMore(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class GestureSpeed(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class DeviceMore(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Connection(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Popups(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class PopupsMore(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Find(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class About(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data object Help: Screen

    @Serializable
    data object AdvancedSettings: Screen

    @Serializable
    data object ExternalControl: Screen

    @Serializable
    data object OpenSourceLicenses: Screen

    @Serializable
    data class UpdateHearingTest(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class HearingProtection(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Equalizer(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class ParametricEqualizer(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class SpatialSetup(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class SpatialView(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Tools(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Intercom(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class HeadMouse(
        override val macAddress: MacAddress
    ): DeviceScreen

    /** @param destination what another app shared: a location, or the name of a place */
    @Serializable
    data class SoundGuide(val destination: String? = null): Screen

    @Serializable
    data class LongPress(
        override val macAddress: MacAddress,
        val bud: String
    ): DeviceScreen

    @Serializable
    data class MicrophoneSettings(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data object ReleaseNotes: Screen {
        override val showTopBar: Boolean = false
    }

    @Serializable
    data class Recording(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data class Debug(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data object BLESettings: Screen

    @Serializable
    data class HeartRate(
        override val macAddress: MacAddress
    ): DeviceScreen

    @Serializable
    data object AppAppearance: Screen

    @Serializable
    data object AppBarAndPlayer: Screen

    @Serializable
    data object Intro: Screen {
        override val showTopBar: Boolean = false
    }

    @Serializable
    data object AppColorSettings: Screen

    @Serializable
    data class ProxConnectSettings(
        override val macAddress: MacAddress
    ): DeviceScreen
}

@Serializable
sealed interface DeviceScreen : Screen {
    val macAddress: MacAddress
}

/** Whether there's something to do on it while the AirPods are away. The others only make sense with them. */
val DeviceScreen.worksWithoutConnection get() = when (this) {
    is Screen.AppleScreen, is Screen.Sound, is Screen.ParametricEqualizer, is Screen.SpatialView, is Screen.HeartRate, is Screen.Tools,
    is Screen.Find, is Screen.DeviceMore, is Screen.Connection, is Screen.ProxConnectSettings, is Screen.Popups, is Screen.PopupsMore,
    is Screen.About, is Screen.Scenes, is Screen.SceneSettings -> true
    else -> false
}

enum class CollectionKind { ALBUM, ARTIST, PLAYLIST, FAVORITES, MOST_PLAYED }

/** Whether it belongs to the music, that is put on top of the pages about the AirPods. */
val Screen.isMusic get() = this is Screen.Music || this is Screen.MusicSearch || this is Screen.MusicCollection

/** Whether it starts another part of the app, that covers the AirPods. */
val Screen.isSection get() = isMusic || this is Screen.AppSettings

/** Whether the bar at the bottom is there. */
val Screen.hasBar get() = this is Screen.DeviceList || this is Screen.AppleScreen || this is Screen.Music || this is Screen.AppSettings
