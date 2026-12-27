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

package me.kavishdevar.librepods.audio

import androidx.collection.FloatFloatPair
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** From where the scene is looked at. */
enum class SceneView { BEHIND, FRONT, HEAD }

/**
 * What [BinauralRenderer] does, to look at it: where the sounds are in the room, how loud they are, how the head is turned
 * and what reaches each ear. The room follows the listener with the same [HeadInRoom] as the sound.
 *
 * Directions are those of the renderer: x to the right, y forward, z up. The head is at the origin. Nothing is allocated
 * for a frame.
 */
class SpatialScene {
    enum class Speaker { CENTER, LEFT, RIGHT }

    /** @param level index in [levels] */
    class Sound(degrees: Float, val speaker: Speaker, val gain: Float = 1f, val level: Int = speaker.ordinal) {
        /** One of the three of the theme. */
        val color = speaker.ordinal
        private val direction = floatArrayOf(sin(radians(degrees)), cos(radians(degrees)), 0f)
        val x = direction[0] * DISTANCE
        val y = direction[1] * DISTANCE

        /** How loud the waves were when they left. The last ones go on after the sound stopped. */
        val waves = FloatArray(WAVES)

        fun gainAt(ear: Int, head: FloatArray) =
            gain * BinauralRenderer.shadow(BinauralRenderer.incidence(BinauralRenderer.component(head, direction, 0), ear))
    }

    /** What is drawn. Changes with [setChannels]. */
    var sounds = STEREO()
        private set
    private var channels = 2

    /** @param channels of what is playing: more than 2 are shown where their speakers are meant to be */
    fun setChannels(channels: Int) {
        val shown = when {
            channels >= 8 -> 8
            channels >= 5 -> 6
            else -> 2
        }
        if (shown == this.channels) return
        this.channels = shown
        sounds = when (shown) {
            8 -> SURROUND_7_1()
            6 -> SURROUND_5_1()
            else -> STEREO()
        }
    }

    private val headInRoom = HeadInRoom()

    /** x, y, z, w */
    val head = floatArrayOf(0f, 0f, 0f, 1f)
    /** From 0 to 1, in the order of [SoundLevels.CHANNELS]. */
    val levels = FloatArray(SoundLevels.CHANNELS)
    private val targetLevels = FloatArray(SoundLevels.CHANNELS)

    /** The loudest of the last seconds, in dB. */
    private val peaks = FloatArray(SoundLevels.CHANNELS) { QUIETEST_PEAK }
    private var loudnessAt = 0f
    /** From 0 to 1. It has no direction: nobody hears where the lowest sounds come from. */
    val bass get() = levels[BASS]

    /** From 0 to 1, for the left and the right ear. */
    val ears = FloatArray(2)

    /** How far the waves are, from 0 to 1 / [WAVES]. */
    var wavePhase = 0f
        private set

    /** For what turns by itself, in seconds. It's stopped while nothing else moves. */
    var time = 0f
        private set

    private var heading = 0f
    private var view = SceneView.BEHIND
    private var isDragging = false
    private val orbit = Spring()
    private val follow = Spring()

    /** Around the vertical axis, in radians. */
    val cameraHeading get() = orbit.value + follow.value * heading

    /** Shows how it works without a head and without music. */
    var isDemo = false
        private set
    private var demoTime = 0f
    private val demoPose = FloatArray(3)
    private val still = FloatArray(3)
    private var changesReference = false

    fun onPose(rotationVector: FloatArray, angularVelocity: FloatArray, isDiscontinuity: Boolean) {
        if (isDemo) return
        headInRoom.onPose(rotationVector, angularVelocity, isDiscontinuity || changesReference)
        changesReference = false
    }

    fun setDemo(isDemo: Boolean) {
        if (this.isDemo == isDemo) return
        this.isDemo = isDemo
        demoTime = 0f
        changesReference = true
    }

    /** An imaginary beat, when there's no music that could be shown. */
    var isDemoSound = false
        set(value) {
            if (field && !value) targetLevels.fill(0f)
            field = value
        }

    /**
     * What counts is how it compares to the last seconds, or music, which is always loud, would hardly move anything.
     *
     * @param loudness from 0 to 1, in the order of [SoundLevels.CHANNELS]
     */
    fun setLoudness(loudness: FloatArray) {
        if (isDemoSound) return
        val fall = (time - loudnessAt).coerceIn(0f, 1f) * PEAK_FALL
        loudnessAt = time
        var loudest = QUIETEST_PEAK
        for (i in peaks.indices) {
            peaks[i] = maxOf(peaks[i] - fall, decibels(loudness.getOrElse(i) { 0f }), QUIETEST_PEAK)
            loudest = maxOf(loudest, peaks[i])
        }
        for (i in targetLevels.indices) {
            // what is much quieter than the rest stays smaller
            val top = maxOf(peaks[i], loudest - 12)
            val level = ((decibels(loudness.getOrElse(i) { 0f }) - top + RANGE) / RANGE).coerceIn(0f, 1f)
            targetLevels[i] = level * sqrt(level)
        }
    }

