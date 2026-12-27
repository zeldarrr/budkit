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
 * Ready-made settings that bring AirPods Pro 3 closer to a curve known to please. They come from
 * https://github.com/kunkun9527/airpods-pro3-eq (MIT, see licenses/airpods-pro3-eq.txt), which made them from several
 * measurements on a B&K 5128, with noise cancellation and at about 60% of the volume.
 *
 * These are the versions that change nothing above 6 kHz, where measurements don't agree with each other.
 */
@Serializable
enum class EqTuning(val bands: List<EqBand>) {
    /** Harman 2025, what most people preferred in listening tests. */
    HARMAN(
        listOf(
            EqBand(EqBandType.LOW_SHELF, 92f, -3.9f, 0.91f),
            EqBand(EqBandType.PEAK, 27f, -4.0f, 0.5f),
            EqBand(EqBandType.PEAK, 152f, 1.7f, 2.14f),
            EqBand(EqBandType.PEAK, 289f, -1.4f, 0.8f),
            EqBand(EqBandType.PEAK, 1_488f, 2.2f, 3.11f),
            EqBand(EqBandType.PEAK, 2_300f, -0.4f, 4.0f),
            EqBand(EqBandType.PEAK, 3_163f, 3.9f, 2.0f),
            EqBand(EqBandType.PEAK, 4_159f, 3.2f, 1.9f),
            EqBand(EqBandType.PEAK, 5_839f, -2.4f, 4.0f)
        )
    ),

    /** IEF Preference 2025, the one of Crinacle. */
    IEF(
        listOf(
            EqBand(EqBandType.LOW_SHELF, 111f, -2.0f, 1.0f),
            EqBand(EqBandType.PEAK, 239f, -2.0f, 2.34f),
            EqBand(EqBandType.PEAK, 401f, -1.6f, 2.71f),
            EqBand(EqBandType.PEAK, 1_052f, -1.1f, 4.0f),
            EqBand(EqBandType.PEAK, 1_429f, 2.7f, 1.79f),
            EqBand(EqBandType.PEAK, 3_515f, 4.4f, 1.7f),
            EqBand(EqBandType.PEAK, 5_617f, -4.7f, 4.0f)
        )
    ),

    /** JM-1 with a tilt of -10 dB, close to neutral. */
    JM1(
        listOf(
            EqBand(EqBandType.LOW_SHELF, 93f, -4.0f, 0.91f),
            EqBand(EqBandType.PEAK, 30f, -4.1f, 0.5f),
            EqBand(EqBandType.PEAK, 151f, 1.6f, 2.28f),
            EqBand(EqBandType.PEAK, 298f, -1.2f, 0.82f),
            EqBand(EqBandType.PEAK, 1_047f, -1.0f, 4.0f),
            EqBand(EqBandType.PEAK, 1_431f, 2.3f, 2.15f),
            EqBand(EqBandType.PEAK, 3_500f, 3.9f, 1.77f),
            EqBand(EqBandType.PEAK, 5_604f, -4.9f, 4.0f)
        )
    )
}
