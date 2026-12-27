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
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaRecorder
import android.util.Log
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private const val TAG = "MicrophoneInjector"

/**
 * Replaces what other apps record from the microphone with [write]. Needs MODIFY_AUDIO_ROUTING.
 *
 * Based on the microphone injection of scrcpy (https://github.com/Genymobile/scrcpy/pull/7268), Apache License 2.0,
 * Copyright (C) 2018 Genymobile, Copyright (C) 2018-2026 Romain Vimont.
 */
@SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
class MicrophoneInjector(private val onError: () -> Unit) : AutoCloseable {
    private val pending = ArrayBlockingQueue<ByteArray>(MAX_PENDING_CHUNKS)

    private val policy: LoopbackPolicy
    private val track: AudioTrack

    @Volatile
    private var closed = false

    private val writer: Thread

    init {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val setCapturePreset = AudioAttributes.Builder::class.java.getMethod("setCapturePreset", Int::class.java)
        policy = LoopbackPolicy(format, "MIX_ROLE_INJECTOR") {
            MICROPHONE_SOURCES.forEach { source ->
                val attributes = AudioAttributes.Builder().apply { setCapturePreset.invoke(this, source) }.build()
                match("RULE_MATCH_ATTRIBUTE_CAPTURE_PRESET", attributes)
            }
        }

        track = try {
            policy.createTrack().apply { play() }
        } catch (e: Exception) {
            policy.close()
            throw e
        }

        writer = thread(name = "microphone-injector") { writeLoop() }
        Log.i(TAG, "started")
    }

    fun write(pcm: ByteArray) {
        // drop the oldest audio when late, to keep the latency low
        while (!pending.offer(pcm)) pending.poll()
    }

    override fun close() {
        closed = true
        writer.join()
        track.release()
        policy.close()
        Log.i(TAG, "stopped")
    }

    private fun writeLoop() {
        while (!closed) {
            // apps get the phone's microphone back if nothing is written for about 500 ms
            val pcm = pending.poll(KEEP_ALIVE_MS, TimeUnit.MILLISECONDS) ?: SILENCE
            // the system may recreate the track with its default buffer size
            track.setBufferSizeInFrames(BUFFER_MS * SAMPLE_RATE / 1000)
            val written = track.write(pcm, 0, pcm.size)
            if (written < 0) {
                Log.e(TAG, "couldn't write audio: $written")
                onError()
                return
            }
        }
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val BUFFER_MS = 60
        const val KEEP_ALIVE_MS = 100L

        // 7.5 ms each
        const val MAX_PENDING_CHUNKS = 16

        val SILENCE = ByteArray(10 * SAMPLE_RATE / 1000 * Short.SIZE_BYTES)

        val MICROPHONE_SOURCES = listOf(
            MediaRecorder.AudioSource.DEFAULT,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.CAMCORDER,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.UNPROCESSED,
            MediaRecorder.AudioSource.VOICE_PERFORMANCE
        )
    }
}
