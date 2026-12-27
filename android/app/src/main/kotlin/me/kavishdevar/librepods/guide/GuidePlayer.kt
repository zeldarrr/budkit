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

package me.kavishdevar.librepods.guide

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.audio.BinauralRenderer
import me.kavishdevar.librepods.core.data.SpatialProfile
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds

private const val TAG = "GuidePlayer"

/** Says things and plays the beacon from the direction they are about. */
class GuidePlayer(private val context: Context, private val profile: SpatialProfile) {
    @Volatile
    var beacon = Beacon.SILENT

    /** Where the beacon is compared to the head, in degrees to the right. */
    @Volatile
    var direction = 0f

    /** Whether the user faces the right direction. */
    @Volatile
    var isAligned = false

    private val _isAudible = MutableStateFlow<Boolean?>(null)

    /** Nothing is ever played by the speaker of the phone, in the street everyone would hear it. null until it's known. */
    val isAudible = _isAudible.asStateFlow()

    private class Clip(val samples: FloatArray, val direction: Float)

    private val clips = ConcurrentLinkedQueue<Clip>()
    private val texts = Channel<Pair<String, Float>>(capacity = 4)

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER)
        .build()

    /** @param direction where it's heard from, in degrees to the right of the head */
    fun say(text: String, direction: Float = 0f) {
        Log.d(TAG, "saying something at ${direction.toInt()}°")
        texts.trySend(text to direction)
    }

    /** From [direction], even if it changes. */
    fun playTurn() {
        repeat(2) { clips += Clip(GuideSounds.turn, Float.NaN) }
    }

    fun playAligned() {
        clips += Clip(GuideSounds.aligned, Float.NaN)
    }

    fun playArrived() {
        clips += Clip(GuideSounds.arrived, 0f)
    }

    suspend fun run() = coroutineScope {
        launch(Dispatchers.IO) { speak() }
        launch(Dispatchers.IO) { play() }
    }

    private suspend fun speak() {
        val isReady = CompletableDeferred<Boolean>()
        val engine = TextToSpeech(context) { status -> isReady.complete(status == TextToSpeech.SUCCESS) }
        val directory = File(context.cacheDir, "guide").apply { mkdirs() }
        try {
            if (withTimeoutOrNull(10.seconds) { isReady.await() } != true) {
                Log.w(TAG, "there's no speech engine")
                return
            }
            val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
            if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) Log.w(TAG, "the engine doesn't speak $locale")

            var finished = CompletableDeferred<Boolean>()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    finished.complete(true)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    finished.complete(false)
                }
            })

            for ((text, direction) in texts) {
                // most of it is said many times
                val file = File(directory, "${locale.toLanguageTag()}-${text.hashCode().toUInt()}.wav")
                if (!file.exists()) {
                    finished = CompletableDeferred()
                    val temporary = File(directory, "new.wav")
                    engine.synthesizeToFile(text, Bundle(), temporary, "guide")
                    if (withTimeoutOrNull(8.seconds) { finished.await() } != true || !temporary.renameTo(file)) {
                        Log.w(TAG, "couldn't say it")
                        continue
                    }
                }
                try {
                    clips += Clip(GuideSounds.readWav(file), direction)
                } catch (e: IOException) {
                    Log.w(TAG, "couldn't read the speech", e)
                    file.delete()
                }
            }
        } finally {
            engine.shutdown()
            // the names of the streets tell where the user was
            directory.deleteRecursively()
        }
    }

    private suspend fun play() = withContext(Dispatchers.IO) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        // the music only gets quieter
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
        val track = AudioTrack.Builder()
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(GuideSounds.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setAudioAttributes(attributes)
            .setBufferSizeInBytes(BLOCK * 4 * 8)
            .build()

        val renderer = BinauralRenderer(GuideSounds.SAMPLE_RATE, profile.copy(room = profile.room * GuideSounds.ROOM))
        val input = ShortArray(BLOCK * 2)
        val output = ShortArray(BLOCK * 2)
        val orientation = floatArrayOf(0f, 0f, 0f, 1f)

        var clip: Clip? = null
        var at = 0
        var isSpeech = false
        var heard = 0f
        var silence = 0f // since the last sound, in seconds
        var blocks = 0
        try {
            track.play()
            // Never stops: with Bluetooth, the start of what comes after a silence is often cut off. It also keeps the phone
            // awake while its screen is off.
            while (currentCoroutineContext().isActive) {
                if (blocks++ % 10 == 0) track.routedDevice?.let { _isAudible.value = it.type !in SPEAKERS }
                if (isAudible.value != true) {
                    // what was about to be said would be wrong later
                    if (isAudible.value == false) clips.clear()
                    clip = null
                } else if (clip == null) {
                    val speech = clips.poll()
                    if (speech != null) {
                        clip = speech
                        isSpeech = true
                        audioManager.requestAudioFocus(focus)
                    } else {
                        val interval = when (beacon) {
                            Beacon.SILENT -> Float.MAX_VALUE
                            Beacon.OFTEN -> 1.1f
                            Beacon.RARE -> 9f
                        }
                        if (silence >= interval) clip = Clip(if (isAligned) GuideSounds.aligned else GuideSounds.turn, Float.NaN)
                        else if (isSpeech && silence > 0.4f) {
                            isSpeech = false
                            audioManager.abandonAudioFocusRequest(focus)
                        }
                    }
                    at = 0
                    if (clip != null) heard = if (clip.direction.isNaN()) direction else clip.direction
                }

                input.fill(0)
                val current = clip
                if (current == null) silence += BLOCK.toFloat() / GuideSounds.SAMPLE_RATE
                else {
                    silence = 0f
                    // the beacon stays where it is while the head turns
                    if (current.direction.isNaN()) heard += turnBetween(heard, direction) * 0.2f
                    val count = minOf(BLOCK, current.samples.size - at)
                    for (i in 0 until count) {
                        val sample = (current.samples[at + i] * 32767 * 0.8f).toInt().toShort()
                        input[2 * i] = sample
                        input[2 * i + 1] = sample
                    }
                    at += count
                    if (at >= current.samples.size) clip = null
                }

                // the same as a sound in front of a head that is turned to the other side
                val half = heard * PI.toFloat() / 360
                orientation[2] = sin(half)
                orientation[3] = cos(half)
                renderer.process(input, output, BLOCK, orientation)
                if (track.write(output, 0, output.size) < 0) break
            }
        } finally {
            track.release()
            audioManager.abandonAudioFocusRequest(focus)
        }
    }

    private companion object {
        const val BLOCK = 480
        val SPEAKERS = setOf(
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        )
    }
}
