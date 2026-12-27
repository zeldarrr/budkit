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

import android.app.PendingIntent
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionDisabledException
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionNotSupportedException
import androidx.appfunctions.AppFunctionPermissionRequiredException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import androidx.appfunctions.AppFunctionStringValueConstraint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.core.devices.listeningModes
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import me.kavishdevar.librepods.utils.FindSoundPlayer
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val HEART_RATE_TIMEOUT = 25.seconds
private val HEART_RATE_PERIOD = 1..168
private const val DEFAULT_HEART_RATE_PERIOD = 24
private const val HEART_RATE_INTERVALS = 24

private val RECORDING_MINUTES = 1..120
private const val DEFAULT_RECORDING_MINUTES = 30
private val RECORDING_COUNT = 1..100
private const val DEFAULT_RECORDING_COUNT = 20

/**
 * What other apps and assistants can do with AirPods. They go through the same code as the pages of the app.
 *
 * Android only lets in the apps that it trusts with app functions, and [ExternalControlSettings] is what the user allows
 * them. Nothing here gives access to the hearing aid, to hearing protection, or makes anything louder.
 *
 * `LibrePodsAppFunctionService` is generated from this class. The comments of the functions are part of what other apps
 * receive: they are written for assistants. New functions also have to be added to [LibrePodsFunctions].
 */
@RequiresApi(Build.VERSION_CODES.BAKLAVA)
@AppFunctionServiceEntryPoint(
    serviceName = "LibrePodsAppFunctionService",
    appFunctionXmlFileName = "librepods_app_functions"
)
abstract class BaseLibrePodsAppFunctionService : AppFunctionService() {
    private val access by lazy { DeviceAccess(this) }
    private val librePods by lazy { application as LibrePodsApplication }

    override fun onDestroy() {
        access.close()
        super.onDestroy()
    }

