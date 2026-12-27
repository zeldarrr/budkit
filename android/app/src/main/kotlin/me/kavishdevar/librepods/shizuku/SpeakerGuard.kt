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

/**
 * Keeps music from going on through the speaker of the phone when headphones disconnect. Android tells apps to pause then,
 * but not while something else handles the sound of the media, like [MediaSpatializer].
 *
 * All times are in seconds.
 *
 * @param pause has to pause what is playing
 */
class SpeakerGuard(private val pause: () -> Unit) {
    private var playingSince: Float? = null
    private var isOnHeadphones = false
    private var cutAt: Float? = null
    private var silentSince: Float? = null
    private var hasPaused = false

    @Synchronized
    fun onPlay(now: Float) {
        playingSince = now
    }

    @Synchronized
    fun onStop() {
        playingSince = null
        cutAt = null
    }

    @Synchronized
    fun onRoute(isHeadphones: Boolean, isSpeaker: Boolean, now: Float) {
        val since = playingSince
        // when it only starts now, the user chose to play on the speaker: the output was already gone
        if (isOnHeadphones && isSpeaker && since != null && now - since > JUST_STARTED) {
            cutAt = now
            silentSince = null
            hasPaused = false
        } else if (isHeadphones) cutAt = null
        isOnHeadphones = isHeadphones
    }

    /** @return whether what comes from the apps must not be heard */
    @Synchronized
    fun isMuted(isSilent: Boolean, now: Float): Boolean {
        val cut = cutAt ?: return false
        if (isSilent) {
            val since = silentSince ?: now.also { silentSince = it }
            // paused. What comes next was asked for
            if (now - since > PAUSED) cutAt = null
        } else {
            silentSince = null
            // it may have been paused right before, the last sounds are still coming
            if (!hasPaused && now - cut > STILL_PLAYING) {
                hasPaused = true
                pause()
            }
            // games can't be paused, and go on with any other headphones too
            if (now - cut > GIVE_UP) cutAt = null
        }
        return cutAt != null
    }

    /** From now on, nothing mutes the sound anymore. */
    @Synchronized
    fun onClose() {
        if (cutAt != null && !hasPaused && silentSince == null) pause()
        cutAt = null
    }

    private companion object {
        const val JUST_STARTED = 1.5f
        const val STILL_PLAYING = 0.3f
        const val PAUSED = 0.4f
        const val GIVE_UP = 4f
    }
}
