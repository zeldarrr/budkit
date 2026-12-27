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

package me.kavishdevar.librepods.appfunctions

import me.kavishdevar.librepods.audio.WavWriter
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.data.recording.Recording
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleMetadata
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlin.time.toJavaInstant

// What other apps are told about AirPods.

/** null when it isn't known, or not supported. */
private fun AppleState.value(identifier: ControlCommandIdentifier): Int? = controlStates[identifier]?.getOrNull(0)?.toInt()

internal fun availableListeningModes(state: AppleState, metadata: AppleMetadata): List<NoiseControlMode> {
    val capabilities = AirPodsSpecs.getSpec(metadata.model).baseCapabilities
    if (BaseCapability.LISTENING_MODE !in capabilities) return emptyList()
    return buildList {
        if (state.value(ControlCommandIdentifier.ALLOW_OFF_OPTION) == 1) add(NoiseControlMode.OFF)
        add(NoiseControlMode.TRANSPARENCY)
        if (BaseCapability.ADAPTIVE_AUDIO in capabilities) add(NoiseControlMode.ADAPTIVE)
        add(NoiseControlMode.NOISE_CANCELLATION)
    }
}

internal fun statusOf(id: String, state: AppleState, metadata: AppleMetadata, isConnected: Boolean): AirPodsStatus {
    val capabilities = AirPodsSpecs.getSpec(metadata.model).baseCapabilities

    fun part(batteryComponent: BatteryComponent, component: DeviceComponent): AirPodsPart? {
        val battery = state.battery.find { it.component == batteryComponent }
        val status = state.componentState.find { it.component == component }?.status?.takeIf { isConnected }
        if (battery == null && status == null) return null
        return AirPodsPart(
            // 0 while disconnected isn't a level: AirPods say that about a case that they don't see
            batteryPercent = battery?.level?.takeIf { it in 0..100 && (it > 0 || battery.status != BatteryStatus.DISCONNECTED) },
            isCharging = battery?.status == BatteryStatus.CHARGING || battery?.status == BatteryStatus.OPTIMIZED_CHARGING,
            isBatteryCurrent = battery != null && battery.status != BatteryStatus.DISCONNECTED,
            placement = when (status) {
                ComponentStatus.IN_EAR, ComponentStatus.OUT_OF_EAR, ComponentStatus.IN_CASE -> status.name
                ComponentStatus.DISCONNECTED, null -> null
            }
        )
    }

    return AirPodsStatus(
        id = id,
        name = metadata.name,
        model = AirPodsSpecs.getSpec(metadata.model).name,
        isConnected = isConnected,
        isWorn = isConnected && state.componentState.any { it.status == ComponentStatus.IN_EAR },
        left = part(BatteryComponent.LEFT, DeviceComponent.LEFT),
        right = part(BatteryComponent.RIGHT, DeviceComponent.RIGHT),
        case = part(BatteryComponent.CASE, DeviceComponent.CASE),
        headphones = part(BatteryComponent.HEADSET, DeviceComponent.HEADSET),
        listeningMode = state.value(ControlCommandIdentifier.LISTENING_MODE)
            ?.takeIf { isConnected && BaseCapability.LISTENING_MODE in capabilities }
            ?.let(::listeningModeOf)?.name,
        adaptiveLevel = state.value(ControlCommandIdentifier.AUTO_ANC_STRENGTH)
            ?.takeIf { isConnected && BaseCapability.ADAPTIVE_AUDIO in capabilities }
    )
}

internal fun settingsOf(state: AppleState, settings: AppleSettings, metadata: AppleMetadata, hasCameraRemote: Boolean): AirPodsSettings {
    val capabilities = AirPodsSpecs.getSpec(metadata.model).baseCapabilities

    fun isOn(identifier: ControlCommandIdentifier, capability: BaseCapability): Boolean? =
        if (capability in capabilities) state.value(identifier)?.let { it == 1 } else null

    val hasStems = BaseCapability.STEM_CONFIG in capabilities
    val hasMotionSensors = BaseCapability.HEAD_GESTURES in capabilities

    return AirPodsSettings(
        conversationAwareness = isOn(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG, BaseCapability.CONVERSATION_AWARENESS),
        personalizedVolume = isOn(ControlCommandIdentifier.ADAPTIVE_VOLUME_CONFIG, BaseCapability.ADAPTIVE_VOLUME),
        spatialAudio = settings.mediaSpatializerEnabled.takeIf { hasMotionSensors },
        headGestures = settings.headGesturesEnabled.takeIf { hasMotionSensors },
        sleepDetection = isOn(ControlCommandIdentifier.SLEEP_DETECTION_CONFIG, BaseCapability.SLEEP_DETECTION),
        automaticEarDetection = state.value(ControlCommandIdentifier.EAR_DETECTION_CONFIG) == 1 || settings.earDetectionEnabled,
        volumeSwipe = isOn(ControlCommandIdentifier.VOLUME_SWIPE_MODE, BaseCapability.SWIPE_FOR_VOLUME),
        leftBehindAlert = settings.leftBehindAlertEnabled,
        cameraRemote = when (settings.cameraAction) {
            null -> CAMERA_REMOTE_OFF
            StemPressType.LONG_PRESS -> CameraPress.LONG_PRESS.name
            else -> CameraPress.ONE_PRESS.name
        }.takeIf { hasStems && hasCameraRemote },
        microphone = state.value(ControlCommandIdentifier.MIC_MODE)?.let(MicrophoneChoice::of)?.name,
        leftStem = StemActions(
            doublePress = StemPressAction.of(settings.leftDoublePressAction).name,
            triplePress = StemPressAction.of(settings.leftTriplePressAction).name,
            longPress = StemPressAction.of(settings.leftLongPressAction).name
        ).takeIf { hasStems },
        rightStem = StemActions(
            doublePress = StemPressAction.of(settings.rightDoublePressAction).name,
            triplePress = StemPressAction.of(settings.rightTriplePressAction).name,
            longPress = StemPressAction.of(settings.rightLongPressAction).name
        ).takeIf { hasStems }
    )
}

internal fun Instant.toIsoString(zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(toJavaInstant().truncatedTo(ChronoUnit.SECONDS).atZone(zone))

internal fun infoOf(recording: Recording, isInProgress: Boolean) = RecordingInfo(
    id = recording.uuid.toString(),
    recordedAt = recording.createdAt.toIsoString(),
    durationSeconds = (WavWriter.durationOf(recording.file) / 1000.0).roundToInt(),
    isInProgress = isInProgress
)