    /** As ears do: half of the power is only a bit quieter. */
    private fun decibels(loudness: Float) = 20 * log10(loudness.coerceAtLeast(1e-6f))

    fun lookFrom(view: SceneView) {
        this.view = view
    }

    /** @param angle in radians */
    fun drag(angle: Float) {
        isDragging = true
        orbit.value += angle
        orbit.velocity = 0f
    }

    fun release() {
        isDragging = false
        // back by the shortest way
        orbit.value = wrap(orbit.value)
    }

    /** @return whether something moved, or will without anything new */
    fun advance(elapsed: Float): Boolean {
        time += elapsed
        if (isDemo) playDemo(elapsed)
        if (isDemoSound) playDemoSound()

        var isMoving = isDemo
        val current = headInRoom.advance(elapsed, latency = 0f)
        for (i in head.indices) {
            if (abs(head[i] - current[i]) > MIN_CHANGE) isMoving = true
        }
        if (isMoving) current.copyInto(head)
        heading += wrap(2 * atan2(head[2], head[3]) - heading)

        if (!isDragging) {
            val home = if (view == SceneView.FRONT) PI.toFloat() else 0f
            if (orbit.advance(home, elapsed)) isMoving = true
        }
        if (follow.advance(if (view == SceneView.HEAD) 1f else 0f, elapsed)) isMoving = true

        for (i in levels.indices) {
            val difference = targetLevels[i] - levels[i]
            // up at once with the beat, then slowly down
            levels[i] += difference * (1 - exp(-elapsed / if (difference > 0) 0.025f else 0.13f))
            if (levels[i] < 0.005f) levels[i] = 0f
            if (levels[i] > 0f || targetLevels[i] > 0f) isMoving = true
        }
        if (advanceWaves(elapsed)) isMoving = true

        for (ear in ears.indices) {
            var power = 0f
            for (sound in sounds) {
                val gain = sound.gainAt(ear, head) * levels[sound.level]
                power += gain * gain
            }
            ears[ear] = (sqrt(power) / LOUDEST_EAR).coerceAtMost(1f)
        }
        return isMoving
    }

    private fun advanceWaves(elapsed: Float): Boolean {
        wavePhase += elapsed * WAVE_SPEED
        val leave = wavePhase >= 1f / WAVES
        if (leave) wavePhase %= 1f / WAVES
        var areVisible = false
        for (sound in sounds) {
            if (leave) {
                for (i in WAVES - 1 downTo 1) sound.waves[i] = sound.waves[i - 1]
                sound.waves[0] = levels[sound.level] * sound.gain
            }
            for (wave in sound.waves) if (wave > 0f) areVisible = true
        }
        return areVisible
    }

    private fun playDemo(elapsed: Float) {
        demoTime += elapsed
        demoPose[0] = 0.12f * sin(demoTime * 1.3f)
        demoPose[2] = 0.85f * sin(demoTime * 0.75f)
        headInRoom.onPose(demoPose, still, changesReference)
        changesReference = false
    }

    private fun playDemoSound() {
        targetLevels[0] = 0.75f * exp(-3 * (time * 1.6f % 1f))
        targetLevels[1] = 0.65f * exp(-3 * ((time * 0.8f + 0.25f) % 1f))
        targetLevels[2] = 0.65f * exp(-3 * ((time * 0.8f + 0.75f) % 1f))
        targetLevels[3] = exp(-4 * (time * 1.6f % 1f))
        for (i in 4 until targetLevels.size) targetLevels[i] = 0.7f * targetLevels[1 + i % 2]
    }

    private class Spring {
        var value = 0f
        var velocity = 0f

        /** @return whether it moves */
        fun advance(target: Float, elapsed: Float): Boolean {
            if (abs(target - value) < 1e-3f && abs(velocity) < 1e-2f) {
                val moved = value != target
                value = target
                velocity = 0f
                return moved
            }
            // short steps, or it would explode when a frame is late
            var left = elapsed
            while (left > 0f) {
                val step = minOf(left, 0.008f)
                velocity += ((target - value) * STIFFNESS - velocity * DAMPING) * step
                value += velocity * step
                left -= step
            }
            return true
        }
    }

