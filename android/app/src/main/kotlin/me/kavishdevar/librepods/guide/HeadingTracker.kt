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

import kotlin.math.abs

/**
 * Finds out where the head faces, compared to the north. AirPods have no compass: they only know how much the head turned.
 * But people mostly look where they walk, so the direction in which they walk says the rest, a bit more each second.
 */
class HeadingTracker {
    private var turned: Float? = null

    /** What to add to [turned], unknown until the first direction. */
    private var offset: Float? = null

    /** Where the head has been facing for the last seconds. */
    private var usual = 0f
    private var disagreements = 0

    /** Clockwise from the north, in degrees. */
    val heading: Float? get() = offset?.let { normalizeDegrees(it + (turned ?: 0f)) }

    /**
     * @param right how much the head is turned to the right, in degrees, compared to anything that doesn't change
     * @param hasRestarted that changed. The head itself didn't move
     * @param elapsed since the last time, in seconds
     */
    fun onHead(right: Float, hasRestarted: Boolean, elapsed: Float) {
        val previous = turned
        if (hasRestarted && previous != null) {
            offset = offset?.let { it + previous - right }
            usual += right - previous
        }
        if (previous == null) usual = right
        turned = right
        usual += turnBetween(usual, right) * (elapsed / USUAL_TIME).coerceAtMost(1f)
    }

    /** AirPods stopped reporting, so follow where the user walks. */
    fun onHeadLost() {
        offset = heading
        turned = null
        usual = 0f
    }

    /** @param course where the user walks, clockwise from the north, in degrees */
    fun onCourse(course: Float) {
        val current = offset
        if (current == null || turned == null) {
            offset = course - usual
            return
        }

        val error = turnBetween(current + usual, course)
        if (abs(error) > MAX_ERROR) {
            // looking at a shop, or it was wrong from the start
            if (++disagreements < MAX_DISAGREEMENTS) return
            offset = current + error
        } else offset = current + error * GAIN
        disagreements = 0
    }

    /** @param azimuth of the phone, while the user looks at it: that's where they face */
    fun onPhone(azimuth: Float) {
        val current = offset
        val now = turned ?: 0f
        offset = if (current == null) azimuth - now else current + turnBetween(current + now, azimuth) * PHONE_GAIN
    }

    private companion object {
        const val USUAL_TIME = 2.5f
        const val GAIN = 0.2f
        const val PHONE_GAIN = 0.1f
        const val MAX_ERROR = 50f
        const val MAX_DISAGREEMENTS = 4
    }
}
