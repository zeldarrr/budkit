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

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Process

/** Finds out whether apps play in stereo or in 5.1. Android only tells it to the ones that can change where sound goes. */
@SuppressLint("PrivateApi", "DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
internal object PlayedChannels {
    private const val PLAYER_STATE_STARTED = 2

    private val configuration = AudioPlaybackConfiguration::class.java
    private val getState = configuration.getMethod("getPlayerState")
    private val getPid = configuration.getMethod("getClientPid")
    private val getUid = configuration.getMethod("getClientUid")
    private val getChannelMask = configuration.getMethod("getChannelMask")

    private val usages = listOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN)

    fun count(): Int = audioManager().activePlaybackConfigurations
        .filter { it.isPlaying() }
        .maxOfOrNull { Integer.bitCount(getChannelMask.invoke(it) as Int) } ?: 0

    fun uids(): IntArray = audioManager().activePlaybackConfigurations
        .filter { it.isPlaying() }
        .map { getUid.invoke(it) as Int }.distinct().toIntArray()

    fun audioManager(): AudioManager = ShellIdentity.context.getSystemService(AudioManager::class.java)

    /** Whether another app plays media, even if it's silent. */
    fun AudioPlaybackConfiguration.isPlaying(): Boolean = audioAttributes.usage in usages &&
        getState.invoke(this) == PLAYER_STATE_STARTED &&
        // the media spatializer itself
        getPid.invoke(this) != Process.myPid()

    fun AudioPlaybackConfiguration.isOf(uid: Int): Boolean = getUid.invoke(this) == uid
}