    /**
     * Lists the AirPods paired with this phone, with their connection, battery levels, where each part is and listening
     * mode.
     *
     * @return The paired AirPods, the connected ones first. Empty if there are none.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listAirPods(): List<AirPodsStatus> = handle {
        access.devices().map(::statusOf).sortedByDescending { it.isConnected }
    }

    /**
     * Gets the status of AirPods: name, model, connection, whether they are worn, battery level and charging of each part,
     * and listening mode.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones, or the only paired ones.
     * @return The status of these AirPods.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getStatus(deviceId: String? = null): AirPodsStatus = handle { statusOf(access.device(deviceId)) }

    /**
     * Gets the settings of AirPods, such as conversation awareness, spatial audio, head gestures and the actions of the
     * stems.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones, or the only paired ones.
     * @return The settings of these AirPods. Some of them are only known while connected.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun getSettings(deviceId: String? = null): AirPodsSettings = handle {
        val device = access.device(deviceId)
        settingsOf(device.state.value, device.settings.value, device.metadata.value, hasCameraRemote = !BuildConfig.PLAY_BUILD)
    }

    /**
     * Connects AirPods to this phone. They have to be nearby, and out of their case or with its lid open. Does nothing if
     * they are already connected.
     *
     * @param deviceId Id or name of the AirPods. If null, the only paired ones.
     * @return The status of the AirPods once connected.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun connect(deviceId: String? = null): AirPodsStatus = handle {
        val device = access.device(deviceId)
        if (device.connectionState.value != ConnectionState.CONNECTED && !access.service().connect(device)) {
            throw RemoteControlException.Failed(
                "\"${device.metadata.value.name}\" couldn't be connected. They may be too far, in a closed case, or used by another device."
            )
        }
        statusOf(access.connectedDevice(access.idOf(device)))
    }

    /**
     * Disconnects AirPods from this phone, which also stops what is playing in them. Does nothing if they aren't connected.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun disconnect(deviceId: String? = null): Unit = handle {
        val device = access.device(deviceId)
        if (device.connectionState.value != ConnectionState.DISCONNECTED) device.disconnect()
    }

    /**
     * Renames connected AirPods. The new name is saved in the AirPods, and other devices see it too.
     *
     * @param name New name, 63 characters at most.
     * @param deviceId Id or name of the AirPods to rename. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun rename(name: String, deviceId: String? = null): Unit = handle {
        val newName = parseName(name)
        access.connectedDevice(deviceId).renameDevice(newName)
    }

    /**
     * Changes the listening mode of connected AirPods.
     *
     * @param mode OFF, NOISE_CANCELLATION to block the noise around, TRANSPARENCY to let it in, or ADAPTIVE to adjust to
     *   the surroundings.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setListeningMode(
        @AppFunctionStringValueConstraint(enumValues = ["OFF", "NOISE_CANCELLATION", "TRANSPARENCY", "ADAPTIVE"])
        mode: String,
        deviceId: String? = null
    ): Unit = handle {
        val wanted = parseChoice<NoiseControlMode>(mode, "mode")
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.LISTENING_MODE, "listening modes")

        val available = AirPodsSpecs.getSpec(device.metadata.value.model).listeningModes
        if (wanted !in available) throw RemoteControlException.NotSupported(
            "The $wanted mode isn't available with \"${device.metadata.value.name}\". The available ones are ${available.joinToString()}."
        )
        if (!device.setListeningMode(wanted.commandValue)) {
            throw RemoteControlException.Failed("The command couldn't be sent to the AirPods.")
        }
    }

    /**
     * Switches connected AirPods to the next listening mode, among the ones that the user chose for pressing and holding
     * the stem.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     * @return The new listening mode: OFF, NOISE_CANCELLATION, TRANSPARENCY or ADAPTIVE.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun cycleListeningMode(deviceId: String? = null): String = handle {
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.LISTENING_MODE, "listening modes")
        device.cycleListeningMode()
        statusOf(device).listeningMode ?: throw RemoteControlException.Failed("The new listening mode is unknown.")
    }

    /**
     * Sets how much noise connected AirPods cancel in the ADAPTIVE listening mode. It has no effect in the other modes, and
     * doesn't change the mode.
     *
     * @param level From 0, which lets the most noise in, to 100, which cancels the most.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setAdaptiveLevel(level: Int, deviceId: String? = null): Unit = handle {
        requireRange(level, 0..100, "level")
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.ADAPTIVE_AUDIO, "the ADAPTIVE listening mode")
        device.send(ControlCommandIdentifier.AUTO_ANC_STRENGTH, level)
    }

    /**
     * Turns conversation awareness on or off on connected AirPods. It lowers the media volume when the user starts talking.
     *
     * @param enabled Whether to turn it on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setConversationAwareness(enabled: Boolean, deviceId: String? = null): Unit = handle {
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.CONVERSATION_AWARENESS, "conversation awareness")
        device.send(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG, enabled)
    }

    /**
     * Turns personalized volume on or off on connected AirPods. It adapts the media volume to the surroundings and to the
     * habits of the user.
     *
     * @param enabled Whether to turn it on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setPersonalizedVolume(enabled: Boolean, deviceId: String? = null): Unit = handle {
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.ADAPTIVE_VOLUME, "personalized volume")
        device.send(ControlCommandIdentifier.ADAPTIVE_VOLUME_CONFIG, enabled)
    }

    /**
     * Turns the spatial audio of BudKit on or off. Everything that is played seems to come from speakers around the
     * user, that stay in place when the head turns. Turning it on needs Shizuku, another app, to be running.
     *
     * @param enabled Whether to turn it on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones, or the only paired ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setSpatialAudio(enabled: Boolean, deviceId: String? = null): Unit = handle {
        val device = access.device(deviceId)
        device.requireCapability(BaseCapability.HEAD_GESTURES, "the motion sensors that spatial audio needs")
        if (enabled) when (ShizukuManager.status.value) {
            ShizukuStatus.READY -> {}
            ShizukuStatus.PERMISSION_NEEDED -> throw RemoteControlException.SetupNeeded(
                "Spatial audio needs the permission of Shizuku. The user can give it in the Sound page of BudKit."
            )
            ShizukuStatus.NOT_RUNNING -> throw RemoteControlException.SetupNeeded(
                "Spatial audio needs Shizuku, which isn't running. The user has to start it."
            )
        }
        device.updateSettings { it.copy(mediaSpatializerEnabled = enabled) }
    }

    /**
     * Makes the current direction of the head the front one, for spatial audio and the head tracking page. Only works while
     * AirPods report the movements of the head, for example when spatial audio is on and they are worn.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun recenterHead(deviceId: String? = null): Unit = handle {
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.HEAD_GESTURES, "motion sensors")
        if (device.state.value.headTrackingState != BuddyState.ACTIVE) throw RemoteControlException.NotSupported(
            "\"${device.metadata.value.name}\" isn't reporting the movements of the head. Spatial audio has to be on and the AirPods worn."
        )
        HeadTracking.recenter()
    }

    /**
     * Turns head gestures on or off: nodding to answer a call, and shaking the head to decline it.
     *
     * @param enabled Whether to turn them on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones, or the only paired ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setHeadGestures(enabled: Boolean, deviceId: String? = null): Unit = handle {
        val device = access.device(deviceId)
        device.requireCapability(BaseCapability.HEAD_GESTURES, "head gestures")
        device.setHeadGesturesEnabled(enabled)
    }

    /**
     * Turns sleep detection on or off on connected AirPods. It pauses the media when the user falls asleep.
     *
     * @param enabled Whether to turn it on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setSleepDetection(enabled: Boolean, deviceId: String? = null): Unit = handle {
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.SLEEP_DETECTION, "sleep detection")
        device.send(ControlCommandIdentifier.SLEEP_DETECTION_CONFIG, enabled)
    }

    /**
     * Turns automatic ear detection on or off on connected AirPods. It pauses the media when an AirPod is taken out of the
     * ear, and resumes it when it's put back.
     *
     * @param enabled Whether to turn it on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setAutomaticEarDetection(enabled: Boolean, deviceId: String? = null): Unit = handle {
        val device = access.connectedDevice(deviceId)
        device.send(ControlCommandIdentifier.EAR_DETECTION_CONFIG, enabled)
        device.updateSettings { it.copy(earDetectionEnabled = enabled) }
    }

    /**
     * Turns the left behind alert on or off. It is a notification shown when the user walks away without the AirPods.
     *
     * @param enabled Whether to turn it on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones, or the only paired ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setLeftBehindAlert(enabled: Boolean, deviceId: String? = null): Unit = handle {
        access.device(deviceId).updateSettings { it.copy(leftBehindAlertEnabled = enabled) }
    }

    /**
     * Turns volume swipe on or off on connected AirPods. It lets the user change the volume by swiping on the stem.
     *
     * @param enabled Whether to turn it on.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setVolumeSwipe(enabled: Boolean, deviceId: String? = null): Unit = handle {
        val device = access.connectedDevice(deviceId)
        device.requireCapability(BaseCapability.SWIPE_FOR_VOLUME, "volume swipe")
        device.send(ControlCommandIdentifier.VOLUME_SWIPE_MODE, enabled)
    }

    /**
     * Chooses which of the connected AirPods is used as the microphone, for example in calls. It doesn't start recording.
     *
     * @param microphone AUTOMATIC to let AirPods switch when needed, LEFT or RIGHT.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setMicrophone(
        @AppFunctionStringValueConstraint(enumValues = ["AUTOMATIC", "LEFT", "RIGHT"])
        microphone: String,
        deviceId: String? = null
    ): Unit = handle {
        val choice = parseChoice<MicrophoneChoice>(microphone, "microphone")
        access.connectedDevice(deviceId).send(ControlCommandIdentifier.MIC_MODE, choice.value)
    }

    /**
     * Chooses the press on the stem that takes a photo while the camera is open. Taking the photo needs Shizuku, another
     * app, or root.
     *
     * @param press ONE_PRESS, LONG_PRESS, or OFF to stop taking photos with AirPods.
     * @param deviceId Id or name of the AirPods. If null, the connected ones, or the only paired ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setCameraRemote(
        @AppFunctionStringValueConstraint(enumValues = ["OFF", "ONE_PRESS", "LONG_PRESS"])
        press: String,
        deviceId: String? = null
    ): Unit = handle {
        val cameraAction = parseCameraRemote(press)
        val device = access.device(deviceId)
        if (BuildConfig.PLAY_BUILD) throw RemoteControlException.NotSupported("This version of BudKit can't take photos.")
        device.requireCapability(BaseCapability.STEM_CONFIG, "stems that can be pressed")
        device.updateSettings { it.copy(cameraAction = cameraAction) }
    }

    /**
     * Chooses what a press on the stem does.
     *
     * @param side Which AirPod: LEFT, RIGHT or BOTH.
     * @param press Which press: DOUBLE, TRIPLE, or LONG for pressing and holding.
     * @param action PLAY_PAUSE, NEXT_TRACK, PREVIOUS_TRACK, LISTENING_MODE to switch to the next listening mode,
     *   ASSISTANT to open the assistant, or SPATIAL_AUDIO, EQUALIZER or FLASHLIGHT to turn these on or off.
     * @param deviceId Id or name of the AirPods. If null, the connected ones, or the only paired ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun setStemAction(
        @AppFunctionStringValueConstraint(enumValues = ["LEFT", "RIGHT", "BOTH"])
        side: String,
        @AppFunctionStringValueConstraint(enumValues = ["DOUBLE", "TRIPLE", "LONG"])
        press: String,
        @AppFunctionStringValueConstraint(enumValues = ["PLAY_PAUSE", "NEXT_TRACK", "PREVIOUS_TRACK", "LISTENING_MODE", "ASSISTANT", "SPATIAL_AUDIO", "EQUALIZER", "FLASHLIGHT"])
        action: String,
        deviceId: String? = null
    ): Unit = handle {
        val wantedSide = parseChoice<BudSide>(side, "side")
        val wantedPress = parseChoice<StemPress>(press, "press")
        val wantedAction = parseChoice<StemPressAction>(action, "action")
        if (wantedAction == StemPressAction.OPEN_APP) throw RemoteControlException.NotSupported("The app to open can only be chosen in BudKit.")
        val device = access.device(deviceId)
        device.requireCapability(BaseCapability.STEM_CONFIG, "stems that can be pressed")
        device.updateSettings { it.withStemAction(wantedSide, wantedPress, wantedAction) }
    }

    /**
     * Plays a sound through AirPods to help find them, for one minute at most, at the current media volume. They have to be
     * connected, out of their case, and not worn. It comes from both AirPods, the case can't play it.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun playFindSound(deviceId: String? = null): Unit = handle {
        val device = access.connectedDevice(deviceId)
        if (!FindSoundPlayer.canPlay(device.state.value)) throw RemoteControlException.NotSupported(
            "The sound can only be played while the AirPods are out of their case and nobody wears them."
        )
        FindSoundPlayer.play(this, device)
    }

    /** Stops the sound that helps to find AirPods. Does nothing if it isn't playing. */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun stopFindSound(): Unit = handle { FindSoundPlayer.stop() }

