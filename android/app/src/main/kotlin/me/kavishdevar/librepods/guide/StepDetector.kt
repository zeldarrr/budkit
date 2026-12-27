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

/** Counts steps from how much the head goes up and down, so that no permission is needed. */
class StepDetector {
    private var smooth = 0f
    private var isUp = false
    private var time = 0f
    private var lastStep = Float.NEGATIVE_INFINITY

    /**
     * @param up acceleration without the gravity, in g
     * @param elapsed since the last time, in seconds
     * @return whether a step was just made
     */
    fun add(up: Float, elapsed: Float): Boolean {
        time += elapsed
        smooth += (up - smooth) * (elapsed / (elapsed + SMOOTHING))

        if (isUp) {
            if (smooth < 0) isUp = false
            return false
        }
        if (smooth < THRESHOLD || time - lastStep < MIN_INTERVAL) return false
        isUp = true
        // one alone is only a nod
        val isWalking = time - lastStep < MAX_INTERVAL
        lastStep = time
        return isWalking
    }

    private companion object {
        const val SMOOTHING = 0.04f
        const val THRESHOLD = 0.045f
        const val MIN_INTERVAL = 0.28f
        const val MAX_INTERVAL = 1.2f
    }
}
