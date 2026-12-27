package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.utils.HeadFrame
import me.kavishdevar.librepods.utils.HeadPose
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class HeadPoseTest {
    private val still = floatArrayOf(0f, 0f, 0f)
    private val vertical = floatArrayOf(0f, 0f, 1f)

    /** Attitude of the sensor when looking straight ahead. */
    private val HeadFrame.upright get() = between(up, vertical)

    /** Looking down by 60 degrees, like at a phone. */
    private val HeadFrame.lookingDown get() = multiply(upright, quaternion(right, -1.05f))

    private fun forBothBuds(test: (HeadFrame) -> Unit) = HeadFrame.entries.forEach(test)

    @Test
    fun uprightIsZero() = forBothBuds {
        assertArrayEquals(FloatArray(6), HeadPose.fromNeutral(it.upright, it).convert(it.upright, still), 5e-3f)
    }

    @Test
    fun turningLeftIsPositiveZ() = forBothBuds {
        val moved = relative(HeadPose.fromNeutral(it.upright, it), it.upright, multiply(quaternion(vertical, 0.5f), it.upright))
        assertArrayEquals(floatArrayOf(0f, 0f, 0.5f), moved, 5e-3f)
    }

    /** Android recenters by itself, so where the head was when the reports started must not change anything. */
    @Test
    fun neutralOnlyChangesTheHeading() = forBothBuds { frame ->
        val upright = frame.upright
        val turned = multiply(quaternion(vertical, 0.5f), upright)
        val expected = relative(HeadPose.fromNeutral(upright, frame), upright, turned)
        listOf(frame.lookingDown, multiply(upright, quaternion(floatArrayOf(1f, 0f, 0f), 1.6f)), turned).forEach {
            assertArrayEquals(expected, relative(HeadPose.fromNeutral(it, frame), upright, turned), 1e-3f)
        }
    }

    @Test
    fun noddingIsAroundTheEars() = forBothBuds {
        val nodded = multiply(it.upright, quaternion(it.right, 0.4f))
        val moved = relative(HeadPose.fromNeutral(it.upright, it), it.upright, nodded)
        assertArrayEquals(floatArrayOf(0.4f, 0f, 0f), moved, 1e-3f)
    }

    @Test
    fun oppositeQuaternionIsTheSameRotation() = forBothBuds { frame ->
        val pose = HeadPose.fromNeutral(frame.upright, frame)
        val opposite = FloatArray(4) { -frame.lookingDown[it] }
        assertArrayEquals(pose.convert(frame.lookingDown, still), pose.convert(opposite, still), 1e-3f)
    }

    @Test
    fun velocityMatchesTheChangeOfPosition() = forBothBuds { frame ->
        val rate = floatArrayOf(0.3f, -0.5f, 0.2f)
        val length = sqrt(rate.map { it * it }.sum())
        val axis = FloatArray(3) { rate[it] / length }
        val dt = 0.01f
        val next = multiply(frame.lookingDown, quaternion(axis, length * dt))

        val pose = HeadPose.fromNeutral(frame.upright, frame)
        val moved = relative(pose, frame.lookingDown, next)
        val velocity = pose.convert(next, rate)
        for (i in 0..2) assertEquals(velocity[i + 3], moved[i] / dt, 0.02f)
    }

    /** Someone who turned their head by 38 degrees, recorded with AirPods Pro 3. */
    @Test
    fun realTurnsAreNotTilts() {
        val left = relative(
            HeadPose.fromNeutral(floatArrayOf(-0.8588f, 0.2835f, -0.4211f, 0.069f), HeadFrame.LEFT),
            floatArrayOf(-0.8588f, 0.2835f, -0.4211f, 0.069f),
            floatArrayOf(-0.8932f, 0.0063f, -0.3771f, 0.2449f)
        )
        assertArrayEquals(floatArrayOf(0f, 0f, 0.66f), left, 0.09f)

        val right = relative(
            HeadPose.fromNeutral(floatArrayOf(-0.554f, 0.6536f, -0.2236f, 0.4646f), HeadFrame.RIGHT),
            floatArrayOf(-0.554f, 0.6536f, -0.2236f, 0.4646f),
            floatArrayOf(-0.2725f, 0.7202f, -0.3813f, 0.5115f)
        )
        assertArrayEquals(floatArrayOf(0f, 0f, -0.66f), right, 0.09f)
    }

    @Test
    fun hidUnits() {
        val pi = Math.PI.toFloat()
        assertArrayEquals(
            intArrayOf(32767, -32767, 0, 32767, -32767, 1024),
            HeadPose.toHidUnits(floatArrayOf(pi, -pi, 0f, 32f, -40f, 1f))
        )
    }

    /** The movement between two positions the way Android computes it, measured on a Pixel: from⁻¹ · to. */
    private fun relative(pose: HeadPose, from: FloatArray, to: FloatArray): FloatArray {
        val a = fromRotationVector(pose.convert(from, still))
        val b = fromRotationVector(pose.convert(to, still))
        val q = multiply(floatArrayOf(-a[0], -a[1], -a[2], a[3]), b).let { q -> if (q[3] < 0) FloatArray(4) { -q[it] } else q }
        val length = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2])
        val scale = if (length > 1e-6f) 2 * atan2(length, q[3]) / length else 2f
        return FloatArray(3) { q[it] * scale }
    }

    private fun fromRotationVector(v: FloatArray): FloatArray {
        val angle = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        if (angle < 1e-6f) return floatArrayOf(0f, 0f, 0f, 1f)
        return quaternion(floatArrayOf(v[0] / angle, v[1] / angle, v[2] / angle), angle)
    }

    /** The shortest rotation from a direction to another one. */
    private fun between(from: FloatArray, to: FloatArray): FloatArray {
        val axis = floatArrayOf(
            from[1] * to[2] - from[2] * to[1], from[2] * to[0] - from[0] * to[2], from[0] * to[1] - from[1] * to[0]
        )
        return quaternion(axis, acos(from[0] * to[0] + from[1] * to[1] + from[2] * to[2]))
    }

    private fun quaternion(axis: FloatArray, angle: Float): FloatArray {
        val length = sqrt(axis[0] * axis[0] + axis[1] * axis[1] + axis[2] * axis[2])
        val s = sin(angle / 2) / length
        return floatArrayOf(axis[0] * s, axis[1] * s, axis[2] * s, cos(angle / 2))
    }

    private fun multiply(a: FloatArray, b: FloatArray) = floatArrayOf(
        a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
        a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
        a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
        a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
    )
}
