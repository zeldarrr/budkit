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

package me.kavishdevar.librepods.guide

import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.appfunctions.AppPage
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.tools.Tool
import me.kavishdevar.librepods.tools.ToolService
import me.kavishdevar.librepods.tools.keepReportingHead
import me.kavishdevar.librepods.utils.HeadPose
import me.kavishdevar.librepods.utils.HeadPoseTracker
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "MapGuide"

/** Plays the turns of a map app from the side where they are. The map app does everything else. */
class MapGuide(private val device: AppleDevice, private val store: GuideStore) : Tool {
    data class State(val step: MapStep, val isAudible: Boolean = true)

    override val title = R.string.sound_guide
    override val serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
    override val page = AppPage.SOUND_GUIDE
    override val macAddress: MacAddress? = null

    private val _state = MutableStateFlow<State?>(null)
    val state = _state.asStateFlow()

    // only used from a single thread
    private val street = StreetDirection()

    override suspend fun run(context: Context, describe: (String) -> Unit) = withContext(Dispatchers.Default.limitedParallelism(1)) {
        val phrases = GuidePhrases(context)
        val player = GuidePlayer(context, device.settings.value.spatialProfile)
        val guide = StepGuide()
        val start = System.nanoTime()

        val job = launch {
            launch { player.run() }
            launch { player.isAudible.filterNotNull().collect { isAudible -> _state.update { it?.copy(isAudible = isAudible) } } }
            launch { device.keepReportingHead() }
            launch { followHead() }
        }

        var last: MapStep? = null
        var side = 0f
        var missing = 0
        while (missing < MAX_MISSING) {
            val step = NavigationListener.navigation.value?.step
            val now = (System.nanoTime() - start) / 1e9f
            // also while they compute another route
            if (step == null) missing++ else missing = 0

            if (step != null && step != last) {
                last = step
                _state.update { State(step, it?.isAudible ?: true) }
                describe(step.instruction)

                val speaks = store.settings.value.speaksMapSteps
                when (val cue = guide.onStep(step, now)) {
                    is StepGuide.Cue.Turn -> {
                        side = cue.side
                        Log.i(TAG, "turn of ${side.toInt()}°, now: ${cue.isNow}")
                        player.direction = street.directionOf(side)
                        player.playTurn()
                        if (speaks) player.say(
                            if (cue.isNow || step.distance == null) cue.step.instruction
                            else context.getString(
                                R.string.guide_soon,
                                phrases.distance((step.distance / 10).roundToInt().coerceAtLeast(1) * 10),
                                cue.step.instruction.replaceFirstChar { it.lowercase() }
                            ),
                            side.coerceIn(-75f, 75f)
                        )
                    }
                    is StepGuide.Cue.Straight -> {
                        player.direction = 0f
                        player.playAligned()
                        if (speaks) player.say(
                            if (step.distance == null) step.instruction
                            else phrases.textOf(Phrase.Straight((step.distance / 10).roundToInt() * 10))
                        )
                    }
                    StepGuide.Cue.Arrived -> {
                        player.playArrived()
                        if (speaks) player.say(phrases.textOf(Phrase.Arrived))
                    }
                    null -> {}
                }
            }

            street.isTurning = guide.isTurning
            player.beacon = if (missing > 0) Beacon.SILENT else guide.beacon(now)
            if (guide.isTurning) {
                val direction = street.directionOf(side)
                player.direction = direction
                player.isAligned = abs(direction) < Guide.ALIGNED
            }
            delay(200.milliseconds)
        }
        // long enough to hear the end
        delay(3.seconds)
        job.cancel()
    }

    private suspend fun followHead() {
        val head = HeadPoseTracker()
        var lastTime = 0UL
        HeadTracking.motionReport.filterNotNull().collect { report ->
            val elapsed = ((report.sensorTimestampUs - lastTime).toLong() / 1e6f).takeIf { it in 0f..1f } ?: 0f
            lastTime = report.sensorTimestampUs
            val pose = head.update(report) ?: return@collect
            street.onHead(-HeadPose.heading(pose) * 180 / PI.toFloat(), head.discontinuityCount, elapsed)
        }
    }

    companion object {
        private const val MAX_MISSING = 25 // 5 seconds

        /** The one that is running, if any. */
        val current = ToolService.current.map { it as? MapGuide }
    }
}

/**
 * Where the street goes compared to the head. Nothing tells that, but people mostly look where they walk, until they turn.
 */
class StreetDirection {
    /** The street doesn't turn with the user once they got to the corner. */
    var isTurning = false

    private var yaw: Float? = null
    private var street = 0f
    private var lastCount = -1

    /**
     * @param right where the head faces, in degrees
     * @param count changes when that starts from another direction
     */
    fun onHead(right: Float, count: Int, elapsed: Float) {
        val last = yaw
        if (last == null) street = right
        else if (count != lastCount) street = normalizeDegrees(street + turnBetween(last, right))
        else if (!isTurning) street = normalizeDegrees(street + turnBetween(street, right) * (elapsed / 4f).coerceAtMost(1f))
        lastCount = count
        yaw = right
    }

    /**
     * @param side compared to the street, in degrees to the right
     * @return the same compared to the head
     */
    fun directionOf(side: Float): Float = turnBetween(yaw ?: return side, normalizeDegrees(street + side))
}
