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
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.audio.Resampler
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.MicrophoneUser
import me.kavishdevar.librepods.shizuku.IPrivilegedService
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.tools.Intercom
import me.kavishdevar.librepods.utils.isInCall
import kotlin.time.Duration.Companion.seconds

private const val TAG = "VirtualMicrophone"

/**
 * Lets other apps record from AirPods in high quality while media keeps playing in high quality too. Without this,
 * Android has to switch to the hands-free profile, which degrades both.
 *
 * Calls are left alone, since Android always uses the hands-free profile for these.
 */
class VirtualMicrophoneController(
    context: Context,
    private val scope: CoroutineScope
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private val decodedAudio = Channel<ByteArray>(capacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile
    private var streamingDevice: AppleDevice? = null

    fun isStreaming(device: AppleDevice) = streamingDevice === device

    fun onAudio(pcm: ByteArray) {
        decodedAudio.trySend(pcm)
    }

    fun observe(device: AppleDevice) {
        scope.keepRunning {
            combine(device.aacpReady, device.settings) { ready, settings -> ready && settings.virtualMicrophoneEnabled }
                .distinctUntilChanged()
                .collectLatest { enabled ->
                    if (!enabled) return@collectLatest
                    // stay bound, starting the service takes long enough to miss the start of a recording
                    ShizukuManager.service.collectLatest { service ->
                        if (service != null) streamWhileRecording(device, service)
                    }
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun streamWhileRecording(device: AppleDevice, service: IPrivilegedService) {
        val isWorn = device.state.map { state ->
            state.componentState.any { it.status == ComponentStatus.IN_EAR }
        }

        combine(isRecording(), audioManager.isInCall, isWorn) { recording, inCall, worn -> recording && !inCall && worn }
            .distinctUntilChanged()
            .transformLatest { shouldStream ->
                // apps often stop recording only to start again right away
                if (!shouldStream) delay(1.seconds)
                emit(shouldStream)
            }
            .distinctUntilChanged()
            .collectLatest { shouldStream ->
                if (shouldStream) stream(device, service)
            }
    }

    private suspend fun stream(device: AppleDevice, service: IPrivilegedService) {
        val resampler = Resampler()
        var injecting = false

        Log.i(TAG, "an app is recording, streaming from ${device.macAddress.toRedactedString()}")
        while (decodedAudio.tryReceive().isSuccess) { /* drop what is left from the last time */ }
        streamingDevice = device
        device.requestMicrophoneStream(MicrophoneUser.OTHER_APPS)
        try {
            while (true) {
                val pcm = withTimeoutOrNull(NO_AUDIO_TIMEOUT) { decodedAudio.receive() }
                if (pcm == null) {
                    // only replace the phone's microphone while there is something to replace it with
                    if (injecting) service.stopMicrophone()
                    injecting = false
                    device.requestMicrophoneStream(MicrophoneUser.OTHER_APPS)
                    continue
                }
                if (!injecting) {
                    if (!service.startMicrophone()) {
                        Log.e(TAG, "couldn't replace the microphone")
                        return
                    }
                    injecting = true
                }
                service.writeMicrophone(resampler.process(pcm))
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "the privileged service died", e)
        } finally {
            Log.i(TAG, "stopped streaming")
            streamingDevice = null
            device.endMicrophoneStream(MicrophoneUser.OTHER_APPS)
            try {
                if (injecting) service.stopMicrophone()
            } catch (e: RemoteException) {
                Log.d(TAG, "nothing to stop, the privileged service is dead", e)
            }
        }
    }

    private fun isRecording(): Flow<Boolean> = callbackFlow {
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                trySend(configs.any { it.clientAudioSessionId != Intercom.recordingSession })
            }
        }
        audioManager.registerAudioRecordingCallback(callback, handler)
        trySend(audioManager.activeRecordingConfigurations.any { it.clientAudioSessionId != Intercom.recordingSession })
        awaitClose { audioManager.unregisterAudioRecordingCallback(callback) }
    }.distinctUntilChanged()

    private companion object {
        val NO_AUDIO_TIMEOUT = 2.seconds
    }
}
