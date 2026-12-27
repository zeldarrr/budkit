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

import android.os.RemoteException
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.utils.HeadTracking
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
 * the one of BudKit, which replaces it since it handles all media.
 */
class SpatialAudioController(private val scope: CoroutineScope) {
    fun observe(device: AppleDevice) {
        scope.launch {
            combine(device.aacpReady, device.settings) { ready, settings ->
                when {
                    !ready -> null
                    settings.mediaSpatializerEnabled -> Output.LIBREPODS
                    settings.spatialAudioEnabled -> Output.ANDROID
                    settings.parametricEq.run { isEnabled && isExact && bands.isNotEmpty() } -> Output.EQUALIZER
                    else -> null
                }
            }
                .distinctUntilChanged()
                .collectLatest { output ->
                    if (output == null) return@collectLatest
                    ShizukuManager.service.collectLatest { service ->
                        if (service != null) keepTracking(device, service, output)
                    }
                }
        }
    }

    private enum class Output {
        ANDROID, LIBREPODS,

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

    private suspend fun track(device: AppleDevice, service: IPrivilegedService, output: Output) {
        try {
            val started = when (output) {
                Output.ANDROID -> service.startHeadTracker(device.macAddress.value)
                Output.LIBREPODS, Output.EQUALIZER -> {
                    service.setSpatialized(output == Output.LIBREPODS)
                    service.startMediaSpatializer(device.macAddress.value)
                }
            }
            if (!started) {
                Log.e(TAG, "couldn't start for $output")
                return
            }
            Log.i(TAG, "$output started for ${device.macAddress.toRedactedString()}")

            MediaController.isSpatializerOn.value = output != Output.ANDROID
            coroutineScope {
                if (output != Output.ANDROID) launch { sendEqualizer(device, service) }
                if (output == Output.EQUALIZER) return@coroutineScope

                device.maxHeadTrackingInterval = MAX_REPORT_INTERVAL
                launch { device.keepReportingHead() }
                launch {
                    device.settings.map { it.spatialProfile }.distinctUntilChanged().collect {
                        service.setSpatialProfile(it.headSize, it.earNotch, it.room)
                    }
                }
                // On the thread that receives them: there are 50 per second, and waking up another one costs more than sending
                launch(Dispatchers.Unconfined) { sendPoses(service) }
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
            if (output != Output.EQUALIZER) {
                device.maxHeadTrackingInterval = null
                if (device.aacpReady.value) device.stopHeadTracking()
            }
            try {
                when (output) {
                    Output.ANDROID -> service.stopHeadTracker()
                    Output.LIBREPODS, Output.EQUALIZER -> service.stopMediaSpatializer()
                }
            } catch (e: RemoteException) {
                Log.d(TAG, "nothing to stop, the privileged service is dead", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "couldn't stop $output", e)
            }
        }
    }

    private suspend fun sendEqualizer(device: AppleDevice, service: IPrivilegedService) {
        device.settings.map { it.parametricEq }.distinctUntilChanged().conflate().collect { eq ->
            val bands = if (eq.isEnabled) eq.bands else emptyList()
            service.setEqualizer(bands.flatMap { listOf(it.type.ordinal.toFloat(), it.frequency, it.gain, it.q) }.toFloatArray())
        }
    }

    private suspend fun sendPoses(service: IPrivilegedService) {
        val head = HeadPoseTracker()
        var lastReportAt = TimeSource.Monotonic.markNow()

        HeadTracking.motionReport.filterNotNull().collect { report ->
            // AirPods only send 5 reports per second while their microphone is in use. Android would keep switching head
            // tracking on and off with these, so let it stay off instead.
            val isTooSlow = lastReportAt.elapsedNow() > MAX_REPORT_GAP
            lastReportAt = TimeSource.Monotonic.markNow()
            if (isTooSlow) return@collect

            val pose = head.update(report) ?: return@collect
            service.sendHeadPose(HeadPose.toHidUnits(pose), head.discontinuityCount)
        }
    }

    private companion object {
        // Android requires at least 50 Hz
        val MAX_REPORT_INTERVAL = 20.milliseconds

        // Android stops using poses older than 120 ms
        val MAX_REPORT_GAP = 120.milliseconds
    }
}
