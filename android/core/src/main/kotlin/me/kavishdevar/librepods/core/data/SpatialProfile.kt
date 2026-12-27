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

package me.kavishdevar.librepods.core.data

import kotlinx.serialization.Serializable

/**
 * How a listener hears where sounds come from. By default, it's an average head without outer ears.
 *
 * @param headSize compared to the average. It changes how much later a sound reaches the other ear
 * @param earNotch frequency (Hz) that the outer ears remove from what comes from the front, 0 for none. It depends on their
 *   shape, and helps to tell the front from the inside of the head
 * @param room how much of the sound is reflected by the walls. It makes the sound seem further away
 */
@Serializable
data class SpatialProfile(val headSize: Float = 1f, val earNotch: Float = 0f, val room: Float = 1f)
