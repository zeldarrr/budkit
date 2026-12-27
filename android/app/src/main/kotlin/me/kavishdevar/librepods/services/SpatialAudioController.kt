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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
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
                    else -> null
                }
            }
                .distinctUntilChanged()
                .collectLatest { output ->
                    if (output == null) return@collectLatest
                    ShizukuManager.service.collectLatest { service ->
                        if (service != null) track(device, service, output)
                    }
                }
        }
    }

    private enum class Output { ANDROID, LIBREPODS }

    private suspend fun track(device: AppleDevice, service: IPrivilegedService, output: Output) {
        try {
            val started = when (output) {
                Output.ANDROID -> service.startHeadTracker(device.macAddress.value)
                Output.LIBREPODS -> service.startMediaSpatializer(device.macAddress.value)
            }
            if (!started) {
                Log.e(TAG, "couldn't start for $output")
                return
            }
            Log.i(TAG, "$output started for ${device.macAddress.toRedactedString()}")

            MediaController.isSpatializerOn = output == Output.LIBREPODS
            device.maxHeadTrackingInterval = MAX_REPORT_INTERVAL
            coroutineScope {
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
        } finally {
            Log.i(TAG, "stopped for ${device.macAddress.toRedactedString()}")
            MediaController.isSpatializerOn = false
            device.maxHeadTrackingInterval = null
            if (device.aacpReady.value) device.stopHeadTracking()
            try {
                when (output) {
                    Output.ANDROID -> service.stopHeadTracker()
                    Output.LIBREPODS -> service.stopMediaSpatializer()
                }
            } catch (e: RemoteException) {
                Log.d(TAG, "nothing to stop, the privileged service is dead", e)
            }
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
