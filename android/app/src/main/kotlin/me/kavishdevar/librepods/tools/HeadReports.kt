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

package me.kavishdevar.librepods.tools

import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.utils.HeadTracking
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val MAX_ATTEMPTS = 6

/** In rad/s, about 30 degrees per second. The head of someone who sleeps stays far below. */
private const val TURNING = 0.5f

internal fun isTurning(rotationRate: List<Float>) = sqrt(rotationRate.fold(0f) { sum, it -> sum + it * it }) > TURNING

/** Emits while the head moves. AirPods only report it for as long as this is collected. */
fun AppleDevice.headTurns(): Flow<Unit> = channelFlow {
    launch { keepReportingHead() }
    // the first one is from the last time
    HeadTracking.motionReport.drop(1).filterNotNull().collect { report -> if (isTurning(report.rotationRate)) send(Unit) }
}

/**
 * Makes AirPods report the movements of the head for as long as they are worn, until it's cancelled.
 *
 * @param maxInterval see [AppleDevice.startHeadTracking]
 */
suspend fun AppleDevice.keepReportingHead(maxInterval: Duration = Duration.INFINITE) {
    val user = Any()
    try {
        state.map { state -> state.componentState.any { it.status == ComponentStatus.IN_EAR } }
            .distinctUntilChanged()
            .collectLatest { isWorn ->
                if (!isWorn) {
                    stopHeadTracking(user)
                    return@collectLatest
                }

                var failures = 0
                while (failures < MAX_ATTEMPTS) {
                    startHeadTracking(user, maxInterval)
                    // AirPods can stop by themselves. Only checked from time to time, this runs for as long as they are worn.
                    while (true) {
                        val last = HeadTracking.motionReport.value
                        delay(1.seconds * (failures + 1))
                        if (HeadTracking.motionReport.value === last) break
                        failures = 0
                    }
                    failures++
                }
                Log.w("HeadReports", "AirPods aren't reporting head movements, giving up")
            }
    } finally {
        stopHeadTracking(user)
    }
}
