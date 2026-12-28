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

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import me.kavishdevar.librepods.audio.BinauralRenderer
import me.kavishdevar.librepods.audio.EqProcessor
import me.kavishdevar.librepods.audio.HeadInRoom
import me.kavishdevar.librepods.audio.SoundLevels
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.abs
import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.data.SpatialProfile

private const val TAG = "MediaSpatializer"

/**
 * Makes the media played by other apps sound like it comes from speakers in a room, whatever its format. Android's own
 * spatial audio only does this with surround sound on many phones, and faces the listener again whenever the phone
 * moves.
 *
 * @param isSpatialized false to only apply the equalizer
 */
class MediaSpatializer(
    private val macAddress: String,
    appUid: Int,
    @Volatile var profile: SpatialProfile,
    private val isSpatialized: Boolean,
    private val onError: () -> Unit
) : AutoCloseable {
    private val policy: LoopbackPolicy
    private val record: AudioRecord
    private val track: AudioTrack
    private val head = HeadInRoom()
    private var lastDiscontinuityCount = 0

    @Volatile
    private var closed = false

    /** False when playing on the phone's speaker, for example. This only makes sense with the sound in both ears. */
    @Volatile
    private var isRoutedToDevice = true

    @Volatile
    var equalizer: List<EqBand> = emptyList()

    private val levels = SoundLevels()

    @Volatile
    private var latency: Float? = null

    private val startedAt = System.nanoTime()
    private val timestamp = AudioTimestamp()
    private var writtenFrames = 0L

    private val speakerGuard = SpeakerGuard(pause = { thread(name = "pause-media") { PlayingMedia.pause() } })

    private val alarm = PlaybackAlarm(appUid)

    private val renderer: Thread

    init {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()

        policy = LoopbackPolicy(format, "MIX_ROLE_PLAYERS") {
            listOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN).forEach {
                match("RULE_MATCH_ATTRIBUTE_USAGE", AudioAttributes.Builder().setUsage(it).build())
            }
            // what is played below must not come back here
            exclude("RULE_MATCH_UID", Process.myUid())
            // the sound to find a lost bud has to stay in that bud
            exclude("RULE_MATCH_UID", appUid)
            // Android asks where media goes as this one, to know if its own spatial audio is available there. With the answer
            // being this record, apps would never play in 5.1
            exclude("RULE_MATCH_UID", Process.ROOT_UID)
        }

        try {
            record = policy.createRecord()
            track = AudioTrack.Builder()
                .setAudioFormat(format)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setSpatializationBehavior(AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER)
                        .setIsContentSpatialized(true)
                        .build()
                )
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setBufferSizeInBytes(BUFFER_MS * SAMPLE_RATE / 1000 * FRAME_SIZE)
                .build()
            check(record.state == AudioRecord.STATE_INITIALIZED) { "couldn't record" }
            check(track.state == AudioTrack.STATE_INITIALIZED) { "couldn't play" }
        } catch (e: Throwable) {
            policy.close()
            alarm.close()
            throw e
        }

        track.addOnRoutingChangedListener({ routing ->
            val device = (routing as AudioTrack).routedDevice ?: return@addOnRoutingChangedListener
            isRoutedToDevice = device.address.equals(macAddress, ignoreCase = true)
            speakerGuard.onRoute(
                isHeadphones = device.type in HEADPHONES,
                isSpeaker = device.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                now = now()
            )
            Log.i(TAG, "playing on a device of type ${device.type}, spatialized: $isRoutedToDevice")
        }, Handler(Looper.getMainLooper()))

        renderer = thread(name = "media-spatializer") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            renderLoop()
        }
        Log.i(TAG, "started")
    }

    /** @param pose same as [IPrivilegedService.sendHeadPose] */
    fun onHeadPose(pose: IntArray, discontinuityCount: Int) {
        val rotation = FloatArray(3) { pose[it] * PI.toFloat() / 32767 }
        val velocity = FloatArray(3) { pose[it + 3] * 32f / 32767 }
        head.onPose(rotation, velocity, isDiscontinuity = discontinuityCount != lastDiscontinuityCount)
        lastDiscontinuityCount = discontinuityCount
    }

    /** See [SoundLevels.read]. */
    fun readLevels(): FloatArray = levels.read(System.nanoTime(), latency ?: HeadInRoom.DEFAULT_LATENCY)

    override fun close() {
        speakerGuard.onClose()
        closed = true
        alarm.close()
        renderer.join()
        policy.close()
        record.release()
        track.release()
        Log.i(TAG, "stopped")
    }

    private fun renderLoop() {
        var currentProfile = profile
        var binaural = BinauralRenderer(SAMPLE_RATE, currentProfile)
        var currentEqualizer = emptyList<EqBand>()
        val equalizerProcessor = EqProcessor()
        val samples = ShortArray(READ_FRAMES * 2)
        val silence = ShortArray(READ_FRAMES * 2)
        var silentFrames = 0L
        var underruns = 0
        var framesUntilMeasure = 0

        track.setBufferSizeInFrames(MIN_BUFFER_FRAMES)
        track.setStartThresholdInFrames(MIN_BUFFER_FRAMES)
        // What is captured comes in batches of 21 ms. Start with silence, to have something to play while waiting for them.
        repeat(MIN_BUFFER_FRAMES / READ_FRAMES) { if (!write(silence, READ_FRAMES)) return }

        record.startRecording()
        while (!closed) {
            val read = record.read(samples, 0, samples.size)
            if (read <= 0) {
                Log.e(TAG, "couldn't read audio: $read")
                onError()
                return
            }

            val frames = read / 2
            val isSilent = isSilent(samples, read)
            silentFrames = if (isSilent) silentFrames + frames else 0
            // let the output sleep when nothing is playing, once the reverberation is over
            if (silentFrames > SAMPLE_RATE) {
                head.advance(frames.toFloat() / SAMPLE_RATE)
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    speakerGuard.onStop()
                }
                // only once per second, it has to ask Android
                if (silentFrames > SLEEP_AFTER_FRAMES && silentFrames % SAMPLE_RATE < frames && !alarm.isRinging) {
                    // Android keeps the phone awake for as long as something records, and the sound still comes here without it
                    record.stop()
                    alarm.await()
                    if (closed) return
                    silentFrames = SAMPLE_RATE.toLong()
                    head.restart()
                    record.startRecording()
                }
                continue
            }

            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
                speakerGuard.onPlay(now())
                if (!write(silence, READ_FRAMES)) return
                underruns = track.underrunCount
                framesUntilMeasure = SAMPLE_RATE
            }

            if (profile != currentProfile) {
                // only while the user changes it, so there's no need to hide the transition
                currentProfile = profile
                binaural = BinauralRenderer(SAMPLE_RATE, currentProfile)
            }

            val newEqualizer = equalizer
            if (newEqualizer !== currentEqualizer) {
                currentEqualizer = newEqualizer
                equalizerProcessor.setBands(newEqualizer)
            }

            for (start in 0 until frames step BLOCK_FRAMES) {
                val count = minOf(BLOCK_FRAMES, frames - start)
                val soundLatency = (latency ?: HeadInRoom.DEFAULT_LATENCY) + start.toFloat() / SAMPLE_RATE
                val orientation = head.advance(count.toFloat() / SAMPLE_RATE, soundLatency)
                if (isRoutedToDevice && isSpatialized) binaural.process(samples, samples, count, orientation, start)
            }
            val time = System.nanoTime()
            if (binaural.measuresLevels && isRoutedToDevice && isSpatialized) levels.add(time, binaural.levels)
            binaural.measuresLevels = levels.isWanted(time)
            if (isRoutedToDevice) equalizerProcessor.process(samples, 0, frames)
            if (speakerGuard.isMuted(isSilent, now())) samples.fill(0)
            if (!write(samples, frames)) return

            val newUnderruns = track.underrunCount
            if (newUnderruns > underruns) {
                underruns = newUnderruns
                if (track.bufferSizeInFrames < track.bufferCapacityInFrames) {
                    val size = track.setBufferSizeInFrames(track.bufferSizeInFrames + BUFFER_STEP_FRAMES)
                    Log.w(TAG, "ran out of sound to play, the buffer is now ${size * 1000 / SAMPLE_RATE} ms")
                }
            }

            framesUntilMeasure -= frames
            if (framesUntilMeasure <= 0) {
                framesUntilMeasure = SAMPLE_RATE
                val measured = measureLatency()
                val previous = latency
                if (measured != null && (previous == null || abs(measured - previous) > 0.05f)) {
                    Log.i(TAG, "heard after ${(measured * 1000).toInt()} ms")
                }
                latency = measured ?: latency
            }
        }
        record.stop()
    }

    private fun write(samples: ShortArray, frames: Int): Boolean {
        val written = track.write(samples, 0, frames * 2)
        if (written < 0) {
            Log.e(TAG, "couldn't write audio: $written")
            onError()
            return false
        }
        writtenFrames += written / 2
        return true
    }

    /** How long it takes until what is written now is heard, in seconds. Most of it comes from Bluetooth. */
    private fun measureLatency(): Float? {
        if (!track.getTimestamp(timestamp)) return null
        val framesAhead = writtenFrames - timestamp.framePosition
        val latency = framesAhead.toFloat() / SAMPLE_RATE - (System.nanoTime() - timestamp.nanoTime) / 1e9f
        return latency.takeIf { it > 0 && it < MAX_LATENCY }
    }

    private fun now() = (System.nanoTime() - startedAt) / 1e9f

    private fun isSilent(samples: ShortArray, count: Int): Boolean {
        for (i in 0 until count) if (samples[i] != 0.toShort()) return false
        return true
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val FRAME_SIZE = 4

        // 5 ms, for the orientation of the head to change smoothly
        const val BLOCK_FRAMES = 240

        // 10 ms, as much as the system takes at once
        const val READ_FRAMES = 480

        // The sound that is already in the buffer doesn't follow the head. So use as little of it as possible, and more only
        // if this phone can't keep up.
        const val BUFFER_MS = 160
        const val MIN_BUFFER_FRAMES = 2 * READ_FRAMES
        const val BUFFER_STEP_FRAMES = READ_FRAMES

        // starting again takes a moment, so not between two songs
        const val SLEEP_AFTER_FRAMES = 10 * SAMPLE_RATE

        val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET
        )

        /** Anything longer must be a mistake. */
        const val MAX_LATENCY = 1f
    }
}
