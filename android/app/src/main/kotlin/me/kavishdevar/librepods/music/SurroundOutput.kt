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

package me.kavishdevar.librepods.music

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioDeviceInfo.TYPE_BLE_HEADSET
import android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
import android.media.AudioDeviceInfo.TYPE_USB_HEADSET
import android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
import android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import me.kavishdevar.librepods.audio.BinauralRenderer
import me.kavishdevar.librepods.audio.EqProcessor
import me.kavishdevar.librepods.audio.HeadInRoom
import me.kavishdevar.librepods.audio.Hrtf
import me.kavishdevar.librepods.core.data.EqBand
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread

private const val TAG = "SurroundOutput"

/** Uses [SurroundOutput] when there's something to place around the listener, and what Android has for the rest. */
@OptIn(UnstableApi::class)
class SurroundOutputProvider(private val context: Context) : ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {
    private val measuredEars by lazy { context.assets.open("hrtf.bin").use { it.readBytes() } }

    // takes a while to compute for another rate than 48 kHz, and each seek makes a new output
    private var ears: Pair<Int, Hrtf>? = null

    @Synchronized
    private fun earsFor(sampleRate: Int): Hrtf =
        (ears?.takeIf { it.first == sampleRate } ?: (sampleRate to Hrtf(measuredEars, sampleRate)).also { ears = it }).second

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val channels = Integer.bitCount(config.channelMask)
        val isSurround = PlayerSound.isSurround.value
        // With more than two, Android would place them by itself, and lose the direction whenever the phone moves
        val isOurs = config.encoding == C.ENCODING_PCM_16BIT && !config.isOffload && channels <= 8 && (isSurround || channels > 2 || PlayerSound.equalizer.isNotEmpty())
        if (!isOurs) return super.getAudioOutput(config)
        return try {
            SurroundOutput(config.sampleRate, channels, config.audioSessionId, ::earsFor)
        } catch (e: RuntimeException) {
            Log.e(TAG, "couldn't start", e)
            super.getAudioOutput(config)
        }
    }
}

/**
 * Keeps a second of what the player decoded, which it can prepare in one go and then sleep, and places it around the
 * listener at the very last moment, for it to follow the head without delay.
 */
