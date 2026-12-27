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

/** Pauses the music later. */
object SleepTimer {
    /** @param at in milliseconds, null to wait until the song is over */
    data class State(val at: Long?) {
        val isEndOfTrack get() = at == null
    }

    val state = MutableStateFlow<State?>(null)

    fun start(minutes: Int) {
        state.value = State(System.currentTimeMillis() + minutes * 60_000L)
    }

    fun startUntilEndOfTrack() {
        state.value = State(null)
    }

    fun stop() {
        state.value = null
    }
}