    /**
     * Gets a way to open a page of BudKit, for what the user has to see or do there. It opens nothing by itself.
     *
     * @param page AIRPODS for the main page of the AirPods, SOUND, EQUALIZER, PARAMETRIC_EQUALIZER, CONTROLS, HEAD_GESTURES, CAMERA_REMOTE,
     *   CONNECTION_AND_BATTERY, FIND, HEART_RATE, RECORDER, INTERCOM (to hear and talk to another room), HEAD_MOUSE (to
     *   control a computer) or ABOUT for their other pages. SOUND_GUIDE is where to pick a place to walk to. APP_SETTINGS,
     *   APPEARANCE and CONTROL_BY_OTHER_APPS are the settings of the app.
     * @param deviceId Id or name of the AirPods that the page is about. If null, the connected ones, or the only paired ones.
     * @return A PendingIntent that opens the page when it is sent.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun openPage(
        @AppFunctionStringValueConstraint(
            enumValues = [
                "AIRPODS", "SOUND", "EQUALIZER", "PARAMETRIC_EQUALIZER", "CONTROLS", "HEAD_GESTURES", "CAMERA_REMOTE", "CONNECTION_AND_BATTERY", "FIND",
                "HEART_RATE", "RECORDER", "INTERCOM", "HEAD_MOUSE", "ABOUT", "APP_SETTINGS", "APPEARANCE", "SOUND_GUIDE",
                "CONTROL_BY_OTHER_APPS"
            ]
        )
        page: String,
        deviceId: String? = null
    ): PendingIntent = handle {
        val appPage = parseChoice<AppPage>(page, "page")
        appPage.pendingIntent(this, if (appPage.isAboutDevice) access.device(deviceId).macAddress else null)
    }

    /**
     * Gets the heart rate that AirPods are measuring, without starting a measurement.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     * @return The last reading, and whether a measurement is in progress.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = false)
    suspend fun getHeartRate(deviceId: String? = null): HeartRate = handle(isSensitive = true) {
        heartRateOf(access.heartRateDevice(deviceId))
    }

    /**
     * Measures the heart rate with worn AirPods, which takes up to 25 seconds. The measurement stops afterwards, unless it
     * was already in progress.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     * @return The reading.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = false)
    suspend fun measureHeartRate(deviceId: String? = null): HeartRate = handle(isSensitive = true) {
        val device = access.heartRateDevice(deviceId)
        val wasMeasuring = device.startMeasuring()
        try {
            withTimeoutOrNull(HEART_RATE_TIMEOUT) { device.state.map { it.currentHeartRate }.filterNotNull().first() }
                ?: throw RemoteControlException.Failed("AirPods couldn't measure the heart rate. They may have to be adjusted in the ears.")
            heartRateOf(device)
        } finally {
            // the alert needs it, and may have been turned on in the meantime
            if (!wasMeasuring && !device.settings.value.hrmAlertEnabled) device.stopHr()
        }
    }

    /**
     * Starts or stops measuring the heart rate continuously with worn AirPods. The readings are saved on the phone. It uses
     * more battery.
     *
     * @param enabled Whether to measure.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = false)
    suspend fun setHeartRateMonitoring(enabled: Boolean, deviceId: String? = null): Unit = handle(isSensitive = true) {
        val device = access.heartRateDevice(deviceId)
        if (enabled) device.startMeasuring()
        else if (device.state.value.hrmState != BuddyState.INACTIVE && !device.stopHr()) throw notSent()
    }

    /**
     * Summarizes the heart rate measured by AirPods until now: lowest, highest and average over the period, and over up to
     * 24 parts of it.
     *
     * @param hours Length of the period in hours, from 1 to 168. If 0, 24 hours.
     * @return The summary. It is empty when nothing was measured during the period.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = false)
    suspend fun getHeartRateSummary(hours: Int = 0): HeartRateSummary = handle(isSensitive = true) {
        val period = rangeOrDefault(hours, HEART_RATE_PERIOD, DEFAULT_HEART_RATE_PERIOD, "hours").hours
        val end = Clock.System.now()
        val start = end - period
        val buckets = librePods.heartRateRepository.getBuckets(start, end, period / HEART_RATE_INTERVALS)
        val totals = totalsOf(buckets)

        HeartRateSummary(
            start = start.toIsoString(),
            end = end.toIsoString(),
            readingCount = totals?.sampleCount ?: 0,
            lowestBpm = totals?.min,
            highestBpm = totals?.max,
            averageBpm = totals?.average,
            intervals = buckets.map {
                HeartRateInterval(
                    // they are aligned on the clock, so the first one can begin earlier
                    start = maxOf(it.startTime, start).toIsoString(),
                    lowestBpm = it.minBpm,
                    highestBpm = it.maxBpm,
                    averageBpm = it.averageBpm.roundToInt()
                )
            }
        )
    }

    /**
     * Starts recording with the microphone of connected AirPods. The user sees a notification while it records, and can stop
     * it from there. The recording is saved in BudKit.
     *
     * @param maxMinutes When to stop if nothing did it before, in minutes from 1 to 120. If 0, 30 minutes.
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     * @return The recording that was started.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = false)
    suspend fun startRecording(maxMinutes: Int = 0, deviceId: String? = null): RecordingInfo = handle(isSensitive = true) {
        val duration = rangeOrDefault(maxMinutes, RECORDING_MINUTES, DEFAULT_RECORDING_MINUTES, "maxMinutes").minutes
        val device = access.connectedDevice(deviceId)
        val name = device.metadata.value.name
        // like the page of the recorder
        if ((device.metadata.value.version3.firstOrNull()?.digitToIntOrNull() ?: 0) < 8) {
            throw RemoteControlException.NotSupported("\"$name\" can't record, or needs a firmware update.")
        }
        if (device.state.value.recordingState.isRecording) throw RemoteControlException.NotSupported("\"$name\" is already recording.")

        val recording = librePods.recordingRepository.createRecording()
        RemoteRecording.start(
            context = this,
            device = device,
            recording = recording,
            maxDuration = duration,
            isAllowed = librePods.externalControlRepository.settings.map { it.allows(isSensitive = true) }
        )
        infoOf(recording, isInProgress = true)
    }

    /**
     * Stops the recording in progress and saves it in BudKit.
     *
     * @param deviceId Id or name of the AirPods. If null, the connected ones.
     * @return The recording that was saved.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = false)
    suspend fun stopRecording(deviceId: String? = null): RecordingInfo = handle(isSensitive = true) {
        val device = access.device(deviceId)
        val recording = device.state.value.recordingState.recording
            ?: throw RemoteControlException.NotFound("\"${device.metadata.value.name}\" isn't recording.")
        device.stopRecording()
        infoOf(recording, isInProgress = false)
    }

    /**
     * Lists the recordings made with the microphone of AirPods, without their sound.
     *
     * @param maxCount How many recordings to list at most, from 1 to 100. If 0, 20.
     * @return The recordings, from the most recent to the oldest.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true, isEnabled = false)
    suspend fun listRecordings(maxCount: Int = 0): List<RecordingInfo> = handle(isSensitive = true) {
        val count = rangeOrDefault(maxCount, RECORDING_COUNT, DEFAULT_RECORDING_COUNT, "maxCount")
        val inProgress = access.devices().mapNotNull { it.state.value.recordingState.recording?.uuid }
        librePods.recordingRepository.recordings().take(count).map { infoOf(it, isInProgress = it.uuid in inProgress) }
    }

    /** App functions are called on the main thread, and what they need to do can block. */
    private suspend fun <T> handle(isSensitive: Boolean = false, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            val settings = librePods.externalControlRepository.settings.value
            if (!settings.allows(isSensitive)) throw RemoteControlException.TurnedOff(
                if (settings.isEnabled) "The user doesn't share the heart rate and the recordings with other apps. It can be changed in the settings of BudKit."
                else "The user doesn't let other apps control BudKit. It can be changed in the settings of BudKit."
            )
            block()
        } catch (e: RemoteControlException) {
            throw e.toAppFunctionException()
        }
    }

    private fun RemoteControlException.toAppFunctionException(): AppFunctionException = when (this) {
        is RemoteControlException.InvalidValue -> AppFunctionInvalidArgumentException(message)
        is RemoteControlException.NotFound -> AppFunctionElementNotFoundException(message)
        is RemoteControlException.NotSupported -> AppFunctionNotSupportedException(message)
        is RemoteControlException.TurnedOff -> AppFunctionDisabledException(message)
        is RemoteControlException.SetupNeeded -> AppFunctionPermissionRequiredException(message)
        is RemoteControlException.Failed -> AppFunctionAppUnknownException(message)
    }

    private fun statusOf(device: AppleDevice): AirPodsStatus = statusOf(
        id = access.idOf(device),
        state = device.state.value,
        metadata = device.metadata.value,
        isConnected = device.connectionState.value == ConnectionState.CONNECTED
    )

    private fun notSent() = RemoteControlException.Failed("AirPods didn't get the request. They may have just been disconnected.")

    private fun AppleDevice.send(identifier: ControlCommandIdentifier, value: Int) {
        if (!setControlCommand(identifier, value)) throw notSent()
    }

    private fun AppleDevice.send(identifier: ControlCommandIdentifier, enabled: Boolean) {
        if (!setControlCommand(identifier, enabled)) throw notSent()
    }

    private suspend fun DeviceAccess.heartRateDevice(idOrName: String?): AppleDevice = connectedDevice(idOrName).also {
        it.requireCapability(BaseCapability.HRM, "a heart rate sensor")
    }

    /** Returns whether they were already measuring. */
    private fun AppleDevice.startMeasuring(): Boolean {
        if (state.value.hrmState != BuddyState.INACTIVE) return true
        if (state.value.componentState.none { it.status == ComponentStatus.IN_EAR }) {
            throw RemoteControlException.NotSupported("The heart rate can only be measured while the AirPods are worn.")
        }
        if (!startHr()) throw notSent()
        return false
    }

    private fun heartRateOf(device: AppleDevice): HeartRate {
        val state = device.state.value
        return HeartRate(
            bpm = state.currentHeartRate?.bpm,
            measuredAt = state.currentHeartRate?.timestamp?.toIsoString(),
            isMeasuring = state.hrmState != BuddyState.INACTIVE
        )
    }
}
