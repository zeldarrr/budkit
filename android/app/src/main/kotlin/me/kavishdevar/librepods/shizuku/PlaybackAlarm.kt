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

import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import me.kavishdevar.librepods.shizuku.PlayedChannels.isOf
import me.kavishdevar.librepods.shizuku.PlayedChannels.isPlaying
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration.Companion.seconds

/** Lets a thread sleep until an app plays something. */
internal class PlaybackAlarm(private val appUid: Int) : AutoCloseable {
    private val audioManager = PlayedChannels.audioManager()
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var isClosed = false

    @Volatile
    private var hasPlayer = false

    /**
     * Whether another app plays media, even if it's silent. Not when its player only waits, for the network for example:
     * that can last for the whole night, and Android doesn't count it as music.
     */
    val isRinging get() = hasPlayer && audioManager.isMusicActive

    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = update(configs)
    }

    init {
        audioManager.registerAudioPlaybackCallback(callback, Handler(Looper.getMainLooper()))
        update(audioManager.activePlaybackConfigurations)
    }

    private fun update(configurations: List<AudioPlaybackConfiguration>) = lock.withLock {
        // the player of this app places its sound by itself
        hasPlayer = configurations.any { it.isPlaying() && !it.isOf(appUid) }
        changed.signalAll()
    }

    /** Returns when something plays, or when this is closed. */
    fun await() = lock.withLock {
        while (!isClosed && !isRinging) {
            // nothing tells when a player is done waiting
            val interval = if (hasPlayer) WAITING_CHECK_INTERVAL else CHECK_INTERVAL
            val isWoken = changed.await(interval.inWholeMilliseconds, java.util.concurrent.TimeUnit.MILLISECONDS)
            // In case Android didn't tell about a player. This costs nothing when the phone sleeps: it doesn't wake it up
            if (!isWoken && audioManager.isMusicActive) update(audioManager.activePlaybackConfigurations)
        }
    }

    override fun close() {
        audioManager.unregisterAudioPlaybackCallback(callback)
        lock.withLock {
            isClosed = true
            changed.signalAll()
        }
    }

    private companion object {
        val CHECK_INTERVAL = 5.seconds
        val WAITING_CHECK_INTERVAL = 1.seconds
    }
}
