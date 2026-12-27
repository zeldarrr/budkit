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
import me.kavishdevar.librepods.core.devices.NoiseControlMode

@Serializable
enum class SceneKind { FOCUS, OUTSIDE, CINEMA, MUSIC }

/**
 * Settings that go together, for a moment. What is null stays as it is.
 *
 * @param apps package names, for it to start by itself when one of them plays something
 */
@Serializable
data class Scene(
    val kind: SceneKind,
    val listeningMode: NoiseControlMode? = null,
    val surround: Boolean? = null,
    val equalizer: Boolean? = null,
    val apps: Set<String> = emptySet()
) {
    companion object {
        val DEFAULTS = listOf(
            Scene(SceneKind.FOCUS, NoiseControlMode.NOISE_CANCELLATION, surround = false),
            Scene(SceneKind.OUTSIDE, NoiseControlMode.TRANSPARENCY),
            Scene(SceneKind.CINEMA, NoiseControlMode.NOISE_CANCELLATION, surround = true),
            Scene(SceneKind.MUSIC, surround = true)
        )
    }
}

/** What scenes change. The listening mode is only known by the AirPods: null when they aren't there. */
@Serializable
data class SceneValues(val listeningMode: NoiseControlMode?, val surround: Boolean, val equalizer: Boolean)

/**
 * The scene that is on.
 *
 * @param app the one that started it, null for the user
 * @param before what there was, to go back to it
 * @param set what it changed that to
 */
@Serializable
data class ActiveScene(val kind: SceneKind, val app: String? = null, val before: SceneValues, val set: SceneValues) {
    /** Without the scene. What was changed by hand since then stays. */
    fun undo(now: SceneValues) = SceneValues(
        listeningMode = if (now.listeningMode == set.listeningMode) before.listeningMode else now.listeningMode,
        surround = if (now.surround == set.surround) before.surround else now.surround,
        equalizer = if (now.equalizer == set.equalizer) before.equalizer else now.equalizer
    )
}
