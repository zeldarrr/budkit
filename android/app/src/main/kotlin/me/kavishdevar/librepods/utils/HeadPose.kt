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

package me.kavishdevar.librepods.utils

import kotlin.math.cos
import kotlin.math.sin
import me.kavishdevar.librepods.core.utils.HeadFrame
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Converts the attitude sent by AirPods to the orientation of the head, in Android's head frame: x to the right ear,
 * y forward, z up.
 *
 * AirPods report the rotation from the sensor to a world frame whose z axis points up. How the sensor sits in the ear is
 * known (see [HeadFrame]), so this gives the actual orientation of the head, whatever its position was when the reports started. Android
 * needs that: it only looks at movements relative to the head itself, so with a wrong idea of where up is, turning the
 * head would become tilting it.
 */
class HeadPose private constructor(private val headToSensor: FloatArray, private val heading: FloatArray) {
    /** @return the rotation vector (rad) and the angular velocity (rad/s) of the head */
    fun convert(attitude: FloatArray, rotationRate: FloatArray): FloatArray =
        rotationVector(multiply(heading, multiply(attitude, headToSensor))) +
            rotate(conjugate(headToSensor), rotationRate)

    companion object {
        private val HEAD_TO_SENSOR = HeadFrame.entries.associateWith { headToSensor(it) }

        private const val MAX_ROTATION = PI.toFloat()
        private const val MAX_VELOCITY = 32f

        /**
         * @param neutral attitude (x, y, z, w) when facing forward. Only its heading matters
         * @param frame of the bud that sent it
         */
        fun fromNeutral(neutral: FloatArray, frame: HeadFrame): HeadPose {
            val headToSensor = HEAD_TO_SENSOR.getValue(frame)
            // the part of the orientation that is a rotation around the vertical axis
            val head = multiply(neutral, headToSensor)
            val length = sqrt(head[2] * head[2] + head[3] * head[3])
            val heading = if (length < 1e-3f) floatArrayOf(0f, 0f, 0f, 1f)
            else floatArrayOf(0f, 0f, -head[2] / length, head[3] / length)
            return HeadPose(headToSensor, heading)
        }

        /** How far a pose returned by [convert] is from facing forward, in radians. */
        fun angle(pose: FloatArray) = sqrt(pose[0] * pose[0] + pose[1] * pose[1] + pose[2] * pose[2])

        /** How much a head with this [pose] is turned to the left, in radians. */
        fun heading(pose: FloatArray): Float {
            val angle = angle(pose)
            if (angle < 1e-6f) return 0f
            return 2 * atan2(pose[2] / angle * sin(angle / 2), cos(angle / 2))
        }

        /** To the units of the head tracker HID protocol. */
        fun toHidUnits(pose: FloatArray) = IntArray(6) {
            (pose[it] * 32767 / if (it < 3) MAX_ROTATION else MAX_VELOCITY).roundToInt().coerceIn(-32767, 32767)
        }

        /** The rotation whose matrix has the axes of the head, as seen by the sensor, as its columns. */
        private fun headToSensor(frame: HeadFrame): FloatArray {
            val x = normalize(frame.right)
            val y = normalize(cross(frame.up, x))
            val z = cross(x, y)
            // the general conversion divides by w, which is only close to 0 for half turns. So pick the largest component
            val squares = floatArrayOf(
                1 + x[0] - y[1] - z[2], 1 - x[0] + y[1] - z[2], 1 - x[0] - y[1] + z[2], 1 + x[0] + y[1] + z[2]
            )
            val q = when (squares.indices.maxBy { squares[it] }) {
                0 -> floatArrayOf(squares[0], y[0] + x[1], z[0] + x[2], y[2] - z[1])
                1 -> floatArrayOf(y[0] + x[1], squares[1], z[1] + y[2], z[0] - x[2])
                2 -> floatArrayOf(z[0] + x[2], z[1] + y[2], squares[2], x[1] - y[0])
                else -> floatArrayOf(y[2] - z[1], z[0] - x[2], x[1] - y[0], squares[3])
            }
            return normalize(q)
        }

        private fun rotationVector(q: FloatArray): FloatArray {
            // q and -q are the same rotation, use the shortest one
            val sign = if (q[3] < 0) -1 else 1
            val length = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2])
            val scale = sign * if (length > 1e-6f) 2 * atan2(length, sign * q[3]) / length else 2f
            return floatArrayOf(q[0] * scale, q[1] * scale, q[2] * scale)
        }

        private fun rotate(q: FloatArray, v: FloatArray): FloatArray =
            multiply(multiply(q, floatArrayOf(v[0], v[1], v[2], 0f)), conjugate(q)).copyOf(3)

        private fun conjugate(q: FloatArray) = floatArrayOf(-q[0], -q[1], -q[2], q[3])

        private fun normalize(v: FloatArray): FloatArray {
            val length = sqrt(v.fold(0f) { sum, it -> sum + it * it })
            return FloatArray(v.size) { v[it] / length }
        }

        private fun cross(a: FloatArray, b: FloatArray) = floatArrayOf(
            a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]
        )

        private fun multiply(a: FloatArray, b: FloatArray) = floatArrayOf(
            a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
            a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
            a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
            a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
        )
    }
}
