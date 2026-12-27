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
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformLatest
import me.kavishdevar.librepods.shizuku.IPrivilegedService
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SurroundPlayback"

/**
 * Decides who places the sound. BudKit only gets what apps play once it's mixed down to stereo, so what has more channels
 * is better left to the spatial audio of Android, when that one is on for the AirPods.
 */
internal class SurroundDecision {
    var isSurround = false
        private set

    /** @param channels of what is playing, 0 for nothing. @param canAndroid only asked when it matters */
    fun update(channels: Int, canAndroid: (channels: Int) -> Boolean): Boolean {
        isSurround = when {
            // a video that is paused goes on later
            channels == 0 -> isSurround
            channels <= 2 -> false
            // it doesn't answer reliably while the sound moves from one to the other
            else -> isSurround || canAndroid(channels)
        }
        return isSurround
    }

    fun forget() {
        isSurround = false
    }
}

/** Whether the spatial audio of Android has to replace the one of BudKit for what is playing. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun surroundPlayback(context: Context, service: IPrivilegedService): Flow<Boolean> = flow {
    val audioManager = context.getSystemService(AudioManager::class.java)
    val decision = SurroundDecision()

    emitAll(
        playbackChanges(audioManager).transformLatest {
            try {
                var channels = 0
                // how many channels there are is only known a moment after it started
                for (wait in listOf(Duration.ZERO, FORMAT_DELAY)) {
                    delay(wait)
                    channels = service.playedChannels
                    emit(decision.update(channels, audioManager::canSpatialize))
                }
                if (channels == 0 && decision.isSurround) {
                    delay(PAUSE)
                    decision.forget()
                    emit(false)
                }
            } catch (e: RemoteException) {
                // there will be another one
                Log.d(TAG, "the privileged service died", e)
            }
        }
    )
}.distinctUntilChanged().flowOn(Dispatchers.Default)

private val FORMAT_DELAY = 300.milliseconds
private val PAUSE = 60.seconds

private fun AudioManager.canSpatialize(channels: Int): Boolean {
    val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()
    val format = AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(48_000)
        .setChannelMask(if (channels >= 8) AudioFormat.CHANNEL_OUT_7POINT1_SURROUND else AudioFormat.CHANNEL_OUT_5POINT1)
        .build()
    return spatializer.run { isAvailable && isEnabled && canBeSpatialized(attributes, format) }
}

/** Also once at the start. */
internal fun playbackChanges(audioManager: AudioManager): Flow<Unit> = callbackFlow {
    val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            trySend(Unit)
        }
    }
    trySend(Unit)
    audioManager.registerAudioPlaybackCallback(callback, Handler(Looper.getMainLooper()))
    awaitClose { audioManager.unregisterAudioPlaybackCallback(callback) }
}.conflate()