    companion object {
        const val WAVES = 2
        private const val BASS = 3

        /** What [BinauralRenderer] makes of it: the center, the left, the right, and the ambience behind. */
        private val STEREO = {
            listOf(
                Sound(0f, Speaker.CENTER),
                Sound(-BinauralRenderer.SPEAKER_ANGLE, Speaker.LEFT),
                Sound(BinauralRenderer.SPEAKER_ANGLE, Speaker.RIGHT),
                Sound(-BinauralRenderer.SURROUND_ANGLE, Speaker.LEFT, BinauralRenderer.SURROUND_GAIN),
                Sound(BinauralRenderer.SURROUND_ANGLE, Speaker.RIGHT, BinauralRenderer.SURROUND_GAIN)
            )
        }

        // the angles of ITU-R BS.775
        private val FRONT = {
            listOf(
                Sound(0f, Speaker.CENTER), Sound(-30f, Speaker.LEFT), Sound(30f, Speaker.RIGHT)
            )
        }
        private val SURROUND_5_1 = { FRONT() + listOf(Sound(-110f, Speaker.LEFT, 0.7f, level = 4), Sound(110f, Speaker.RIGHT, 0.7f, level = 5)) }
        private val SURROUND_7_1 = {
            FRONT() + listOf(
                Sound(-95f, Speaker.LEFT, 0.7f, level = 6), Sound(95f, Speaker.RIGHT, 0.7f, level = 7),
                Sound(-145f, Speaker.LEFT, 0.7f, level = 4), Sound(145f, Speaker.RIGHT, 0.7f, level = 5)
            )
        }

        const val DISTANCE = 1.55f

        private const val WAVE_SPEED = 0.42f
        // in dB: nothing gets bigger only because everything is quiet, and what is this far below the peak is at rest
        private const val QUIETEST_PEAK = -26f
        private const val RANGE = 16f
        private const val PEAK_FALL = 3f // per second
        // what the ear on the side of the loudest sound gets
        private const val LOUDEST_EAR = 3.4f
        // a rotation of about 0.1 degrees
        private const val MIN_CHANGE = 1e-3f
        private const val STIFFNESS = 90f
        private const val DAMPING = 13f

        private fun radians(degrees: Float) = degrees * PI.toFloat() / 180

        private fun wrap(angle: Float): Float {
            var result = angle
            while (result > PI) result -= 2 * PI.toFloat()
            while (result < -PI) result += 2 * PI.toFloat()
            return result
        }
    }
}

/** Places the points of a [SpatialScene] on the screen, seen from a bit above. */
class SceneCamera {
    private var sinHeading = 0f
    private var cosHeading = 1f

    /** On the screen, for a scene around 0 that is 1 wide. Down is positive. */
    var x = 0f
        private set
    var y = 0f
        private set
    /** The size of something that is 1 wide. */
    var scale = 0f
        private set
    /** How much further than the head it is. */
    var depth = 0f
        private set

    fun turn(heading: Float) {
        sinHeading = sin(heading)
        cosHeading = cos(heading)
    }

    fun project(px: Float, py: Float, pz: Float) {
        val right = px * cosHeading + py * sinHeading
        val forward = -px * sinHeading + py * cosHeading
        depth = forward * COS_TILT - pz * SIN_TILT
        scale = FOCAL / (CAMERA_DISTANCE + depth)
        x = right * scale
        y = -(forward * SIN_TILT + pz * COS_TILT) * scale
    }

    /** Where a flat circle at the height [pz] starts and ends on the screen, from the top. */
    fun floorBounds(px: Float, py: Float, radius: Float, pz: Float): FloatFloatPair {
        // away from the camera
        val awayX = -sinHeading * radius
        val awayY = cosHeading * radius
        project(px + awayX, py + awayY, pz)
        val top = y
        project(px - awayX, py - awayY, pz)
        return FloatFloatPair(top, y)
    }

    /** [project] for a point of the head, which is turned by [q] first. */
    fun projectHead(q: FloatArray, px: Float, py: Float, pz: Float) {
        val tx = 2 * (q[1] * pz - q[2] * py)
        val ty = 2 * (q[2] * px - q[0] * pz)
        val tz = 2 * (q[0] * py - q[1] * px)
        project(
            px + q[3] * tx + q[1] * tz - q[2] * ty,
            py + q[3] * ty + q[2] * tx - q[0] * tz,
            pz + q[3] * tz + q[0] * ty - q[1] * tx
        )
    }

    private companion object {
        const val CAMERA_DISTANCE = 4.6f
        const val FOCAL = 1.2f
        val SIN_TILT = sin(38 * PI.toFloat() / 180)
        val COS_TILT = cos(38 * PI.toFloat() / 180)
    }
}
