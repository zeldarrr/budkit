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

package me.kavishdevar.librepods.services

import android.content.Context
import android.os.RemoteException
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.music.PlayerSound
import me.kavishdevar.librepods.shizuku.IPrivilegedService
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.tools.keepReportingHead
import me.kavishdevar.librepods.utils.HeadPose
import me.kavishdevar.librepods.utils.HeadPoseTracker
import me.kavishdevar.librepods.utils.MediaController
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val TAG = "SpatialAudio"

/**
 * Gives the head movements reported by AirPods either to Android's own spatial audio, as a head tracking sensor, or to
 * the one of BudKit, which replaces it since it handles all media. That one lets Android do what is in 5.1.
 */
class SpatialAudioController(private val context: Context, private val scope: CoroutineScope) {
    /** In the player of BudKit. A short pause doesn't change anything, switching takes a moment. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val isPlayerOn = PlayerSound.isSurround.flatMapLatest { isSurround ->
        if (!isSurround) flowOf(false)
        else PlayerSound.isPlaying.lastingFor(SHORT_PAUSE).onStart { emit(PlayerSound.isPlaying.value) }
    }

    /** In any app. */
    private val isMediaPlaying = context.isMediaPlaying().lastingFor(SHORT_PAUSE).distinctUntilChanged()

    /** @param device the AirPods in use, or the last ones that were */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeActive(device: Flow<AppleDevice>) {
        scope.keepRunning {
            device.flatMapLatest { it.settings }.map { it.mediaSpatializerEnabled }.distinctUntilChanged()
                .collect { PlayerSound.isSurround.value = it }
        }
        scope.keepRunning {
            // the effect for all apps is off then, and the player doesn't go through the spatial audio of the other ones
            combine(device.flatMapLatest { it.settings }, MediaController.isSpatializerOn) { settings, isSpatializerOn ->
                if (isSpatializerOn) settings.parametricEq.activeBands else emptyList()
            }.distinctUntilChanged().collect { PlayerSound.equalizer = it }
        }
    }

    fun observe(device: AppleDevice) {
        scope.keepRunning {
            combine(device.aacpReady, device.settings, isPlayerOn) { ready, settings, isPlayerOn ->
                when {
                    !ready -> null
                    isPlayerOn -> Output.PLAYER
                    settings.mediaSpatializerEnabled -> Output.LIBREPODS
                    settings.parametricEq.run { isExact && activeBands.isNotEmpty() } -> Output.EQUALIZER
                    else -> null
                }
            }
                .distinctUntilChanged()
                .collectLatest { output ->
                    if (output == null) return@collectLatest
                    if (output == Output.PLAYER) return@collectLatest trackForPlayer(device)
                    ShizukuManager.service.collectLatest { service ->
                        if (service == null) return@collectLatest
                        if (output != Output.LIBREPODS) keepTracking(device, service, output)
                        else surroundPlayback(context, service).collectLatest { isSurround ->
                            keepTracking(device, service, if (isSurround) Output.ANDROID else Output.LIBREPODS)
                        }
                    }
                }
        }
    }

    private enum class Output {
        ANDROID, LIBREPODS,

        /** The one of BudKit too, but in its player. */
        PLAYER,

        /** The same as [LIBREPODS] without its spatial audio, only for the parametric equalizer. */
        EQUALIZER
    }

    /** Tries again when it can't start or stops by itself, for example because the output of the sound is changing. */
    private suspend fun keepTracking(device: AppleDevice, service: IPrivilegedService, output: Output) {
        var failures = 0
        while (true) {
            val start = TimeSource.Monotonic.markNow()
            track(device, service, output)
            // a dead one is replaced, which cancels this
            if (start.elapsedNow() > 1.minutes) failures = 0
            failures++
            delay((3.seconds * failures).coerceAtMost(1.minutes))
        }
    }

    private suspend fun trackForPlayer(device: AppleDevice) {
        Log.i(TAG, "following the head for the player")
        // the player applies it by itself
        MediaController.isSpatializerOn.value = true
        try {
            coroutineScope {
                launch { device.settings.map { it.spatialProfile }.distinctUntilChanged().collect { PlayerSound.profile = it } }
                launch { device.keepReportingHead(MAX_REPORT_INTERVAL) }
                launch(Dispatchers.Unconfined) {
                    var last = 0
                    collectPoses { pose, discontinuityCount ->
                        PlayerSound.head.onPose(
                            pose.copyOfRange(0, 3), pose.copyOfRange(3, 6), isDiscontinuity = discontinuityCount != last
                        )
                        last = discontinuityCount
                    }
                }
            }
        } finally {
            Log.i(TAG, "no longer following the head for the player")
            MediaController.isSpatializerOn.value = false
        }
    }

