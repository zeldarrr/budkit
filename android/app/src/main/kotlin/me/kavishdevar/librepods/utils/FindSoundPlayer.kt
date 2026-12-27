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

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Plays a chirp through the buds to help find them. This is regular Bluetooth audio, so it needs the buds to be
 * connected and out of the case, and unlike Find My it can't make the case itself ring.
 */
object FindSoundPlayer {
    private const val TAG = "FindSoundPlayer"

    private const val SAMPLE_RATE = 44100
    private val RAMP_DURATION = 5.seconds
    private val MAX_DURATION = 60.seconds
    private val CONNECT_TIMEOUT = 10.seconds

    private val scope = CoroutineScope(Dispatchers.IO)
    private var job: Job? = null

    private val _playing = MutableStateFlow<MacAddress?>(null)
    val playing = _playing.asStateFlow()

    // the sound gets loud, never play it unless we know that nobody is wearing them
    fun canPlay(state: AppleState): Boolean =
        state.componentState.any { it.status == ComponentStatus.OUT_OF_EAR } &&
            state.componentState.none { it.status == ComponentStatus.IN_EAR }

    @Synchronized
    fun play(context: Context, device: AppleDevice) {
        if (job?.isActive == true || !canPlay(device.state.value)) return
        val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)

        _playing.value = device.macAddress
        job = scope.launch {
            try {
                coroutineScope {
                    val playback = launch { playThroughBuds(audioManager, device) }
                    val guard = launch {
                        device.state.first { !canPlay(it) }
                        Log.i(TAG, "a bud was put in or stored away, stopping")
                        playback.cancel()
                    }
                    val connectionGuard = launch {
                        device.connectionState.filter { it != ConnectionState.CONNECTED }.first()
                        playback.cancel()
                    }
                    playback.join()
                    guard.cancel()
                    connectionGuard.cancel()
                }
            } finally {
                _playing.value = null
            }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
    }

    private suspend fun playThroughBuds(audioManager: AudioManager, device: AppleDevice) {
        var output = audioManager.findOutput(device.macAddress)
        if (output == null) {
            // audio is disconnected when the buds aren't worn, depending on the settings
            device.enableAudio()
            device.connectA2dp()
            output = withTimeoutOrNull(CONNECT_TIMEOUT) {
                var found = audioManager.findOutput(device.macAddress)
                while (found == null) {
                    delay(250.milliseconds)
                    found = audioManager.findOutput(device.macAddress)
                }
                found
            }
        }
        if (output == null) {
            Log.w(TAG, "buds aren't available as an audio output")
            return
        }

        val chirp = createChirp()
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(chirp.size * Short.SIZE_BYTES)
            .build()

        try {
            track.write(chirp, 0, chirp.size)
            track.setLoopPoints(0, chirp.size, -1)
            track.setPreferredDevice(output)
            track.setVolume(0f)
            track.play()

            withTimeoutOrNull(MAX_DURATION) {
                val step = 100.milliseconds
                var elapsed = 0.milliseconds
                while (isActive) {
                    // don't blast the phone speaker if the buds go away
                    val routed = track.routedDevice
                    if (routed != null && routed.address != device.macAddress.value) break

                    track.setVolume((elapsed / RAMP_DURATION).toFloat().coerceIn(0f, 1f))
                    delay(step)
                    elapsed += step
                }
            }
        } finally {
            track.release()
        }
    }

    private fun AudioManager.findOutput(macAddress: MacAddress): AudioDeviceInfo? =
        getDevices(AudioManager.GET_DEVICES_OUTPUTS).find {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && it.address == macAddress.value
        }

    // two short rising beeps followed by silence, looped
    private fun createChirp(): ShortArray {
        val samples = ShortArray(SAMPLE_RATE)
        val beepLength = SAMPLE_RATE / 5
        val fadeLength = SAMPLE_RATE / 100

        for ((start, frequency) in listOf(0 to 2000.0, SAMPLE_RATE / 4 to 2800.0)) {
            for (i in 0 until beepLength) {
                val envelope = minOf(1.0, i / fadeLength.toDouble(), (beepLength - i) / fadeLength.toDouble())
                val value = sin(2 * PI * frequency * i / SAMPLE_RATE) * envelope
                samples[start + i] = (value * Short.MAX_VALUE * 0.8).toInt().toShort()
            }
        }
        return samples
    }
}
