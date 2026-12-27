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

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.core.data.SpatialProfile
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.utils.HeadPoseTracker
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds

/** Plays the [DemoSounds] around the listener. The spatial audio for everything leaves the sounds of this app alone. */
object SpatialPlayer {
    private const val SAMPLE_RATE = DemoSounds.SAMPLE_RATE

    /** Same as in the spatial audio for everything, so that the head is followed as well. */
    private const val BLOCK_FRAMES = 240
    private const val BUFFER_FRAMES = 4 * BLOCK_FRAMES

    /** What is written is heard after this, mostly because of Bluetooth. */
    private val LATENCY = 300.milliseconds

    /** Plays noise that comes from [azimuth], in degrees to the right, wherever the head is. Returns once it was heard. */
    suspend fun playBursts(azimuth: Float) = withContext(Dispatchers.IO) {
        val angle = azimuth * PI.toFloat() / 180
        val samples = DemoSounds.bursts
        val rendered = ShortArray(samples.size)
        // the same as a sound in front of a head that is turned to the other side
        BinauralRenderer(SAMPLE_RATE)
            .process(samples, rendered, samples.size / 2, floatArrayOf(0f, 0f, sin(angle / 2), cos(angle / 2)))

        val track = createTrack()
        try {
            track.play()
            write(track, rendered)
            delay(LATENCY)
        } finally {
            track.release()
        }
    }

    /**
     * Plays the same music with each one of [profiles], until it's cancelled. Only the [selected] one is heard, at once.
     * They're equally loud, because what's louder always seems better.
     */
    suspend fun compare(profiles: List<SpatialProfile>, selected: () -> Int): Nothing = coroutineScope {
        val head = HeadInRoom()
        launch(Dispatchers.Default) { follow(head) }
        withContext(Dispatchers.IO) {
            val gains = gainsFor(profiles)
            val renderers = profiles.map { BinauralRenderer(SAMPLE_RATE, it) }
            val outputs = List(profiles.size) { ShortArray(BLOCK_FRAMES * 2) }
            val mix = ShortArray(BLOCK_FRAMES * 2)
            val amounts = FloatArray(profiles.size)
            val music = DemoSounds.loop

            val track = createTrack()
            try {
                track.play()
                var position = 0
                while (isActive) {
                    val orientation = head.advance(BLOCK_FRAMES.toFloat() / SAMPLE_RATE)
                    renderers.forEachIndexed { index, renderer ->
                        music.copyInto(outputs[index], 0, position, position + BLOCK_FRAMES * 2)
                        renderer.process(outputs[index], outputs[index], BLOCK_FRAMES, orientation)
                    }
                    position = (position + BLOCK_FRAMES * 2) % music.size

                    // from one to the other in 15 ms, without a click
                    val current = selected()
                    val starts = amounts.copyOf()
                    for (index in amounts.indices) {
                        amounts[index] = if (index == current) minOf(1f, amounts[index] + 0.34f) else maxOf(0f, amounts[index] - 0.34f)
                    }
                    for (i in mix.indices) {
                        val progress = i.toFloat() / mix.size
                        var sum = 0f
                        for (index in amounts.indices) {
                            sum += outputs[index][i] * gains[index] * (starts[index] + (amounts[index] - starts[index]) * progress)
                        }
                        mix[i] = sum.toInt().coerceIn(-32768, 32767).toShort()
                    }
                    if (track.write(mix, 0, mix.size) < 0) break
                }
            } finally {
                track.release()
            }
        }
        // the output was disconnected, the page will notice
        awaitCancellation()
    }

    private suspend fun follow(head: HeadInRoom) {
        val tracker = HeadPoseTracker()
        var lastCount = 0
        HeadTracking.motionReport.filterNotNull().collect { report ->
            val pose = tracker.update(report) ?: return@collect
            head.onPose(pose.copyOfRange(0, 3), pose.copyOfRange(3, 6), isDiscontinuity = tracker.discontinuityCount != lastCount)
            lastCount = tracker.discontinuityCount
        }
    }

    /** To make each one as loud as the quietest one, when facing the front. */
    private fun gainsFor(profiles: List<SpatialProfile>): List<Float> {
        val forward = floatArrayOf(0f, 0f, 0f, 1f)
        val levels = profiles.map { profile ->
            val output = ShortArray(DemoSounds.loop.size)
            BinauralRenderer(SAMPLE_RATE, profile).process(DemoSounds.loop, output, output.size / 2, forward)
            sqrt(output.sumOf { it.toDouble() * it } / output.size).toFloat()
        }
        return levels.map { levels.min() / it }
    }

    private suspend fun write(track: AudioTrack, samples: ShortArray) = coroutineScope {
        for (start in samples.indices step BLOCK_FRAMES * 2) {
            if (!isActive) return@coroutineScope
            track.write(samples, start, minOf(BLOCK_FRAMES * 2, samples.size - start))
        }
        track.stop() // plays what is left
    }

    private fun createTrack(): AudioTrack = AudioTrack.Builder()
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER)
                .setIsContentSpatialized(true)
                .build()
        )
        .setBufferSizeInBytes(BUFFER_FRAMES * 4)
        .build()
}
