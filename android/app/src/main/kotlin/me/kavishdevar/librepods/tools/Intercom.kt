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

package me.kavishdevar.librepods.tools

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Process
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.appfunctions.AppPage
import me.kavishdevar.librepods.audio.ListeningEnhancer
import me.kavishdevar.librepods.audio.Resampler
import me.kavishdevar.librepods.audio.TalkProcessor
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AppleDevice
import kotlin.time.Duration.Companion.seconds
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.MicrophoneUser

private const val TAG = "Intercom"

/**
 * Turns the phone into something to hear and to talk to another room with, from the AirPods. Only one way at a time,
 * otherwise the phone would hear itself. Nothing is recorded.
 */
class Intercom(private val device: AppleDevice, direction: Direction) : Tool {
    enum class Direction {
        /** The AirPods play what the phone hears. */
        LISTEN,

        /** The phone plays what the AirPods hear. */
        TALK
    }

    enum class State {
        ACTIVE,
        NO_HEADPHONES,
        NO_MICROPHONE,

        /** The microphone of AirPods only works while they are worn. */
        NOT_WORN,

        /** The AirPods hear the phone, see [TalkProcessor]. */
        TOO_CLOSE
    }

    override val title = R.string.intercom
    override val serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
    override val page = AppPage.INTERCOM
    override val macAddress: MacAddress get() = device.macAddress

    private val _state = MutableStateFlow(State.ACTIVE)
    val state = _state.asStateFlow()

    private val _direction = MutableStateFlow(direction)
    val direction = _direction.asStateFlow()

    private val _level = MutableStateFlow(0f)

    /** How loud it is, between 0 and 1. */
    val level = _level.asStateFlow()

    // the phone is in another room, this can't be done with its screen
    override val stemPresses = setOf(StemPressType.SINGLE_PRESS)

    override suspend fun onStemPress(type: StemPressType) = setDirection(
        if (direction.value == Direction.LISTEN) Direction.TALK else Direction.LISTEN
    )

    fun setDirection(direction: Direction) {
        _direction.value = direction
    }

    override suspend fun run(context: Context, describe: (String) -> Unit) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val headphones = findHeadphones(audioManager) ?: waitForHeadphones(audioManager) ?: return

