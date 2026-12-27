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

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** In degrees. The calculations below take the ground as flat, which is exact enough to walk somewhere. */
@Serializable
data class LatLon(val latitude: Double, val longitude: Double) {
    /** In meters. */
    fun distanceTo(other: LatLon): Float {
        val (east, north) = offsetTo(other)
        return sqrt(east * east + north * north).toFloat()
    }

    /** Clockwise from the north, in degrees between 0 and 360. */
    fun bearingTo(other: LatLon): Float {
        val (east, north) = offsetTo(other)
        return normalizeDegrees((atan2(east, north) * 180 / PI).toFloat())
    }

    fun moved(bearing: Float, distance: Float): LatLon {
        val angle = bearing * PI / 180
        return LatLon(
            latitude + distance * cos(angle) / METERS_PER_DEGREE,
            longitude + distance * sin(angle) / (METERS_PER_DEGREE * cos(latitude * PI / 180))
        )
    }

    /** How far to the east and to the north it is, in meters. */
    internal fun offsetTo(other: LatLon): Pair<Double, Double> {
        val middle = (latitude + other.latitude) / 2 * PI / 180
        return Pair(
            (other.longitude - longitude) * METERS_PER_DEGREE * cos(middle),
            (other.latitude - latitude) * METERS_PER_DEGREE
        )
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }
}

/** Between 0 and 360. */
fun normalizeDegrees(degrees: Float): Float = ((degrees % 360) + 360) % 360

/** How much to turn to go from one direction to the other: positive to the right, between -180 and 180. */
fun turnBetween(from: Float, to: Float): Float = normalizeDegrees(to - from + 180) - 180
