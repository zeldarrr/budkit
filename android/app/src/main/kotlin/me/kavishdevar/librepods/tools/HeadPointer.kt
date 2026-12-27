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

package me.kavishdevar.librepods.tools

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sqrt

/** Turns the movements of the head into those of a mouse. */
class HeadPointer {
    /** 1 is the usual one. */
    @Volatile
    var speed = 1f

    private var x = 0f
    private var y = 0f
    private var wheel = 0f

    private var smoothRight = 0f
    private var smoothDown = 0f

    /** Heads are rarely upright, so it's compared to how it was at the start. */
    private var usualTilt: Float? = null
    private var isScrolling = false

    /** Starts again from the current position of the head. */
    @Synchronized
    fun reset() {
        x = 0f
        y = 0f
        wheel = 0f
        smoothRight = 0f
        smoothDown = 0f
        usualTilt = null
        isScrolling = false
    }

    /**
     * @param up how fast the head nods up, in rad/s
     * @param left how fast it turns to the left, in rad/s
     * @param tilt how much it leans to the right, in degrees
     * @param elapsed since the last time, in seconds
     */
    @Synchronized
    fun add(up: Float, left: Float, tilt: Float, elapsed: Float) {
        val usual = usualTilt ?: tilt.also { usualTilt = it }
        val lean = tilt - usual
        isScrolling = abs(lean) > if (isScrolling) SCROLL_END else SCROLL_START
        if (isScrolling) {
            // leaning also turns the head a bit, which shouldn't move the pointer away from what is scrolled
            smoothRight = 0f
            smoothDown = 0f
            val rate = ((abs(lean) - SCROLL_END) * SCROLL_RATE).coerceAtMost(MAX_SCROLL_RATE)
            wheel -= lean.sign * rate * elapsed
            return
        }

        val right = -left * DEGREES
        val down = -up * DEGREES
        // trembling is slow, so only slow movements are smoothed
        val rate = sqrt(right * right + down * down)
        val smoothing = 1 - exp(-elapsed / (SMOOTHING / (1 + rate / 12)))
        smoothRight += (right - smoothRight) * smoothing
        smoothDown += (down - smoothDown) * smoothing

        val smoothRate = sqrt(smoothRight * smoothRight + smoothDown * smoothDown)
        if (smoothRate < STILL) return
        val pixels = pixelsPerDegree(smoothRate) * speed * elapsed * (1 - STILL / smoothRate)
        x += smoothRight * pixels
        y += smoothDown * pixels
    }

    /** What to send now, as whole numbers: right, down and the notches of the wheel. The rest is kept for the next time. */
    @Synchronized
    fun take(): IntArray {
        // in two parts, the reports of AirPods are too far apart for the pointer to look smooth
        val right = (if (abs(x) < 2) x else x * 0.6f).toInt()
        val down = (if (abs(y) < 2) y else y * 0.6f).toInt()
        val notches = wheel.toInt()
        x -= right
        y -= down
        wheel -= notches
        return intArrayOf(right.coerceIn(-MAX, MAX), down.coerceIn(-MAX, MAX), notches.coerceIn(-127, 127))
    }

    private companion object {
        const val DEGREES = 180 / PI.toFloat()
        const val STILL = 0.8f // degrees per second
        const val SMOOTHING = 0.09f
        const val SCROLL_START = 14f
        const val SCROLL_END = 10f
        const val SCROLL_RATE = 0.6f
        const val MAX_SCROLL_RATE = 14f // notches per second
        const val MAX = 32_767

        /** Slow movements are precise, fast ones go across the screen. */
        fun pixelsPerDegree(rate: Float): Float {
            val part = (rate / 70).coerceIn(0f, 1f)
            return 17 + 38 * part * part * (3 - 2 * part)
        }
    }
}
