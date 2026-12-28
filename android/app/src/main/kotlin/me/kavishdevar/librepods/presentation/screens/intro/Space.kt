package me.kavishdevar.librepods.presentation.screens.intro

import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** A place or a direction in the scene: x to the right, y up, z towards who looks. */
internal class Vector(val x: Float, val y: Float, val z: Float) {
    operator fun plus(other: Vector) = Vector(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vector) = Vector(x - other.x, y - other.y, z - other.z)
    operator fun times(factor: Float) = Vector(x * factor, y * factor, z * factor)
    infix fun cross(other: Vector) = Vector(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x)
    fun length() = sqrt(x * x + y * y + z * z)
    fun normalized() = this * (1 / length())
}

internal fun lerp(start: Float, stop: Float, fraction: Float) = start + (stop - start) * fraction
internal fun lerp(start: Vector, stop: Vector, fraction: Float) = start + (stop - start) * fraction

/** A rotation. */
internal class Quaternion(val x: Float, val y: Float, val z: Float, val w: Float) {
    /** [other] first, then this one. */
    operator fun times(other: Quaternion) = Quaternion(
        w * other.x + x * other.w + y * other.z - z * other.y,
        w * other.y - x * other.z + y * other.w + z * other.x,
        w * other.z + x * other.y - y * other.x + z * other.w,
        w * other.w - x * other.x - y * other.y - z * other.z
    )

    /** What it looks like in a mirror that swaps left and right. */
    fun mirrored() = Quaternion(x, -y, -z, w)

    companion object {
        fun around(x: Float, y: Float, z: Float, angle: Float): Quaternion {
            val s = sin(angle / 2) / sqrt(x * x + y * y + z * z)
            return Quaternion(x * s, y * s, z * s, cos(angle / 2))
        }
    }
}

/** The shortest way from [start] to [stop]. */
internal fun slerp(start: Quaternion, stop: Quaternion, fraction: Float): Quaternion {
    val dot = start.x * stop.x + start.y * stop.y + start.z * stop.z + start.w * stop.w
    // the same rotation can be written in two ways
    val sign = if (dot < 0) -1f else 1f
    val angle = acos((dot * sign).coerceIn(-1f, 1f))
    val near = angle < 0.03f
    val a = if (near) 1 - fraction else sin((1 - fraction) * angle) / sin(angle)
    val b = sign * if (near) fraction else sin(fraction * angle) / sin(angle)
    val x = start.x * a + stop.x * b
    val y = start.y * a + stop.y * b
    val z = start.z * a + stop.z * b
    val w = start.w * a + stop.w * b
    val length = sqrt(x * x + y * y + z * z + w * w)
    return Quaternion(x / length, y / length, z / length, w / length)
}

/** A matrix of 4x4, one column after the other like OpenGL wants them. */
@JvmInline
internal value class Matrix4(val values: FloatArray) {
    /** [other] first, then this one. */
    operator fun times(other: Matrix4): Matrix4 {
        val a = values
        val b = other.values
        val result = FloatArray(16)
        for (column in 0 until 4) for (row in 0 until 4) {
            var sum = 0f
            for (k in 0 until 4) sum += a[k * 4 + row] * b[column * 4 + k]
            result[column * 4 + row] = sum
        }
        return Matrix4(result)
    }

    operator fun times(place: Vector) = Vector(row(0, place), row(1, place), row(2, place))

    private fun row(i: Int, v: Vector) = values[i] * v.x + values[4 + i] * v.y + values[8 + i] * v.z + values[12 + i]

    /** What to apply to the direction a surface faces: the inverse of the 3x3 part, transposed. */
    fun forNormals(): FloatArray {
        val m = values
        val a = m[5] * m[10] - m[6] * m[9]
        val b = m[6] * m[8] - m[4] * m[10]
        val c = m[4] * m[9] - m[5] * m[8]
        val determinant = m[0] * a + m[1] * b + m[2] * c
        val inverse = if (determinant == 0f) 0f else 1 / determinant
        return floatArrayOf(
            a * inverse, b * inverse, c * inverse,
            (m[2] * m[9] - m[1] * m[10]) * inverse, (m[0] * m[10] - m[2] * m[8]) * inverse, (m[1] * m[8] - m[0] * m[9]) * inverse,
            (m[1] * m[6] - m[2] * m[5]) * inverse, (m[2] * m[4] - m[0] * m[6]) * inverse, (m[0] * m[5] - m[1] * m[4]) * inverse
        )
    }

    companion object {
        fun moved(x: Float, y: Float, z: Float) = Matrix4(floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, x, y, z, 1f))
        fun moved(to: Vector) = moved(to.x, to.y, to.z)

        fun scaled(x: Float, y: Float, z: Float) = Matrix4(floatArrayOf(x, 0f, 0f, 0f, 0f, y, 0f, 0f, 0f, 0f, z, 0f, 0f, 0f, 0f, 1f))
        fun scaled(size: Float) = scaled(size, size, size)

        fun turned(by: Quaternion): Matrix4 = with(by) {
            Matrix4(
                floatArrayOf(
                    1 - 2 * (y * y + z * z), 2 * (x * y + z * w), 2 * (x * z - y * w), 0f,
                    2 * (x * y - z * w), 1 - 2 * (x * x + z * z), 2 * (y * z + x * w), 0f,
                    2 * (x * z + y * w), 2 * (y * z - x * w), 1 - 2 * (x * x + y * y), 0f,
                    0f, 0f, 0f, 1f
                )
            )
        }

        /** What a camera sees that looks towards -z, [height] being the angle from the top to the bottom. */
        fun perspective(height: Float, aspectRatio: Float, near: Float, far: Float): Matrix4 {
            val k = 1 / tan(height / 2)
            return Matrix4(
                floatArrayOf(
                    k / aspectRatio, 0f, 0f, 0f,
                    0f, k, 0f, 0f,
                    0f, 0f, (far + near) / (near - far), -1f,
                    0f, 0f, 2 * far * near / (near - far), 0f
                )
            )
        }
    }
}
