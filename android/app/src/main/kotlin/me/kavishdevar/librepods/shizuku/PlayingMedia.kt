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

package me.kavishdevar.librepods.shizuku

import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.util.Log

private const val TAG = "PlayingMedia"

internal object PlayingMedia {
    /**
     * Pauses the apps that are playing, and only these: a media key goes to the last one that played, and some start again
     * when they are asked to pause twice.
     */
    fun pause() {
        try {
            val sessions = ShellIdentity.context.getSystemService(MediaSessionManager::class.java).getActiveSessions(null)
            val playing = sessions.filter { it.playbackState?.state in PLAYING }
            Log.i(TAG, "pausing ${playing.size} of ${sessions.size} sessions")
            playing.forEach { it.transportControls.pause() }
        } catch (e: RuntimeException) { // depends on the permissions of the shell
            Log.e(TAG, "couldn't pause", e)
        }
    }

    private val PLAYING = setOf(PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING)
}
