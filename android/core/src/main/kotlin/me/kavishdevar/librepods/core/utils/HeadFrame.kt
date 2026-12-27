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

package me.kavishdevar.librepods.core.utils

import me.kavishdevar.librepods.core.devices.DeviceComponent

/**
 * The axes of the head, as seen by the motion sensor of a bud. Both sensors sit in the ear as mirror images of each other,
 * and the reports come from only one bud, which can change at any time.
 *
 * They were measured with AirPods Pro 3, on thousands of head movements: heads mostly turn around [up], and nod around
 * [right]. That the sensor is on the outer side of the head, which tells left from right, comes from the acceleration
 * while turning.
 */
enum class HeadFrame(val right: FloatArray, val forward: FloatArray, val up: FloatArray) {
    LEFT(
        right = floatArrayOf(-0.410f, 0.308f, -0.858f),
        forward = floatArrayOf(0.555f, 0.831f, 0.036f),
        up = floatArrayOf(0.724f, -0.463f, -0.513f)
    ),
    RIGHT(
        right = floatArrayOf(-0.410f, -0.308f, 0.858f),
        forward = floatArrayOf(-0.555f, 0.831f, 0.036f),
        up = floatArrayOf(-0.724f, -0.463f, -0.513f)
    );

    /** From the axes of the sensor to those of the head: x to the right ear, y forward, z up. */
    fun toHead(vector: List<Float>) = floatArrayOf(dot(right, vector), dot(forward, vector), dot(up, vector))

    private fun dot(axis: FloatArray, vector: List<Float>) =
        axis[0] * vector[0] + axis[1] * vector[1] + axis[2] * vector[2]

    companion object {
        /** @param attitude x, y, z, w. Only used when the [primary] bud, which sends the reports, isn't known */
        fun of(primary: DeviceComponent, attitude: List<Float>): HeadFrame = when (primary) {
            DeviceComponent.LEFT -> LEFT
            DeviceComponent.RIGHT -> RIGHT
            else -> {
                // the head is more likely to be upright than upside down
                val (x, y, z, w) = attitude
                val vertical = listOf(2 * (x * z - w * y), 2 * (y * z + w * x), 1 - 2 * (x * x + y * y))
                entries.maxBy { it.dot(it.up, vertical) }
            }
        }
    }
}