        var isAllowed = true
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            // a call, or the user started some music
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) isAllowed = false }
            .build()
        audioManager.requestAudioFocus(focus)

        try {
            var isFirst = true
            while (true) {
                val current = direction.value
                var hasChanged = false
                _state.value = State.ACTIVE
                describe(context.getString(if (current == Direction.LISTEN) R.string.intercom_listening else R.string.intercom_talking))
                Log.i(TAG, "direction: $current")
                coroutineScope {
                    val relay = launch(Dispatchers.IO) {
                        when (current) {
                            Direction.LISTEN -> listen(audioManager, headphones, playsCue = !isFirst) { isAllowed }
                            Direction.TALK -> talk(audioManager, headphones) { isAllowed }
                        }
                    }
                    val change = launch {
                        direction.first { it != current }
                        hasChanged = true
                        relay.cancel()
                    }
                    relay.join()
                    change.cancel()
                }
                _level.value = 0f
                isFirst = false
                if (!hasChanged) break
            }
        } finally {
            audioManager.abandonAudioFocusRequest(focus)
        }
        if (_state.value != State.ACTIVE) delay(ERROR_TIME)
    }

    private fun findHeadphones(audioManager: AudioManager): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in HEADPHONES }
            .let { outputs -> outputs.find { it.address.equals(device.macAddress.value, ignoreCase = true) } ?: outputs.firstOrNull() }

    /** They are often disconnected while nobody wears them. */
    private suspend fun waitForHeadphones(audioManager: AudioManager): AudioDeviceInfo? = withTimeoutOrNull(60.seconds) {
        var headphones: AudioDeviceInfo? = null
        while (headphones == null) {
            _state.value =
                if (device.state.value.componentState.any { it.status == ComponentStatus.IN_EAR }) State.NO_HEADPHONES else State.NOT_WORN
            delay(0.5.seconds)
            headphones = findHeadphones(audioManager)
        }
        headphones
    }

    @SuppressLint("MissingPermission") // the page asks for it, and it's caught otherwise
    private suspend fun listen(
        audioManager: AudioManager,
        output: AudioDeviceInfo,
        playsCue: Boolean,
        isAllowed: () -> Boolean
    ) = coroutineScope {
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val record = try {
            AudioRecord.Builder()
                // The closest to what the microphone really hears. A noise suppressor only leaves close voices.
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minimum, BLOCK * 4 * 8))
                .build()
        } catch (e: Exception) { // it depends on the version of Android
            Log.w(TAG, "couldn't use the microphone", e)
            _state.value = State.NO_MICROPHONE
            return@coroutineScope
        }

        val track = track(BLOCK * 4 * 4)
        var boost: Job? = null
        try {
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).find { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                ?.let { record.preferredDevice = it }
            track.preferredDevice = output

            val enhancer = ListeningEnhancer(SAMPLE_RATE)
            boost = launch { device.settings.map { it.intercomBoost }.collect { enhancer.boost = it } }

            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            recordingSession = record.audioSessionId
            record.startRecording()
            track.play()
            Log.i(TAG, "listening")

            val samples = FloatArray(BLOCK)
            if (playsCue) cue(goesUp = false).let { track.write(it, 0, it.size, AudioTrack.WRITE_BLOCKING) }
            var blocks = 0
            while (currentCoroutineContext().isActive && isAllowed()) {
                val count = record.read(samples, 0, BLOCK, AudioRecord.READ_BLOCKING)
                if (count < 0) {
                    _state.value = State.NO_MICROPHONE
                    break
                }
                val peak = enhancer.process(samples, count)

                // the speaker of the phone next to its own microphone would howl
                if (blocks++ % 10 == 0) {
                    _level.value = maxOf(peak / ListeningEnhancer.CEILING, _level.value * 0.7f)
                    val routed = track.routedDevice
                    if (routed != null && routed.type !in HEADPHONES) {
                        Log.i(TAG, "the headphones are gone")
                        _state.value = State.NO_HEADPHONES
                        break
                    }
                }
                if (track.write(samples, 0, count, AudioTrack.WRITE_BLOCKING) < 0) {
                    _state.value = State.NO_HEADPHONES
                    break
                }
            }
        } finally {
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
            recordingSession = null
            _level.value = 0f
            record.release()
            track.release()
            boost?.cancel()
        }
    }

    private val airPodsAudio = Channel<ByteArray>(capacity = 40, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @Volatile
    private var isTalking = false

    fun wantsAudio(device: AppleDevice) = isTalking && device === this.device

    /** @param pcm what the AirPods hear, see [Resampler] */
    fun onAudio(pcm: ByteArray) {
        airPodsAudio.trySend(pcm)
    }

    private suspend fun talk(audioManager: AudioManager, headphones: AudioDeviceInfo, isAllowed: () -> Boolean) = coroutineScope {
        val speaker = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val track = track(BLOCK * 4 * 20)
        track.preferredDevice = speaker
        // no later than needed, it's hard to talk with a long delay
        track.startThresholdInFrames = SAMPLE_RATE / 10

        val resampler = Resampler()
        val processor = TalkProcessor(SAMPLE_RATE)
        // Bluetooth isn't regular, what's in there hides that
        val margin = FloatArray(SAMPLE_RATE * 8 / 100)
        var underruns = -1
        var hasStarted = false
        var blocks = 0
        var misrouted = 0

        try {
            while (airPodsAudio.tryReceive().isSuccess) { /* drop what is left from the last time */ }
            isTalking = true
            device.requestMicrophoneStream(MicrophoneUser.INTERCOM)
            track.play()

            while (currentCoroutineContext().isActive && isAllowed()) {
                val pcm = withTimeoutOrNull(NO_AUDIO_TIMEOUT) { airPodsAudio.receive() }
                if (pcm == null) {
                    _level.value = 0f
                    if (device.connectionState.value != ConnectionState.CONNECTED) {
                        _state.value = State.NO_HEADPHONES
                        break
                    }
                    _state.value = State.NOT_WORN
                    device.requestMicrophoneStream(MicrophoneUser.INTERCOM)
                    continue
                }
                if (!hasStarted) {
                    hasStarted = true
                    Log.i(TAG, "the AirPods can be heard on the phone")
                    launch { playCue(headphones) }
                }

                val shorts = ByteBuffer.wrap(resampler.process(pcm)).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val samples = FloatArray(shorts.remaining()) { shorts[it] / 32768f }
                val peak = processor.process(samples, samples.size)
                _state.value = if (processor.isLooping) State.TOO_CLOSE else State.ACTIVE

                if (track.underrunCount != underruns) {
                    underruns = track.underrunCount
                    track.write(margin, 0, margin.size, AudioTrack.WRITE_BLOCKING)
                }
                if (track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING) < 0) break

                if (blocks++ % 10 == 0) {
                    _level.value = maxOf(peak / TalkProcessor.CEILING, _level.value * 0.7f)
                    // Hearing one's own voice late makes it hard to talk. The phone needs a moment to switch to its speaker.
                    misrouted = if (track.routedDevice?.type in HEADPHONES) misrouted + 1 else 0
                    if (misrouted > MAX_MISROUTED) {
                        Log.w(TAG, "the speaker of the phone can't be used")
                        _state.value = State.NO_HEADPHONES
                        break
                    }
                }
            }
        } finally {
            isTalking = false
            device.endMicrophoneStream(MicrophoneUser.INTERCOM)
            track.release()
        }
    }

    private suspend fun playCue(headphones: AudioDeviceInfo) {
        val sound = cue(goesUp = true)
        val track = track(sound.size * 4)
        try {
            track.preferredDevice = headphones
            track.play()
            track.write(sound, 0, sound.size, AudioTrack.WRITE_BLOCKING)
            delay(2.seconds)
        } finally {
            track.release()
        }
    }

    private fun track(size: Int) = AudioTrack.Builder()
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        )
        .setAudioAttributes(attributes)
        .setBufferSizeInBytes(size)
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .build()

    companion object {
        private val NO_AUDIO_TIMEOUT = 2.seconds
        private const val MAX_MISROUTED = 20

        private val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER)
            .build()

        /**
         * Two quiet notes, to know without looking at the phone whether one can be heard there: they go up when that starts,
         * and down when it ends. The silence before them is for Bluetooth, which cuts off the start.
         */
        internal fun cue(goesUp: Boolean): FloatArray {
            val silence = SAMPLE_RATE * 3 / 10
            val note = SAMPLE_RATE * 11 / 100
            val pitches = if (goesUp) listOf(587f, 880f) else listOf(880f, 587f)
            return FloatArray(silence + 2 * note) { index ->
                val at = index - silence
                if (at < 0) 0f
                else {
                    val inNote = at % note
                    val shape = sin(PI.toFloat() * inNote / note)
                    0.1f * shape * shape * sin(2 * PI.toFloat() * pitches[at / note] * inNote / SAMPLE_RATE)
                }
            }
        }

        private const val SAMPLE_RATE = 48_000
        private const val BLOCK = 480
        private val ERROR_TIME = 15.seconds
        private val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID
        )

        /** The one that is running, if any. */
        val current = ToolService.current.map { it as? Intercom }

        /** While it runs. The microphone of the AirPods must not replace the one of the phone for it. */
        @Volatile
        var recordingSession: Int? = null
            private set
    }
}
