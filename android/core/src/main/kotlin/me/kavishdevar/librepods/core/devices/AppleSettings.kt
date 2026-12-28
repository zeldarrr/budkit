package me.kavishdevar.librepods.core.devices

import androidx.annotation.IntRange
import kotlinx.serialization.Serializable
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.ActiveScene
import me.kavishdevar.librepods.core.data.ParametricEq
import me.kavishdevar.librepods.core.data.Scene
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.data.SceneValues
import me.kavishdevar.librepods.core.data.SpatialProfile
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.StemPressBud
import me.kavishdevar.librepods.core.data.StemPressType
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Serializable
data class AppleSettings(
    val disconnectWhenNotWearing: Boolean = false, // disconnect_when_not_wearing

    val earDetectionEnabled: Boolean = true,

    val cacheDisconnectedComponentBattery: Boolean = true,

    val postureAlertEnabled: Boolean = true,
    val postureAlertThreshold: Int = 20,

    val headGesturesEnabled: Boolean = true, // head_gestures_enabled
    val headTrackingInterval: Duration = 40.milliseconds,

    val leftLongPressAction: StemAction = StemAction.CYCLE_listening_mode_MODES, // left_long_press_action
    val rightLongPressAction: StemAction = StemAction.CYCLE_listening_mode_MODES, // right_long_press_action

    val leftDoublePressAction: StemAction = StemAction.NEXT_TRACK,
    val rightDoublePressAction: StemAction = StemAction.NEXT_TRACK,

    val leftTriplePressAction: StemAction = StemAction.PREVIOUS_TRACK,
    val rightTriplePressAction: StemAction = StemAction.PREVIOUS_TRACK,

    /** Package names, for the presses that open an app. See [stemApp]. */
    val stemApps: Map<String, String> = emptyMap(),

    val cameraAction: StemPressType? = null,

    val leftBehindAlertEnabled: Boolean = false,
    val lostBudAlertEnabled: Boolean = false,

    val spatialAudioEnabled: Boolean = false, // Android's own, for surround sound
    val mediaSpatializerEnabled: Boolean = false, // ours, for everything
    val spatialProfile: SpatialProfile = SpatialProfile(),
    val parametricEq: ParametricEq = ParametricEq(),
    val virtualMicrophoneEnabled: Boolean = false,

    /**
     * What was chosen in the app and that AirPods never say when they connect, by the first byte of its value. It would be
     * lost at each connection otherwise. See [AppleDevice.restoreChosenControls].
     */
    val chosenControls: Map<ControlCommandIdentifier, Int> = emptyMap(),

    val scenes: List<Scene> = Scene.DEFAULTS,
    val activeScene: ActiveScene? = null,

    val intercomBoost: Float = 32f, // dB
    val headMouseSpeed: Float = 1f,

    val showIslandPopup: Boolean = true, // show_island_popup
    val showBottomSheetPopup: Boolean = true, // show_bottom_sheet_popup

    val alwaysConnectWhenAccessoryDisconnected: Boolean = true,

    val connectOnPhoneWhenAccessoryDisconnected: Boolean = true,
    val connectOnPhoneWhenAccessoryIdle: Boolean = true,
    val connectOnPhoneWhenAccessoryMusic: Boolean = true,

    val connectOnMediaWhenAccessoryDisconnected: Boolean = true,
    val connectOnMediaWhenAccessoryIdle: Boolean = true,
    val connectOnMediaWhenAccessoryMusic: Boolean = false,

    val conversationAwarenessPauseMusicEnabled: Boolean = false, // conversation_awareness_pause_music
    val relativeConversationAwarenessVolumeEnabled: Boolean = true, // relative_conversation_awareness_volume

    val conversationAwarenessVolume: Float = 43f,
    val conversationAwarenessReducedVolume: Float = 20f,

    val hrmAlertEnabled: Boolean = false,
    @IntRange(from = 120, to = 200) val hrmAlertThreshold: Int = 150,
): DeviceSettings {
    fun stemAction(bud: StemPressBud, type: StemPressType): StemAction {
        val isLeft = bud == StemPressBud.LEFT
        return when (type) {
            StemPressType.SINGLE_PRESS -> StemAction.PLAY_PAUSE
            StemPressType.DOUBLE_PRESS -> if (isLeft) leftDoublePressAction else rightDoublePressAction
            StemPressType.TRIPLE_PRESS -> if (isLeft) leftTriplePressAction else rightTriplePressAction
            StemPressType.LONG_PRESS -> if (isLeft) leftLongPressAction else rightLongPressAction
        }
    }

    fun withStemAction(bud: StemPressBud, type: StemPressType, action: StemAction): AppleSettings {
        val isLeft = bud == StemPressBud.LEFT
        return when (type) {
            StemPressType.SINGLE_PRESS -> this
            StemPressType.DOUBLE_PRESS -> if (isLeft) copy(leftDoublePressAction = action) else copy(rightDoublePressAction = action)
            StemPressType.TRIPLE_PRESS -> if (isLeft) copy(leftTriplePressAction = action) else copy(rightTriplePressAction = action)
            StemPressType.LONG_PRESS -> if (isLeft) copy(leftLongPressAction = action) else copy(rightLongPressAction = action)
        }
    }

    fun scene(kind: SceneKind): Scene = scenes.find { it.kind == kind } ?: Scene.DEFAULTS.first { it.kind == kind }

    /** An app can only start one scene. */
    fun withScene(scene: Scene): AppleSettings = copy(
        scenes = SceneKind.entries.map { kind -> if (kind == scene.kind) scene else scene(kind).run { copy(apps = apps - scene.apps) } }
    )

    fun sceneValues(listeningMode: NoiseControlMode?) = SceneValues(listeningMode, mediaSpatializerEnabled, parametricEq.isEnabled)

    private fun with(values: SceneValues, scene: ActiveScene?) = copy(
        mediaSpatializerEnabled = values.surround,
        parametricEq = parametricEq.copy(isEnabled = values.equalizer),
        activeScene = scene
    )

    /** @param listeningMode the one of now. @param modes the ones that these AirPods have */
    fun startingScene(kind: SceneKind, app: String?, listeningMode: NoiseControlMode?, modes: List<NoiseControlMode>): AppleSettings {
        val scene = scene(kind)
        val now = sceneValues(listeningMode)
        // not the values of the previous scene
        val before = activeScene?.undo(now) ?: now
        val set = SceneValues(
            listeningMode = scene.listeningMode?.takeIf { it in modes } ?: before.listeningMode,
            surround = scene.surround ?: before.surround,
            equalizer = scene.equalizer ?: before.equalizer
        )
        return with(set, ActiveScene(kind, app, before, set))
    }

    /** With the listening mode to go back to. */
    fun stoppingScene(listeningMode: NoiseControlMode?): Pair<AppleSettings, NoiseControlMode?> {
        val values = activeScene?.undo(sceneValues(listeningMode)) ?: return this to null
        return with(values, null) to values.listeningMode
    }

    /** The app that this press opens, if one was chosen. */
    fun stemApp(bud: StemPressBud, type: StemPressType): String? = stemApps["$bud $type"]

    fun withStemApp(bud: StemPressBud, type: StemPressType, packageName: String): AppleSettings =
        withStemAction(bud, type, StemAction.OPEN_APP).copy(stemApps = stemApps + ("$bud $type" to packageName))
}

