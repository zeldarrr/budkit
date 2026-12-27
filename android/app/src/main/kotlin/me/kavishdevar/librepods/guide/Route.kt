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
 * Where to turn.
 *
 * @param at distance from the start of the route, in meters
 * @param angle positive to the right, in degrees
 * @param street the one to turn into, if it has a name
 */
data class Turn(val at: Float, val angle: Float, val street: String?)

/** @param along distance from the start of the route, in meters, @param offset how far from the route it is */
data class RoutePosition(val along: Float, val offset: Float)

/**
 * @param points at least two
 * @param streets the index of the point where each street starts, with its name
 */
class Route(val points: List<LatLon>, streets: List<Pair<Int, String?>> = emptyList()) {
    private val distances = FloatArray(points.size)

    init {
        require(points.size >= 2)
        for (i in 1 until points.size) distances[i] = distances[i - 1] + points[i - 1].distanceTo(points[i])
    }

    val length: Float = distances.last()
    val end: LatLon = points.last()

    // The directions of maps also say to continue straight ahead, and mention all the corners of a crossing. Only what
    // really changes the direction is worth hearing.
    val turns: List<Turn> = buildList {
        for ((index, street) in streets) {
            val at = distances.getOrNull(index) ?: continue
            if (at < CORNER || at > length - CORNER / 2) continue
            val angle = turnBetween(
                pointAt(at - CORNER).bearingTo(pointAt(at)),
                pointAt(at).bearingTo(pointAt(at + CORNER))
            )
            if (abs(angle) >= MIN_TURN) add(Turn(at, angle, street))
        }
    }

    fun pointAt(along: Float): LatLon {
        val target = along.coerceIn(0f, length)
        var next = 1
        while (next < points.size - 1 && distances[next] < target) next++
        val segment = distances[next] - distances[next - 1]
        val part = if (segment <= 0) 0.0 else ((target - distances[next - 1]) / segment).toDouble()
        val a = points[next - 1]
        val b = points[next]
        return LatLon(a.latitude + (b.latitude - a.latitude) * part, a.longitude + (b.longitude - a.longitude) * part)
    }

    /** The direction of the route a bit further than [along]. */
    fun bearingAt(along: Float): Float {
        val start = along.coerceIn(0f, (length - 1).coerceAtLeast(0f))
        return pointAt(start).bearingTo(pointAt(start + LOOK_AHEAD))
    }

    /** The closest place on the route, among those between [from] and [to]. */
    fun closest(position: LatLon, from: Float = 0f, to: Float = length): RoutePosition {
        var best = RoutePosition(from.coerceIn(0f, length), Float.MAX_VALUE)
        for (i in 1 until points.size) {
            if (distances[i] < from || distances[i - 1] > to) continue
            val (x, y) = points[i - 1].offsetTo(points[i])
            val (px, py) = points[i - 1].offsetTo(position)
            val square = x * x + y * y
            val part = if (square <= 0) 0.0 else ((px * x + py * y) / square).coerceIn(0.0, 1.0)
            val along = (distances[i - 1] + (distances[i] - distances[i - 1]) * part.toFloat()).coerceIn(from, to)
            val offset = pointAt(along).distanceTo(position)
            if (offset < best.offset) best = RoutePosition(along, offset)
        }
        return best
    }

    private companion object {
        const val CORNER = 15f
        const val LOOK_AHEAD = 15f
        const val MIN_TURN = 32f
    }
}
