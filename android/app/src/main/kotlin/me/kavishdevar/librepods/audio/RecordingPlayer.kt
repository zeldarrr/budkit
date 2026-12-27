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

package me.kavishdevar.librepods.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import me.kavishdevar.librepods.core.data.recording.Recording

/** Plays the recordings in the app, one at a time. Only for the main thread. */
@Stable
class RecordingPlayer(context: Context) : AutoCloseable {
    private val context = context.applicationContext
    private val audioManager = context.getSystemService(AudioManager::class.java)

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    // what was playing before starts again after
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) pause() }
        .build()

    // not suddenly on the speaker when the headphones go away
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause()
    }
    private var isReceiverRegistered = false

    private var player: MediaPlayer? = null

    var recording by mutableStateOf<Recording?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    var hasFailed by mutableStateOf(false)
        private set

    var position by mutableIntStateOf(0)
        private set

    fun toggle(recording: Recording) {
        when {
            recording != this.recording || player == null -> open(recording)
            isPlaying -> pause()
            else -> play()
        }
    }

    fun seekTo(milliseconds: Int) {
        val player = player ?: return
        position = milliseconds
        player.seekTo(milliseconds.toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    fun updatePosition() {
        if (isPlaying) player?.let { position = it.currentPosition }
    }

    fun stop() {
        pause()
        player?.release()
        player = null
        recording = null
        hasFailed = false
        position = 0
    }

    override fun close() = stop()

    private fun open(recording: Recording) {
        stop()
        this.recording = recording

        val player = MediaPlayer()
        this.player = player
        try {
            player.setAudioAttributes(attributes)
            player.setOnCompletionListener {
                pause()
                seekTo(0)
            }
            player.setOnErrorListener { _, what, extra ->
                fail("error $what, $extra")
                true
            }
            player.setDataSource(recording.file.path)
            player.prepare()
            play()
        } catch (e: Exception) {
            fail("couldn't open it", e)
        }
    }

    private fun play() {
        val player = player ?: return
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return

        if (!isReceiverRegistered) {
            ContextCompat.registerReceiver(
                context,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            isReceiverRegistered = true
        }
        player.start()
        isPlaying = true
    }

    private fun pause() {
        if (isReceiverRegistered) {
            context.unregisterReceiver(noisyReceiver)
            isReceiverRegistered = false
        }
        if (!isPlaying) return

        isPlaying = false
        player?.let {
            if (it.isPlaying) it.pause()
            position = it.currentPosition
        }
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    private fun fail(message: String, e: Exception? = null) {
        Log.e(TAG, message, e)
        pause()
        player?.release()
        player = null
        hasFailed = true
    }

    private companion object {
        const val TAG = "RecordingPlayer"
    }
}
