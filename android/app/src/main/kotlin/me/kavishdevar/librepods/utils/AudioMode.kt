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

package me.kavishdevar.librepods.utils

import android.media.AudioManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Whether a phone or VoIP call is ringing or ongoing. */
val AudioManager.isInCall: Flow<Boolean>
    get() = callbackFlow {
        val listener = AudioManager.OnModeChangedListener { mode -> trySend(mode != AudioManager.MODE_NORMAL) }
        addOnModeChangedListener(Runnable::run, listener)
        trySend(mode != AudioManager.MODE_NORMAL)
        awaitClose { removeOnModeChangedListener(listener) }
    }.distinctUntilChanged()
