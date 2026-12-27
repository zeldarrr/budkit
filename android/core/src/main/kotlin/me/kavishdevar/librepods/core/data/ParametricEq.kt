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
 * Applied by the phone, unlike [me.kavishdevar.librepods.core.bluetooth.aacp.types.CustomEq], which AirPods apply.
 *
 * @param bands made by the user
 * @param tuning used instead of [bands]
 * @param isExact whether BudKit does it itself instead of Android, which isn't precise with the bass. Apps then don't know
 *   about the delay of Bluetooth
 */
@Serializable
data class ParametricEq(
    val isEnabled: Boolean = false,
    val bands: List<EqBand> = emptyList(),
    val isExact: Boolean = false,
    val tuning: EqTuning? = null
) {
    /** What has to be heard. */
    val activeBands: List<EqBand>
        get() = if (isEnabled) tuning?.bands ?: bands else emptyList()

    companion object {
        const val MAX_BANDS = 20
    }
}

/**
 * @param frequency in Hz, the middle of what changes
 * @param gain in decibels
 * @param q how narrow it is
 */
@Serializable
data class EqBand(
    val type: EqBandType = EqBandType.PEAK,
    val frequency: Float = 1_000f,
    val gain: Float = 0f,
    val q: Float = 1f
) {
    /** Within what can be calculated and shown. */
    fun coerced() = copy(
        frequency = frequency.coerceIn(MIN_FREQUENCY, MAX_FREQUENCY),
        gain = gain.coerceIn(-MAX_GAIN, MAX_GAIN),
        q = q.coerceIn(MIN_Q, MAX_Q)
    )

    companion object {
        const val MIN_FREQUENCY = 20f
        const val MAX_FREQUENCY = 20_000f
        const val MAX_GAIN = 15f
        const val MIN_Q = 0.2f
        const val MAX_Q = 10f
    }
}

@Serializable
enum class EqBandType { PEAK, LOW_SHELF, HIGH_SHELF }
