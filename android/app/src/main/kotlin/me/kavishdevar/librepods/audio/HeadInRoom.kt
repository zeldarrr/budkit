package me.kavishdevar.librepods.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Orientation of the head in the virtual room of [BinauralRenderer], from the poses sent by AirPods.
 *
 * The room stays still while the head moves, then turns to face the listener again once they have been looking somewhere
 * else for a while. Otherwise the sound would stay on one side after turning in the street or on a chair.
 */
class HeadInRoom {
    private val pose = floatArrayOf(0f, 0f, 0f, 1f)
    private var heading = 0f
    private val velocity = FloatArray(3)
    private val pastVelocity = FloatArray(3)
    private var poseAge = Float.MAX_VALUE
    private var isFirstPose = true

    private var roomHeading = 0f
    private var anchor = 0f
    private var stillTime = 0f
    private var isRecentering = false

    private val orientation = floatArrayOf(0f, 0f, 0f, 1f)

    // reused by each call, there are 200 per second
    private val movement = FloatArray(4)
    private val predicted = FloatArray(4)
    private val room = FloatArray(4)
    private val target = FloatArray(4)

    /**
     * @param rotationVector orientation of the head (rad)
     * @param angularVelocity in the frame of the head (rad/s)
     * @param isDiscontinuity the reference of the poses changed, the head itself didn't move
     */
    @Synchronized
    fun onPose(rotationVector: FloatArray, angularVelocity: FloatArray, isDiscontinuity: Boolean) {
        val previousHeading = heading
        toQuaternion(rotationVector, 1f, pose)
        angularVelocity.copyInto(velocity, 0, 0, 3)
        poseAge = 0f

        heading = heading(pose)
        if (isFirstPose) {
            roomHeading = heading
            anchor = heading
        } else if (isDiscontinuity) {
            roomHeading = wrap(roomHeading + heading - previousHeading)
            anchor = wrap(anchor + heading - previousHeading)
        }
        isFirstPose = false
    }

    /** For when time went by without [advance]: the head may face something else by now. */
    @Synchronized
    fun restart() {
        poseAge = Float.MAX_VALUE
        isFirstPose = true
    }

    /**
     * Advances by [elapsed] seconds.
     *
     * @param latency how long it takes until the sound made with this orientation is heard, in seconds
     * @return the orientation (x, y, z, w). The array is reused by the next call
     */
    @Synchronized
    fun advance(elapsed: Float, latency: Float = DEFAULT_LATENCY): FloatArray {
        poseAge += elapsed
        if (poseAge > MAX_POSE_AGE) {
            // AirPods stopped reporting, for example because their microphone is in use
            approach(FORWARD, 1 - exp(-elapsed / 0.5f))
            isFirstPose = true
            return orientation
        }

        updateRoom(heading, elapsed)

        // the sound is heard later than it is made, so aim at where the head is going
        val lead = travel(poseAge + latency + SMOOTHING) * remainingSpeed(elapsed)
        toQuaternion(velocity, lead, movement)
        multiply(pose, movement, predicted)
        room[2] = -sin(roomHeading / 2)
        room[3] = cos(roomHeading / 2)
        multiply(room, predicted, target)
        approach(target, 1 - exp(-elapsed / SMOOTHING))
        return orientation
    }

    /**
     * For how long the current velocity would have to last, to end up where the head is after [duration]. That's less,
     * because heads don't keep turning. Predicting the average of recorded movements takes a bit more than this, but then
     * the sound goes too far whenever a quick movement ends.
     */
    private fun travel(duration: Float) = MOVEMENT_DURATION * (1 - exp(-duration / MOVEMENT_DURATION))

    /** @return 1, or less when the head slows down, since it's about to stop */
    private fun remainingSpeed(elapsed: Float): Float {
        val amount = 1 - exp(-elapsed / SLOWING_DURATION)
        var squares = 0f
        var change = 0f
        for (i in 0..2) {
            pastVelocity[i] += (velocity[i] - pastVelocity[i]) * amount
            squares += velocity[i] * velocity[i]
            change += (velocity[i] - pastVelocity[i]) * velocity[i]
        }
        return if (change < 0) (1 + 2 * change / squares).coerceAtLeast(0f) else 1f
    }

    private fun updateRoom(heading: Float, elapsed: Float) {
        if (abs(wrap(heading - anchor)) > STILL_ANGLE) {
            anchor = heading
            stillTime = 0f
            isRecentering = false
        } else {
            stillTime += elapsed
        }

        val difference = wrap(heading - roomHeading)
        if (stillTime > RECENTER_DELAY && abs(difference) > radians(3f)) isRecentering = true
        if (isRecentering) {
            roomHeading = wrap(roomHeading + difference * (1 - exp(-elapsed / RECENTER_DURATION)))
            if (abs(difference) < radians(0.5f)) isRecentering = false
        }
    }

    private fun approach(target: FloatArray, amount: Float) {
        // q and -q are the same rotation, take the shortest way
        var alignment = 0f
        for (i in 0..3) alignment += orientation[i] * target[i]
        val sign = if (alignment < 0) -1 else 1
        var squares = 0f
        for (i in 0..3) {
            orientation[i] += (sign * target[i] - orientation[i]) * amount
            squares += orientation[i] * orientation[i]
        }
        val length = sqrt(squares)
        for (i in 0..3) orientation[i] /= length
    }

    companion object {
        /** About what it is with AirPods, in seconds. */
        const val DEFAULT_LATENCY = 0.3f

        private val FORWARD = floatArrayOf(0f, 0f, 0f, 1f)

        private const val MAX_POSE_AGE = 0.4f
        private const val SMOOTHING = 0.03f
        private const val MOVEMENT_DURATION = 0.17f
        private const val SLOWING_DURATION = 0.04f

        private val STILL_ANGLE = radians(12f)
        private const val RECENTER_DELAY = 6f
        private const val RECENTER_DURATION = 1.2f

        private fun radians(degrees: Float) = degrees * PI.toFloat() / 180

        private fun wrap(angle: Float): Float {
            var result = angle
            while (result > PI) result -= 2 * PI.toFloat()
            while (result < -PI) result += 2 * PI.toFloat()
            return result
        }

        /** The part of the orientation that is a rotation around the vertical axis. */
        private fun heading(q: FloatArray) = wrap(2 * atan2(q[2], q[3]))

        /** [scale] multiplies the angle. */
        private fun toQuaternion(rotationVector: FloatArray, scale: Float, result: FloatArray) {
            val x = rotationVector[0] * scale
            val y = rotationVector[1] * scale
            val z = rotationVector[2] * scale
            val angle = sqrt(x * x + y * y + z * z)
            val ratio = if (angle > 1e-6f) sin(angle / 2) / angle else 0.5f
            result[0] = x * ratio
            result[1] = y * ratio
            result[2] = z * ratio
            result[3] = cos(angle / 2)
        }

        /** [result] can't be [a] or [b]. */
        private fun multiply(a: FloatArray, b: FloatArray, result: FloatArray) {
            result[0] = a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1]
            result[1] = a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0]
            result[2] = a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3]
            result[3] = a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
        }
    }
}
