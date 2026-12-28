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

package me.kavishdevar.librepods.services

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration

private val MEDIA_USAGES = setOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN)

/** Whether an app plays music, a video or a game now. Android only tells apps about what is really playing. */
fun Context.isMediaPlaying(): Flow<Boolean> = callbackFlow {
    val audioManager = getSystemService(AudioManager::class.java)
    fun update(configurations: List<AudioPlaybackConfiguration>) {
        trySend(configurations.any { it.audioAttributes.usage in MEDIA_USAGES })
    }

    val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) = update(configs)
    }
    audioManager.registerAudioPlaybackCallback(callback, Handler(Looper.getMainLooper()))
    update(audioManager.activePlaybackConfigurations)
    awaitClose { audioManager.unregisterAudioPlaybackCallback(callback) }
}.conflate().distinctUntilChanged()

/** Without the interruptions that are shorter than [duration]. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<Boolean>.lastingFor(duration: Duration): Flow<Boolean> = transformLatest {
    if (!it) delay(duration)
    emit(it)
}
