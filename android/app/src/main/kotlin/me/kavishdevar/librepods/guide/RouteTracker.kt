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

import kotlin.math.sqrt

/**
 * Knows how far along the [route] the user is. The location of phones jumps around between buildings, but people walk on
 * the route and not through walls: only the distance along it has to be found. It's estimated from the steps, and the
 * location corrects it depending on how accurate it is (that's a Kalman filter).
 */
class RouteTracker(val route: Route) {
    var along = 0f
        private set

    /** Standard deviation of [along], in meters. */
    var uncertainty = START_UNCERTAINTY
        private set

    private var farFixes = 0
    private var hasFix = false

    /** The user took another way. */
    val isOffRoute get() = farFixes >= MAX_FAR_FIXES

    val left get() = (route.length - along).coerceAtLeast(0f)
    val position get() = route.pointAt(along)

    /** The user walked [distance] meters, in the direction of the route if [isForward]. */
    fun onWalked(distance: Float, isForward: Boolean) {
        along = (along + if (isForward) distance else -distance).coerceIn(0f, route.length)
        // steps don't all have the same length
        uncertainty = sqrt(uncertainty * uncertainty + (distance * STEP_ERROR) * (distance * STEP_ERROR) + distance * 0.05f)
    }

    /** @param accuracy radius in meters, as given by Android */
    fun onFix(position: LatLon, accuracy: Float) {
        val error = accuracy.coerceAtLeast(MIN_ACCURACY)
        // a route can come back to the same place, so only look close to where the user should be
        val reach = if (hasFix) 3 * uncertainty + 2 * error + 15 else Float.MAX_VALUE
        val found = route.closest(position, (along - reach).coerceAtLeast(0f), (along + reach).coerceAtMost(route.length))

        if (found.offset > maxOf(MAX_OFFSET, 1.5f * error)) {
            farFixes++
            return
        }
        farFixes = 0
        hasFix = true

        val gain = uncertainty * uncertainty / (uncertainty * uncertainty + error * error)
        along += gain * (found.along - along)
        uncertainty = sqrt((1 - gain) * uncertainty * uncertainty).coerceAtLeast(MIN_UNCERTAINTY)
    }

    private companion object {
        const val START_UNCERTAINTY = 40f
        const val MIN_UNCERTAINTY = 2f
        const val MIN_ACCURACY = 4f
        const val STEP_ERROR = 0.2f
        const val MAX_OFFSET = 30f
        const val MAX_FAR_FIXES = 5
    }
}
