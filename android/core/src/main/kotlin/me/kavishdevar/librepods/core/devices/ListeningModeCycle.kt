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

package me.kavishdevar.librepods.core.devices

/** The modes that pressing and holding goes through, the way AirPods write them: one bit for each. There are always at least two. */
object ListeningModeCycle {
    const val OFF = 0x01
    const val NOISE_CANCELLATION = 0x02
    const val TRANSPARENCY = 0x04
    const val ADAPTIVE = 0x08

    const val DEFAULT = NOISE_CANCELLATION or TRANSPARENCY

    /** In the order of the cycle, with the value of the listening mode for each. */
    private val order = listOf(OFF to 1, TRANSPARENCY to 3, ADAPTIVE to 4, NOISE_CANCELLATION to 2)

    /**
     * What is really gone through.
     *
     * @param modes null when nobody knows
     * @param isOffAllowed AirPods skip it otherwise, even if it's one of the modes
     */
    fun of(modes: Int?, isOffAllowed: Boolean): Int {
        val known = (modes ?: 0) and order.sumOf { it.first } and (if (isOffAllowed) 0.inv() else OFF.inv())
        return if (Integer.bitCount(known) >= 2) known else known or DEFAULT
    }

    /** With or without [mode]. Null when there wouldn't be enough left. */
    fun toggled(modes: Int, mode: Int): Int? = (modes xor mode).takeIf { Integer.bitCount(it) >= 2 }

    /** @param current the listening mode of now, null when it isn't known. It starts at the first one if it isn't part of them */
    fun next(modes: Int, current: Int?): Int {
        val values = order.filter { modes and it.first != 0 }.map { it.second }
        return values[(values.indexOf(current) + 1) % values.size]
    }
}
