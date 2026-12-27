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

import kotlin.time.Duration.Companion.seconds

/**
 * How loud the sound was for a short while, to show it when it is heard and not when it is made: Bluetooth is late.
 *
 * Written by the thread of the sound, which never waits for the one that reads. At worst, that one gets a value which was
 * just replaced.
 */
class SoundLevels {
    private val times = LongArray(SIZE)
    private val values = FloatArray(SIZE * CHANNELS)

    @Volatile
    private var count = 0

    @Volatile
    private var readAt: Long? = null

    /** Nobody looks most of the time, and then there's nothing to measure. */
    fun isWanted(now: Long) = readAt.let { it != null && now - it < KEPT_FOR }

    fun add(now: Long, levels: FloatArray) {
        val index = count % SIZE
        times[index] = now
        levels.copyInto(values, index * CHANNELS, 0, CHANNELS)
        count++
    }

    /** @param latency in seconds. @return the loudest that was heard since the previous picture, for each of [CHANNELS] */
    fun read(now: Long, latency: Float): FloatArray {
        readAt = now
        val heardAt = now - (latency * 1e9f).toLong()
        val last = count - 1
        for (i in last downTo maxOf(0, last - SIZE + 2)) {
            val index = i % SIZE
            if (times[index] > heardAt) continue
            // nothing was played since
            if (heardAt - times[index] > MAX_AGE) break
            val loudest = values.copyOfRange(index * CHANNELS, (index + 1) * CHANNELS)
            // a beat is shorter than the time between two pictures
            for (before in i - 1 downTo maxOf(0, last - SIZE + 2)) {
                val other = before % SIZE
                if (heardAt - times[other] > SHOWN_FOR) break
                for (n in 0 until CHANNELS) loudest[n] = maxOf(loudest[n], values[other * CHANNELS + n])
            }
            return loudest
        }
        return FloatArray(CHANNELS)
    }

    companion object {
        /** The center, the left, the right, the bass, the left and the right behind, then those on the sides. */
        const val CHANNELS = 8
        // more than a second: there's one for each 10 ms
        private const val SIZE = 128
        private val KEPT_FOR = 1.seconds.inWholeNanoseconds
        private const val SHOWN_FOR = 33_000_000L
        private const val MAX_AGE = 100_000_000L
    }
}
