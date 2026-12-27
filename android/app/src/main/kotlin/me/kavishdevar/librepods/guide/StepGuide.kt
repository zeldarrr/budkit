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

/** Decides which steps of a map app are worth a sound: only turns, when they are close. */
class StepGuide {
    sealed interface Cue {
        /** @param isNow otherwise, it's in a few seconds */
        data class Turn(val step: MapStep, val side: Float, val isNow: Boolean) : Cue

        /** The last turn was the right one, and there's nothing to do for now. */
        data class Straight(val step: MapStep) : Cue
        data object Arrived : Cue
    }

    private var current: MapStep? = null
    private var closest = Float.MAX_VALUE
    private var isAnnounced = false
    private var turningSince: Float? = null

    var hasArrived = false
        private set

    /** Whether the next turn was announced, and isn't done yet. */
    val isTurning get() = isAnnounced

    /** @param now in seconds */
    fun onStep(step: MapStep, now: Float): Cue? {
        if (step.isArrival) {
            if (hasArrived) return null
            hasArrived = true
            isAnnounced = false
            turningSince = null
            return Cue.Arrived
        }
        hasArrived = false

        val last = current
        // they stop telling the distance once it's right there
        val distance = step.distance ?: if (last != null && last.instruction == step.instruction) 0f else null
        val isNew = last == null || last.instruction != step.instruction || distance != null && distance > closest + if (closest <= NOW) NEXT_STEP_AFTER_TURN else NEXT_STEP
        current = step
        if (isNew) {
            closest = Float.MAX_VALUE
            isAnnounced = false
            turningSince = null
        }
        if (distance != null && distance < closest) closest = distance

        val side = step.side
        if (side != null && side != 0f && distance != null) {
            if (distance <= NOW && turningSince == null) {
                turningSince = now
                isAnnounced = true
                return Cue.Turn(step, side, isNow = true)
            }
            if (distance <= SOON && !isAnnounced) {
                isAnnounced = true
                return Cue.Turn(step, side, isNow = false)
            }
        }
        return if (isNew && last != null) Cue.Straight(step) else null
    }

    fun beacon(now: Float): Beacon {
        val since = turningSince
        return when {
            since != null && now - since < MAX_BEACON -> Beacon.OFTEN
            isAnnounced && since == null -> Beacon.RARE
            else -> Beacon.SILENT
        }
    }

    companion object {
        // in meters. Someone walks 50 meters in 35 seconds, and locations are off by 10 meters in streets
        const val SOON = 50f
        const val NOW = 18f

        /** Two turns in a row can have the same text, but the distance doesn't go up otherwise. */
        private const val NEXT_STEP = 45f
        private const val NEXT_STEP_AFTER_TURN = 15f

        /** The user may have stopped at a shop. */
        private const val MAX_BEACON = 20f
    }
}