@OptIn(UnstableApi::class)
private class SurroundOutput(
    private val sampleRate: Int,
    private val channels: Int,
    sessionId: Int,
    private val earsFor: (sampleRate: Int) -> Hrtf
) : AudioOutput {
    private val listeners = CopyOnWriteArraySet<AudioOutput.Listener>()

    private val blockFrames = sampleRate / 200
    private val readFrames = 2 * blockFrames
    private val minBufferFrames = readFrames * enoughBlocks

    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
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
        .apply { if (sessionId > 0) setSessionId(sessionId) }
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .setBufferSizeInBytes(MAX_BLOCKS * readFrames * 4)
        .build()
        .also { check(it.state == AudioTrack.STATE_INITIALIZED) { "no track" } }

    /** It makes no sense on a speaker, which both ears hear. */
    @Volatile
    private var isOnHeadphones = true

    init {
        track.addOnRoutingChangedListener({ routing ->
            isOnHeadphones = routing.routedDevice.let { it == null || it.type in HEADPHONES }
        }, Handler(Looper.getMainLooper()))
    }

    // Written by the player and read by the renderer. The counters are frames since the start.
    private val ring = ShortArray(sampleRate * channels)
    private val ringFrames = sampleRate

    @Volatile
    private var written = 0L

    @Volatile
    private var read = 0L

    @Volatile
    private var played = 0L

    @Volatile
    private var isPlaying = false

    @Volatile
    private var isStopping = false

    @Volatile
    private var isReleased = false

    @Volatile
    private var error = 0

    private val timestamp = AudioTimestamp()
    private var anchorFrames = 0L
    private var anchorNanos = 0L
    private var measuredAt = 0L
    private var startedAt = 0L
    private var hasAdvanced = false
    private var position = 0L

    private val renderer = thread(name = "surround-output") {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        renderLoop()
        // it's still used by the player until then
        while (!isReleased) LockSupport.park(this)
        track.release()
        listeners.forEach { it.onReleased() }
    }

    override fun play() {
        isPlaying = true
        startedAt = System.nanoTime()
        // where it was before the pause, until there's a new measure
        anchorFrames = position
        anchorNanos = 0
        measuredAt = 0
        PlayerSound.channels = channels
        PlayerSound.isPlaying.value = true
        track.play()
        LockSupport.unpark(renderer)
    }

    override fun pause() {
        getPositionUs()
        isPlaying = false
        PlayerSound.isPlaying.value = false
        // the thread may be waiting in a write, which ends it
        if (!isReleased) track.pause()
    }

    override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        if (error < 0) throw AudioOutput.WriteException(error, error == AudioTrack.ERROR_DEAD_OBJECT)
        val samples = buffer.asShortBuffer()
        var frames = minOf(samples.remaining() / channels, (ringFrames - (written - read)).toInt())
        buffer.position(buffer.position() + frames * channels * 2)
        while (frames > 0) {
            val at = (written % ringFrames).toInt()
            val count = minOf(frames, ringFrames - at)
            samples.get(ring, at * channels, count * channels)
            written += count
            frames -= count
        }
        LockSupport.unpark(renderer)
        return !buffer.hasRemaining()
    }

    private fun renderLoop() {
        var profile = PlayerSound.profile
        // stereo has no channels to place: what is made out of it is better with the model it was tuned for
        val hrtf = if (channels > 2) earsFor(sampleRate) else null
        var binaural = BinauralRenderer(sampleRate, profile, channels, hrtf)
        var bands = emptyList<EqBand>()
        val equalizer = EqProcessor()
        val input = ShortArray(readFrames * channels)
        val output = ShortArray(readFrames * 2)
        val head = PlayerSound.head
        var underruns = 0
        var framesUntilMeasure = sampleRate / 4
        var isTrackStopped = false
        var wasSurround: Boolean? = null

        track.setBufferSizeInFrames(minBufferFrames)
        track.setStartThresholdInFrames(minBufferFrames)
        while (!isReleased) {
            val available = written - read
            if (!isPlaying) {
                LockSupport.park(this)
                continue
            }
            if (available == 0L) {
                if (isStopping && !isTrackStopped) {
                    // what is left in it still plays
                    track.stop()
                    isTrackStopped = true
                }
                // the player calls when there's more, this is only in case it's never the case
                LockSupport.parkNanos(this, 200_000_000)
                continue
            }

            val frames = minOf(readFrames.toLong(), available).toInt()
            val at = (read % ringFrames).toInt()
            val untilEnd = minOf(frames, ringFrames - at)
            ring.copyInto(input, 0, at * channels, (at + untilEnd) * channels)
            ring.copyInto(input, untilEnd * channels, 0, (frames - untilEnd) * channels)
            read += frames

            // read each time: the switch works right away, even if this was made before it was turned on
            val isSurround = PlayerSound.isSurround.value && isOnHeadphones
            if (isSurround != wasSurround) {
                wasSurround = isSurround
                Log.i(TAG, "$channels channels at $sampleRate Hz, surround: $isSurround")
            }
            if (isSurround) {
                if (PlayerSound.profile != profile) {
                    profile = PlayerSound.profile
                    binaural = BinauralRenderer(sampleRate, profile, channels, hrtf)
                }
                for (start in 0 until frames step blockFrames) {
                    val count = minOf(blockFrames, frames - start)
                    val latency = (PlayerSound.latency ?: HeadInRoom.DEFAULT_LATENCY) + start.toFloat() / sampleRate
                    binaural.process(input, output, count, head.advance(count.toFloat() / sampleRate, latency), start)
                }
                val time = System.nanoTime()
                if (binaural.measuresLevels) PlayerSound.levels.add(time, binaural.levels)
                binaural.measuresLevels = PlayerSound.levels.isWanted(time)
            } else {
                mixDown(input, output, frames, channels)
            }
            if (PlayerSound.equalizer !== bands) {
                bands = PlayerSound.equalizer
                equalizer.setBands(bands)
            }
            if (isOnHeadphones) equalizer.process(output, 0, frames)

            var done = 0
            while (done < frames && !isReleased) {
                val count = track.write(output, done * 2, (frames - done) * 2)
                if (count < 0) {
                    Log.e(TAG, "couldn't write audio: $count")
                    error = count
                    return
                }
                done += count / 2
                played += count / 2
                // paused in the middle of it
                if (done < frames) if (isPlaying) LockSupport.parkNanos(this, 5_000_000) else LockSupport.park(this)
            }

            val newUnderruns = track.underrunCount
            if (newUnderruns > underruns) {
                underruns = newUnderruns
                if (track.bufferSizeInFrames < track.bufferCapacityInFrames) {
                    val size = track.setBufferSizeInFrames(track.bufferSizeInFrames + readFrames)
                    enoughBlocks = (size / readFrames).coerceIn(enoughBlocks, MAX_BLOCKS)
                    Log.w(TAG, "ran out of sound to play, the buffer is now ${size * 1000 / sampleRate} ms")
                }
            }

            framesUntilMeasure -= frames
            if (framesUntilMeasure <= 0) {
                framesUntilMeasure = sampleRate
                measureLatency()
            }
        }
    }

    private val renderTimestamp = AudioTimestamp()

    /** How long it takes until what is written now is heard. Most of it comes from Bluetooth. */
    private fun measureLatency() {
        if (!track.getTimestamp(renderTimestamp)) return
        val latency = (played - renderTimestamp.framePosition).toFloat() / sampleRate -
            (System.nanoTime() - renderTimestamp.nanoTime) / 1e9f
        if (latency > 0 && latency < 1) PlayerSound.latency = latency
    }

    override fun getPositionUs(): Long {
        if (isPlaying) {
            val now = System.nanoTime()
            // it takes a moment to be right after starting
            val interval = if (now - startedAt < 3_000_000_000) 50_000_000 else 500_000_000
            if (!isStopping && now - measuredAt > interval) {
                measuredAt = now
                if (track.getTimestamp(timestamp) && timestamp.nanoTime > startedAt && timestamp.framePosition > 0) {
                    anchorFrames = timestamp.framePosition
                    anchorNanos = timestamp.nanoTime
                } else if (anchorNanos == 0L && now - startedAt > 1_500_000_000) {
                    // some outputs don't tell
                    anchorNanos = now
                }
            }
            if (anchorNanos == 0L && isStopping) anchorNanos = now
            if (anchorNanos != 0L) {
                val estimate = anchorFrames + (now - anchorNanos) * sampleRate / 1_000_000_000
                position = maxOf(position, minOf(estimate, played))
            }
            if (!hasAdvanced && position > 0) {
                hasAdvanced = true
                val start = System.currentTimeMillis() - position * 1000 / sampleRate
                listeners.forEach { it.onPositionAdvancing(start) }
            }
        }
        return position * 1_000_000 / sampleRate
    }

    override fun stop() {
        isStopping = true
        LockSupport.unpark(renderer)
    }

    // the player always makes a new one instead
    override fun flush() = Unit

    override fun release() {
        if (isPlaying) PlayerSound.isPlaying.value = false
        isPlaying = false
        // before it can be released by its thread
        track.pause()
        isReleased = true
        LockSupport.unpark(renderer)
    }

    override fun setVolume(volume: Float) {
        if (!isReleased) track.setVolume(volume)
    }

    override fun isOffloadedPlayback() = false
    override fun getAudioSessionId() = track.audioSessionId
    override fun getSampleRate() = sampleRate
    override fun getBufferSizeInFrames() = ringFrames.toLong()
    override fun getPlaybackParameters(): PlaybackParameters = PlaybackParameters.DEFAULT
    override fun isStalled() = false
    override fun addListener(listener: AudioOutput.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: AudioOutput.Listener) {
        listeners -= listener
    }

    override fun setPlaybackParameters(playbackParams: PlaybackParameters) = Unit
    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) = Unit
    override fun setOffloadEndOfStream() = Unit
    override fun attachAuxEffect(effectId: Int) = Unit
    override fun setAuxEffectSendLevel(level: Float) = Unit
    override fun setPreferredDevice(preferredDevice: AudioDeviceInfo?) {
        track.preferredDevice = preferredDevice
    }

    private companion object {
        const val MAX_BLOCKS = 16

        /** How many blocks of 10 ms this phone needs ahead, which the next songs start with. */
        @Volatile
        var enoughBlocks = 4

        val HEADPHONES = setOf(TYPE_BLUETOOTH_A2DP, TYPE_BLE_HEADSET, TYPE_WIRED_HEADPHONES, TYPE_WIRED_HEADSET, TYPE_USB_HEADSET)
    }
}

/** To stereo, in the usual proportions. */
internal fun mixDown(input: ShortArray, output: ShortArray, frames: Int, channels: Int) {
    if (channels == 2) {
        input.copyInto(output, 0, 0, frames * 2)
        return
    }
    val speakers = BinauralRenderer.speakersOf(channels)
    for (i in 0 until frames) {
        var left = 0f
        var right = 0f
        for (n in speakers.indices) {
            val speaker = speakers[n]
            val sample = input[i * channels + speaker.channel]
            val gain = if (n < 2 && channels > 1) 1f else 0.7071f
            if (speaker.azimuth <= 0 || speaker.azimuth == 180f) left += sample * gain
            if (speaker.azimuth >= 0) right += sample * gain
        }
        output[2 * i] = (left * 0.71f).toInt().coerceIn(-32768, 32767).toShort()
        output[2 * i + 1] = (right * 0.71f).toInt().coerceIn(-32768, 32767).toShort()
    }
}