    /** A player that waits for the network still counts as playing, and can for a whole night. */
    private suspend fun whileHeard(block: suspend () -> Unit): Unit = coroutineScope {
        while (true) {
            val work = launch { block() }
            var quietChecks = 0
            while (quietChecks < 3) {
                delay(QUIET_CHECK_INTERVAL)
                quietChecks = if (MediaController.getMusicActive()) 0 else quietChecks + 1
            }
            work.cancel()
            while (!MediaController.getMusicActive()) delay(1.seconds)
        }
    }

    private suspend fun track(device: AppleDevice, service: IPrivilegedService, output: Output) {
        try {
            val started = when (output) {
                Output.ANDROID -> service.startHeadTracker(device.macAddress.value)
                Output.LIBREPODS, Output.EQUALIZER -> {
                    service.setSpatialized(output == Output.LIBREPODS)
                    service.startMediaSpatializer(device.macAddress.value)
                }
                Output.PLAYER -> error("it doesn't need the service")
            }
            if (!started) {
                Log.e(TAG, "couldn't start for $output")
                return
            }
            Log.i(TAG, "$output started for ${device.macAddress.toRedactedString()}")

            MediaController.isSpatializerOn.value = output != Output.ANDROID
            isAndroidInCharge.value = output == Output.ANDROID
            coroutineScope {
                if (output != Output.ANDROID) launch { sendEqualizer(device, service) }
                if (output == Output.EQUALIZER) return@coroutineScope

                // nobody hears where the silence comes from
                launch { isMediaPlaying.collectLatest { if (it) whileHeard { device.keepReportingHead(MAX_REPORT_INTERVAL) } } }
                launch {
                    device.settings.map { it.spatialProfile }.distinctUntilChanged().collect {
                        service.setSpatialProfile(it.headSize, it.earNotch, it.room)
                    }
                }
                // On the thread that receives them: there are 50 per second, and waking up another one costs more than sending
                launch(Dispatchers.Unconfined) {
                    collectPoses { pose, discontinuityCount -> service.sendHeadPose(HeadPose.toHidUnits(pose), discontinuityCount) }
                }
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "the privileged service died", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            // what goes wrong in the privileged service is thrown here
            Log.e(TAG, "couldn't go on with $output", e)
        } finally {
            Log.i(TAG, "stopped for ${device.macAddress.toRedactedString()}")
            MediaController.isSpatializerOn.value = false
            isAndroidInCharge.value = false
            try {
                when (output) {
                    Output.ANDROID -> service.stopHeadTracker()
                    Output.LIBREPODS, Output.EQUALIZER -> service.stopMediaSpatializer()
                    Output.PLAYER -> Unit
                }
            } catch (e: RemoteException) {
                Log.d(TAG, "nothing to stop, the privileged service is dead", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "couldn't stop $output", e)
            }
        }
    }

    private suspend fun sendEqualizer(device: AppleDevice, service: IPrivilegedService) {
        device.settings.map { it.parametricEq.activeBands }.distinctUntilChanged().conflate().collect { bands ->
            service.setEqualizer(bands.flatMap { listOf(it.type.ordinal.toFloat(), it.frequency, it.gain, it.q) }.toFloatArray())
        }
    }

    /** @param onPose gets what [HeadPoseTracker.update] returns, and its count of discontinuities */
    private suspend fun collectPoses(onPose: (FloatArray, Int) -> Unit) {
        val head = HeadPoseTracker()
        var lastReportAt = TimeSource.Monotonic.markNow()

        HeadTracking.motionReport.filterNotNull().collect { report ->
            // AirPods only send 5 reports per second while their microphone is in use. Android would keep switching head
            // tracking on and off with these, so let it stay off instead.
            val isTooSlow = lastReportAt.elapsedNow() > MAX_REPORT_GAP
            lastReportAt = TimeSource.Monotonic.markNow()
            if (isTooSlow) return@collect

            val pose = head.update(report) ?: return@collect
            onPose(pose, head.discontinuityCount)
        }
    }

    companion object {
        /** Whether head movements go to the spatial audio of Android, even if the one of BudKit is on. */
        val isAndroidInCharge = MutableStateFlow(false)

        // Android requires at least 50 Hz
        private val MAX_REPORT_INTERVAL = 20.milliseconds

        private val SHORT_PAUSE = 10.seconds
        private val QUIET_CHECK_INTERVAL = 10.seconds

        // Android stops using poses older than 120 ms
        private val MAX_REPORT_GAP = 120.milliseconds
    }
}
