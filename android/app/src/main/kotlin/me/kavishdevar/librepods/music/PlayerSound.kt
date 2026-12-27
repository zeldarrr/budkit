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

package me.kavishdevar.librepods.music

import kotlinx.coroutines.flow.MutableStateFlow
import me.kavishdevar.librepods.audio.HeadInRoom
import me.kavishdevar.librepods.audio.SoundLevels
import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.data.SpatialProfile

/**
 * What the player of BudKit needs to place the sound by itself. The movements of the head come straight from AirPods, so it
 * needs no special permission, and unlike with the spatial audio of Android, moving the phone changes nothing.
 */
object PlayerSound {
    /** The same switch as for the other apps. */
    val isSurround = MutableStateFlow(false)

    /** Whether something is played by [SurroundOutput] right now. The head is only followed if [isSurround] is on too. */
    val isPlaying = MutableStateFlow(false)

    val head = HeadInRoom()

    @Volatile
    var profile = SpatialProfile()

    @Volatile
    var equalizer: List<EqBand> = emptyList()

    val levels = SoundLevels()

    @Volatile
    var latency: Float? = null

    /** Of the song that plays, or played last. */
    @Volatile
    var channels = 2
}
