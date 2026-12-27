package me.kavishdevar.librepods.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import me.kavishdevar.librepods.core.data.SpatialProfile

/**
 * Plays sound as if it came from speakers standing in a room, that stay in place when the head turns: two and the voice
 * between them for stereo, or those that surround sound was made for.
 *
 * Each speaker, and its reflections on the walls, reaches both ears at slightly different times and with a different
 * tone. This uses the spherical head model of C. P. Brown and R. O. Duda, "A structural model for binaural sound
 * synthesis" (1998), so no measured data is needed. What the outer ears add to it is only known once the listener did the
 * listening test. The reflections and the reverberation are what makes the sound seem
 * to come from outside of the head.
 *
 * Directions use Android's head frame: x to the right ear, y forward, z up.
 *
 * This runs for as long as there's music, so it's arranged to do little for each sample. The filters of a path only differ
 * by what they do before their feedback. So the paths to an ear are added up first, and then share a single feedback. What
 * is left for each path are the loops at the end of this file.
 */
class BinauralRenderer(
    private val sampleRate: Int = 48_000,
    private val profile: SpatialProfile = SpatialProfile(),
    private val inputChannels: Int = 2,
    /** Measured ears for the direct sound, which are more convincing than the model but cost more. For the same [sampleRate]. */
    private val hrtf: Hrtf? = null
) {
    // more than the longest delay. The rest of the line is there to not move it for each block
    private val history = HISTORY * ((sampleRate + 47_999) / 48_000)
    private val lineSize = 8 * history

    /**
     * @param treble makes up for the high frequencies that are lost on the way to both ears
     * @param isEcho whether it comes later than another one with the same sound
     */
    private class Source(
        azimuth: Float, elevation: Float, val gain: Float, val delay: Float, val brightness: Float,
        val treble: Float = 1f, val isEcho: Boolean = false, taps: Int = 0
    ) {
        val direction = floatArrayOf(
            sin(radians(azimuth)) * cos(radians(elevation)),
            cos(radians(azimuth)) * cos(radians(elevation)),
            sin(radians(elevation))
        )
        val ears = arrayOf(EarPath(taps), EarPath(taps))
    }

    /** How a source reaches an ear, and how it did at the end of the previous block. */
    private class EarPath(taps: Int) {
        // only with measured ears: their filters, and the sound that already reached this one, that they go on with
        var filter = FloatArray(taps)
        var previousFilter = FloatArray(taps)
        val delayed = FloatArray(if (taps > 0) taps + MAX_BLOCK else 0)

        /** For the next filter to be written in the oldest one. */
        fun swapFilters() {
            filter = previousFilter.also { previousFilter = filter }
        }

        var delay = 0f
        var shadow = 0f
        var brightness = 0f

        var previousDelay = 0f
        var previousShadow = 0f
        var previousBrightness = 0f

        fun moveTo(delay: Float, shadow: Float, brightness: Float) {
            this.delay = delay
            this.shadow = shadow
            this.brightness = brightness
        }

        /** The next block starts from here. */
        fun settle() {
            previousDelay = delay
            previousShadow = shadow
            previousBrightness = brightness
        }
    }

    /** One of the signals extracted from the stereo input, and the directions it is heard from. */
    private class Channel(val sources: List<Source>, val reflections: List<Source>, lineSize: Int) {
        /** The last samples. The current block starts at the position of the renderer. */
        val line = FloatArray(lineSize)

        /**
         * The same without the bass, for what is heard later than the direct sound. A few milliseconds are half of a period
         * of the bass, which would cancel most of it.
         */
        val echoLine = FloatArray(lineSize)
        /** For how many frames there has only been silence. */
        var silence = SILENT_FRAMES

        fun lineOf(source: Source) = if (source.isEcho) echoLine else line
    }

    /** What reaches an ear in this block, before the filters that all the paths share, and the state of these. */
    private class Ear(val outerEar: OuterEar?) {
        /** All of the direct sound, and the part of it that keeps its high frequencies. */
        val direct = FloatArray(MAX_BLOCK)
        val bright = FloatArray(MAX_BLOCK)
        val reflected = FloatArray(MAX_BLOCK)
        val measured = FloatArray(MAX_BLOCK)

        var lowPass = 0f
        var shadow = 0f
        var reflectedLowPass = 0f

        val out = FloatArray(MAX_BLOCK)
    }

    private val center = Channel(listOf(Source(0f, 0f, 1f, 0f, 1f, treble = CENTER_TREBLE)), reflections(0f), lineSize)

    // what differs between left and right is mostly the ambience of the recording, let it surround the listener
    private val left = Channel(
        listOf(
            Source(-SPEAKER_ANGLE, 0f, 1f, 0f, 1f),
            Source(-SURROUND_ANGLE, 0f, SURROUND_GAIN, milliseconds(11f), 0.5f, isEcho = true)
        ),
        reflections(-SPEAKER_ANGLE),
        lineSize
    )
    private val right = Channel(
        listOf(
            Source(SPEAKER_ANGLE, 0f, 1f, 0f, 1f),
            Source(SURROUND_ANGLE, 0f, SURROUND_GAIN, milliseconds(13f), 0.5f, isEcho = true)
        ),
        reflections(SPEAKER_ANGLE),
        lineSize
    )

    /** The other ones, when the sound comes with a channel for each speaker. */
    private val speakers = speakersOf(inputChannels)
    private val channels = if (inputChannels == 2) arrayOf(center, left, right) else Array(speakers.size) {
        val azimuth = speakers[it].azimuth
        val treble = if (azimuth == 0f) CENTER_TREBLE else 1f
        Channel(listOf(Source(azimuth, 0f, 1f, 0f, 1f, treble, taps = hrtf?.taps ?: 0)), reflections(azimuth), lineSize)
    }
    private val inputs = Array(speakers.size) { FloatArray(MAX_BLOCK) }
    private val echoFilters = Array(channels.size) { HighPass(sampleRate, ECHO_BASS) }
    private val ears = Array(2) { Ear(if (profile.earNotch > 0) OuterEar(sampleRate, profile.earNotch) else null) }
    private val headRadius = AVERAGE_HEAD_RADIUS * profile.headSize

    /** The orientation that the paths are for. */
    private var heldHead: FloatArray? = null
    private var isMoving = false

    private var energy = 0f
    private var commonEnergy = 0f
    private var centerAmount = 0f

    private val reverb = Reverb(sampleRate, REVERB_GAIN * profile.room)

    private var position = history
    private val outputGain = if (hrtf != null) MEASURED_OUTPUT_GAIN else if (inputChannels == 2) OUTPUT_GAIN else SURROUND_OUTPUT_GAIN
    private var limiterGain = 1f
    private val limiterRelease = 1 - exp(-1f / (0.2f * sampleRate))

    /** How loud everything is in the last block, in the order of [SoundLevels.CHANNELS]. Only measured while [measuresLevels] is true. */
    val levels = FloatArray(SoundLevels.CHANNELS)
    private var bass = 0f
    var measuresLevels = false

    private val leftInput = FloatArray(MAX_BLOCK)
    private val rightInput = FloatArray(MAX_BLOCK)
    private val centerInput = FloatArray(MAX_BLOCK)
    private val room = FloatArray(MAX_BLOCK)
    private val delayed = FloatArray(MAX_BLOCK)
    private val filtered = FloatArray(MAX_BLOCK)
    private val taps = FloatArray(8)
    private val tapPositions = IntArray(4)

    // bilinear transform of the head shadow filter, whose corner is at c / (2 pi a)
    private val shadowBeta = 2 * SPEED_OF_SOUND / headRadius / (2 * sampleRate)
    private val shadowFeedback = (1 - shadowBeta) / (1 + shadowBeta)
    private val reflectionCoefficient = 1 - exp(-2 * PI.toFloat() * 5000 / sampleRate)
    private val bassCoefficient = 1 - exp(-2 * PI.toFloat() * 110 / sampleRate)
    private val brightnessCoefficient = 1 - exp(-2 * PI.toFloat() * 4000 / sampleRate)

    /**
     * @param input interleaved, in the order that Android has them
     * @param output interleaved stereo, can be the same array as [input]
     * @param head orientation (x, y, z, w) of the head in the room
     * @param start index of the first frame, in both arrays
     */
    fun process(input: ShortArray, output: ShortArray, frames: Int, head: FloatArray, start: Int = 0) {
        var offset = start
        while (offset < start + frames) {
            val count = minOf(MAX_BLOCK, start + frames - offset)
            processBlock(input, output, offset, count, head)
            offset += count
        }
    }

    private fun processBlock(input: ShortArray, output: ShortArray, offset: Int, count: Int, head: FloatArray) {
        aim(head)
        if (inputChannels == 2) split(input, offset, count) else read(input, offset, count)

        for (index in 0..1) {
            val ear = ears[index]
            ear.direct.fill(0f, 0, count)
            ear.bright.fill(0f, 0, count)
            ear.reflected.fill(0f, 0, count)
            ear.measured.fill(0f, 0, count)
            for (channel in channels) {
                // the line is empty and the filters had time to settle
                if (channel.silence > SILENT_FRAMES) continue
                if (hrtf != null) {
                    for (source in channel.sources) renderMeasured(channel.lineOf(source), source.gain, source.ears[index], ear, count)
                    if (isMoving) for (source in channel.reflections) renderMovingReflection(channel.echoLine, source.ears[index], ear, count)
                    else renderReflections(channel.echoLine, channel.reflections, index, ear, count)
                } else if (isMoving) {
                    for (source in channel.sources) renderMoving(channel.lineOf(source), source.gain, source.ears[index], ear, count)
                    for (source in channel.reflections) renderMovingReflection(channel.echoLine, source.ears[index], ear, count)
                } else {
                    for (source in channel.sources) render(channel.lineOf(source), source.gain, source.ears[index], ear, count)
                    renderReflections(channel.echoLine, channel.reflections, index, ear, count)
                }
            }
            finish(ear, count)
        }
        reverb.process(room, ears[0].out, ears[1].out, count)
        position += count

        write(output, offset, count)
    }

    /** Finds out how the sources reach the ears with this orientation of the [head]. */
    private fun aim(head: FloatArray) {
        val held = heldHead
        // Nobody can hear such small movements, and the paths cost less while they stay the same. They aren't lost: it
        // catches up once they add up to more.
        isMoving = held != null && !isClose(held, head)
        if (held != null && !isMoving) return

        for (channel in channels) {
            for (source in channel.sources) {
                // the direction seen from the head only needs its x and y: the ears are on x, and y tells front from back
                val x = component(head, source.direction, 0)
                val y = component(head, source.direction, 1)
                // the outer ear dulls what comes from behind
                val brightness = source.brightness * (1 - BACK_DULLNESS * (1 - y) / 2)
                for (ear in 0..1) {
                    val incidence = incidence(x, ear)
                    source.ears[ear].settle()
                    source.ears[ear].moveTo(source.delay + earDelay(incidence, headRadius) * sampleRate + 1, shadow(incidence) * source.treble, brightness)
                    if (hrtf != null) {
                        source.ears[ear].swapFilters()
                        hrtf.select(x, y, component(head, source.direction, 2), ear, source.ears[ear].filter)
                    }
                }
            }
            // reflections are quiet and dull, so a gain for each ear is enough
            for (source in channel.reflections) {
                val x = component(head, source.direction, 0)
                for (ear in 0..1) {
                    val incidence = incidence(x, ear)
                    val gain = source.gain * source.brightness * (1 + shadow(incidence)) * profile.room
                    source.ears[ear].settle()
                    source.ears[ear].moveTo(source.delay + earDelay(incidence, headRadius) * sampleRate + 1, gain, 0f)
                }
            }
        }
        // How high the front is, seen from the head. The outer ear changes with it, which is how that is heard.
        val height = asin(component(head, center.sources[0].direction, 2).coerceIn(-1f, 1f))
        for (ear in ears) ear.outerEar?.aim(height)

        heldHead = (held ?: FloatArray(4)).also { head.copyInto(it, 0, 0, 4) }
    }

    /** Adds the next block to the lines of the channels. */
    private fun split(input: ShortArray, offset: Int, count: Int) {
        val l = leftInput
        val r = rightInput
        var blockEnergy = 0f
        var blockCommon = 0f
        var at = 2 * offset
        for (i in 0 until count) {
            val a = input[at] * SHORT_TO_FLOAT
            val b = input[at + 1] * SHORT_TO_FLOAT
            at += 2
            l[i] = a
            r[i] = b
            blockEnergy += a * a + b * b
            blockCommon += a * b
        }

        // How much of the sound is the same on both sides, as voices usually are. Playing that from two speakers would
        // color it, so it gets its own.
        val coefficient = 1 - exp(-count / (0.04f * sampleRate))
        energy += (blockEnergy / count - energy) * coefficient
        commonEnergy += (2 * blockCommon / count - commonEnergy) * coefficient
        val previousAmount = centerAmount
        if (energy >= 1e-9f) centerAmount = MAX_CENTER_AMOUNT * (commonEnergy / energy).coerceIn(0f, 1f)
        separate(l, r, centerInput, room, previousAmount, (centerAmount - previousAmount) / count, count)
        if (measuresLevels) {
            levels[0] = loudness(centerInput, count)
            levels[1] = loudness(l, count)
            levels[2] = loudness(r, count)
            levels[LOW_FREQUENCY_CHANNEL] = bassOf(room, count)
        }

        makeRoom(count)
        append(0, centerInput, count)
        append(1, l, count)
        append(2, r, count)
    }

    /** The same when each speaker already has its own channel. */
    private fun read(input: ShortArray, offset: Int, count: Int) {
        room.fill(0f, 0, count)
        val base = offset * inputChannels
        for (index in speakers.indices) {
            val samples = inputs[index]
            var at = base + speakers[index].channel
            for (i in 0 until count) {
                samples[i] = input[at] * SHORT_TO_FLOAT
                at += inputChannels
            }
            for (i in 0 until count) room[i] += samples[i] * 0.4f
        }
        // nobody hears where the lowest bass comes from, so it's shared by both sides
        if (inputChannels >= 6) for (index in 0..1) {
            val samples = inputs[index]
            var at = base + LOW_FREQUENCY_CHANNEL
            for (i in 0 until count) {
                samples[i] += input[at] * SHORT_TO_FLOAT * 0.7f
                at += inputChannels
            }
        }
        if (measuresLevels) {
            levels.fill(0f)
            for (index in speakers.indices) {
                val loudness = loudness(inputs[index], count)
                val azimuth = speakers[index].azimuth
                val side = if (azimuth < 0) 0 else 1
                val place = when {
                    azimuth == 0f -> 0
                    abs(azimuth) < 45 -> 1 + side
                    inputChannels >= 7 && abs(azimuth) < 100 -> 6 + side
                    else -> 4 + side
                }
                levels[place] = maxOf(levels[place], loudness)
                // the one right behind belongs to both sides
                if (azimuth == 180f) levels[4] = maxOf(levels[4], loudness)
            }
            levels[LOW_FREQUENCY_CHANNEL] = bassOf(room, count)
        }
        makeRoom(count)
        for (index in speakers.indices) append(index, inputs[index], count)
    }

    private fun makeRoom(count: Int) {
        if (position + count <= lineSize) return
        for (channel in channels) {
            channel.line.copyInto(channel.line, 0, position - history, position)
            channel.echoLine.copyInto(channel.echoLine, 0, position - history, position)
        }
        position = history
    }

    private fun append(index: Int, samples: FloatArray, count: Int) {
        val channel = channels[index]
        samples.copyInto(channel.line, position, 0, count)
        echoFilters[index].process(samples, channel.echoLine, position, count)
        channel.silence = if (isSilent(samples, count)) minOf(channel.silence, SILENT_FRAMES) + count else 0
    }

    /** Direct sound while the head is still: the interpolation and the head shadow become a single filter. */
    private fun render(line: FloatArray, gain: Float, path: EarPath, ear: Ear, count: Int) {
        val whole = path.delay.toInt()
        val f = path.delay - whole
        val now = gain * (shadowBeta + path.shadow) / (shadowBeta + 1)
        val before = gain * (shadowBeta - path.shadow) / (shadowBeta + 1)
        // cubic interpolation, a linear one would dull the sound
        val a = f * (-0.5f + f * (1 - f / 2))
        val b = 1 + f * f * (-2.5f + 1.5f * f)
        val c = f * (0.5f + f * (2 - 1.5f * f))
        val d = f * f * (-0.5f + f / 2)
        taps[0] = now * a
        taps[1] = now * b + before * a
        taps[2] = now * c + before * b
        taps[3] = now * d + before * c
        taps[4] = before * d
        filter(line, position - whole + 1, taps, filtered, count)
        addDirect(filtered, path.brightness, 0f, ear.direct, ear.bright, count)
    }

    /** Direct sound while the head turns. Everything changes progressively, so that moving doesn't click. */
    private fun renderMoving(line: FloatArray, gain: Float, path: EarPath, ear: Ear, count: Int) {
        val delay = path.previousDelay
        val delayStep = (path.delay - delay) / count
        val scale = gain / (shadowBeta + 1)
        forEachWholeDelay(delay, delayStep, count) { from, to, whole ->
            interpolate(line, position - whole, delay - whole, delayStep, scale, delayed, from, to)
        }
        applyShadow(
            delayed, scale * interpolate(line, position - 1, delay), shadowBeta,
            path.previousShadow, (path.shadow - path.previousShadow) / count, filtered, count
        )
        addDirect(
            filtered, path.previousBrightness, (path.brightness - path.previousBrightness) / count,
            ear.direct, ear.bright, count
        )
    }

    /** Direct sound with measured ears. The time it takes changes progressively, and so does the filter. */
    private fun renderMeasured(line: FloatArray, gain: Float, path: EarPath, ear: Ear, count: Int) {
        val delay = if (isMoving) path.previousDelay else path.delay
        val delayStep = (path.delay - delay) / count
        forEachWholeDelay(delay, delayStep, count) { from, to, whole ->
            interpolate(line, position - whole, delay - whole, delayStep, gain, delayed, from, to)
        }
        val taps = path.filter.size
        delayed.copyInto(path.delayed, taps, 0, count)
        convolve(path.delayed, taps, path.filter, filtered, count)
        if (isMoving) {
            convolve(path.delayed, taps, path.previousFilter, delayed, count)
            crossfade(delayed, filtered, 1f / count, ear.measured, count)
        } else add(filtered, ear.measured, count)
        path.delayed.copyInto(path.delayed, 0, count, count + taps)
    }

    private fun renderReflections(line: FloatArray, reflections: List<Source>, index: Int, ear: Ear, count: Int) {
        for (n in 0..3) {
            val path = reflections[n].ears[index]
            val whole = path.delay.toInt()
            tapPositions[n] = position - whole
            taps[2 * n + 1] = path.shadow * (path.delay - whole)
            taps[2 * n] = path.shadow - taps[2 * n + 1]
        }
        addReflections(line, tapPositions, taps, ear.reflected, count)
    }

    private fun renderMovingReflection(line: FloatArray, path: EarPath, ear: Ear, count: Int) {
        val delay = path.previousDelay
        val delayStep = (path.delay - delay) / count
        val gain = path.previousShadow
        val gainStep = (path.shadow - gain) / count
        forEachWholeDelay(delay, delayStep, count) { from, to, whole ->
            addMovingReflection(line, position - whole, delay - whole, delayStep, gain, gainStep, ear.reflected, from, to)
        }
    }

    /** Splits a block where the whole part of the delay, whose first value is [delay] + [step], changes. */
    private inline fun forEachWholeDelay(delay: Float, step: Float, count: Int, block: (from: Int, to: Int, whole: Int) -> Unit) {
        var from = 0
        while (from < count) {
            val whole = (delay + step * (from + 1)).toInt()
            var to = count
            if ((delay + step * count).toInt() != whole) {
                to = from + 1
                while (to < count && (delay + step * (to + 1)).toInt() == whole) to++
            }
            block(from, to, whole)
            from = to
        }
    }

    /** The feedback of the filters. */
    private fun finish(ear: Ear, count: Int) {
        ear.outerEar?.let { outerEar ->
            // the dull part of the direct sound is what's left without the bright one, so that has to stay the same
            for (i in 0 until count) ear.direct[i] -= ear.bright[i]
            outerEar.process(ear.bright, count)
            for (i in 0 until count) ear.direct[i] += ear.bright[i]
        }

        val direct = ear.direct
        val bright = ear.bright
        val reflected = ear.reflected
        val out = ear.out
        val lowPassInput = brightnessCoefficient
        val lowPassFeedback = 1 - brightnessCoefficient
        val shadowFeedback = shadowFeedback
        val reflectionInput = reflectionCoefficient
        val reflectionFeedback = 1 - reflectionCoefficient
        var lowPass = ear.lowPass
        var shadow = ear.shadow
        var reflectedLowPass = ear.reflectedLowPass
        for (i in 0 until count) {
            val b = bright[i]
            lowPass = (direct[i] - b) * lowPassInput + lowPass * lowPassFeedback
            shadow = b + lowPass + shadow * shadowFeedback
            reflectedLowPass = reflected[i] * reflectionInput + reflectedLowPass * reflectionFeedback
            out[i] = shadow + reflectedLowPass
        }
        if (hrtf != null) add(ear.measured, out, count)
        ear.lowPass = lowPass
        ear.shadow = shadow
        ear.reflectedLowPass = reflectedLowPass
    }

    private fun write(output: ShortArray, offset: Int, count: Int) {
        val l = ears[0].out
        val r = ears[1].out
        val release = limiterRelease
        var gain = limiterGain
        var at = 2 * offset
        for (i in 0 until count) {
            val a = l[i] * outputGain
            val b = r[i] * outputGain
            val peak = maxOf(abs(a), abs(b))
            gain += (1 - gain) * release
            if (peak * gain > LIMIT) gain = LIMIT / peak
            output[at] = (a * gain * 32767).toInt().toShort()
            output[at + 1] = (b * gain * 32767).toInt().toShort()
            at += 2
        }
        limiterGain = gain
    }

    private fun loudness(samples: FloatArray, count: Int): Float {
        var squares = 0f
        for (i in 0 until count) squares += samples[i] * samples[i]
        return sqrt(squares / count)
    }

    /** How loud the beat is. It's rarely in the channel meant for it, which many songs leave empty. */
    private fun bassOf(samples: FloatArray, count: Int): Float {
        var squares = 0f
        for (i in 0 until count) {
            bass += (samples[i] - bass) * bassCoefficient
            squares += bass * bass
        }
        return sqrt(squares / count) * 1.4f
    }

    private fun isSilent(samples: FloatArray, count: Int): Boolean {
        for (i in 0 until count) if (abs(samples[i]) > 1e-5f) return false
        return true
    }

    private fun milliseconds(value: Float) = value * sampleRate / 1000

    /** On the side walls, the front wall, the wall behind and the floor of a living room. */
    private fun reflections(azimuth: Float) = listOf(
        Source(-62f + azimuth * 0.3f, 0f, 0.34f, milliseconds(7.1f + azimuth.coerceIn(-90f, 90f) * 0.05f), 0.45f),
        Source(62f + azimuth * 0.3f, 0f, 0.34f, milliseconds(7.9f - azimuth.coerceIn(-90f, 90f) * 0.05f), 0.45f),
        Source(azimuth * 0.6f, -38f, 0.30f, milliseconds(4.3f), 0.40f),
        Source(180f - azimuth * 0.5f, 0f, 0.26f, milliseconds(16.7f), 0.30f)
    )

    /** What directions are heard like is also shown, see [SpatialScene]. */
    internal companion object {
        const val SHORT_TO_FLOAT = 1 / 32768f
        const val MAX_BLOCK = 240

        /** At 48 kHz. */
        const val HISTORY = 1024
        const val SILENT_FRAMES = 4096

        const val SPEED_OF_SOUND = 343f
        const val AVERAGE_HEAD_RADIUS = 0.0875f
        const val REVERB_GAIN = 0.11f

        const val SPEAKER_ANGLE = 35f
        const val SURROUND_ANGLE = 115f
        const val SURROUND_GAIN = 0.4f
        /** The bass that echoes don't have, in Hz. With more, what is a bit above is harder to locate. */
        const val ECHO_BASS = 140f

        /** What is in front reaches both ears from the side, unlike the speakers, which each face one. */
        const val CENTER_TREBLE = 1.3f
        const val MAX_CENTER_AMOUNT = 0.85f
        const val BACK_DULLNESS = 0.65f

        // so that the result isn't louder than the original
        const val OUTPUT_GAIN = 0.5f
        // as loud as the same song without surround, measured with real ones: louder would hide what it does
        const val SURROUND_OUTPUT_GAIN = 0.41f
        const val MEASURED_OUTPUT_GAIN = 0.53f
        const val LIMIT = 0.89f

        /** Listeners notice when a sound moves by 1 degree, at best. */
        val HOLD_ANGLE = radians(0.1f)

        const val LOW_FREQUENCY_CHANNEL = 3

        class Speaker(val channel: Int, val azimuth: Float)

        /** Where the speakers of each format are, as recommended by ITU-R BS.775. Without the one for the lowest bass. */
        fun speakersOf(channels: Int): List<Speaker> = when (channels) {
            1 -> listOf(0f)
            2 -> emptyList()
            3 -> listOf(-30f, 30f, 0f)
            4 -> listOf(-30f, 30f, -120f, 120f)
            5 -> listOf(-30f, 30f, 0f, -110f, 110f)
            6 -> listOf(-30f, 30f, 0f, null, -110f, 110f)
            7 -> listOf(-30f, 30f, 0f, null, 180f, -90f, 90f)
            8 -> listOf(-30f, 30f, 0f, null, -145f, 145f, -90f, 90f)
            else -> throw IllegalArgumentException("$channels channels")
        }.mapIndexedNotNull { index, azimuth -> azimuth?.let { Speaker(index, it) } }

        fun radians(degrees: Float) = degrees * PI.toFloat() / 180

        fun isClose(a: FloatArray, b: FloatArray): Boolean {
            // the distance between unit quaternions is half of the angle, for small ones
            var same = 0f
            var opposite = 0f
            for (i in 0..3) {
                same += (a[i] - b[i]) * (a[i] - b[i])
                opposite += (a[i] + b[i]) * (a[i] + b[i])
            }
            return 2 * sqrt(minOf(same, opposite)) < HOLD_ANGLE
        }

        /** Angle between the direction of a source and an ear. */
        fun incidence(x: Float, ear: Int) = acos((if (ear == 0) -x else x).coerceIn(-1f, 1f))

        /** The part of the travel time that depends on the direction, in seconds. Never negative. */
        fun earDelay(incidence: Float, headRadius: Float): Float {
            val radiusTime = headRadius / SPEED_OF_SOUND
            return if (incidence < PI / 2) radiusTime * (1 - cos(incidence))
            else radiusTime * (1 + incidence - PI.toFloat() / 2)
        }

        /** Gain of the high frequencies: 2 when the source faces the ear, 0.1 on the opposite side. */
        fun shadow(incidence: Float) =
            1.05f + 0.95f * cos(incidence / radians(150f) * PI.toFloat())

        /** A component of [v] in the frame of the head. */
        fun component(q: FloatArray, v: FloatArray, axis: Int): Float {
            val (x, y, z, w) = q
            return when (axis) {
                2 -> v[0] * 2 * (x * z + y * w) + v[1] * 2 * (y * z - x * w) + v[2] * (1 - 2 * (x * x + y * y))
                0 -> v[0] * (1 - 2 * (y * y + z * z)) + v[1] * 2 * (x * y + z * w) + v[2] * 2 * (x * z - y * w)
                else -> v[0] * 2 * (x * y - z * w) + v[1] * (1 - 2 * (x * x + z * z)) + v[2] * 2 * (y * z + x * w)
            }
        }
    }

    /**
     * What the folds of an outer ear do to the sounds from the front, compared to those from everywhere. The other sources
     * have less of the high frequencies that go through this.
     */
    private class OuterEar(sampleRate: Int, private val notch: Float) {
        private val notchFilter = Peak(sampleRate, frequency = notch, decibels = -15f, q = 2.5f)
        private val filters = arrayOf(notchFilter, Peak(sampleRate, frequency = 3_800f, decibels = 3f, q = 0.9f))

        private var aimedAt = 0f

        /** @param elevation of the source, in radians. The notch is higher for the sounds from above. */
        fun aim(elevation: Float) {
            // heads never stay completely still, and nobody hears less than this
            if (abs(elevation - aimedAt) < 0.01f) return
            aimedAt = elevation
            notchFilter.tune(notch * (1 + 0.4f * elevation.coerceIn(-MAX_ELEVATION, MAX_ELEVATION)))
        }

        fun process(samples: FloatArray, count: Int) = filters.forEach { it.process(samples, count) }

        private companion object {
            const val MAX_ELEVATION = 0.8f
        }
    }

    /** Removes the frequencies below [frequency], 12 dB per octave. */
    private class HighPass(sampleRate: Int, frequency: Float) {
        private val b0: Float
        private val a1: Float
        private val a2: Float
        private var s1 = 0f
        private var s2 = 0f

        init {
            val angle = 2 * PI.toFloat() * frequency / sampleRate
            val alpha = sin(angle) / sqrt(2f)
            val a0 = 1 + alpha
            b0 = (1 + cos(angle)) / 2 / a0
            a1 = -2 * cos(angle) / a0
            a2 = (1 - alpha) / a0
        }

        fun process(input: FloatArray, output: FloatArray, at: Int, count: Int) {
            var s1 = s1
            var s2 = s2
            for (i in 0 until count) {
                val x = input[i] * b0
                val y = x + s1
                s1 = -2 * x - a1 * y + s2
                s2 = x - a2 * y
                output[at + i] = y
            }
            this.s1 = if (abs(s1) < 1e-15f) 0f else s1
            this.s2 = if (abs(s2) < 1e-15f) 0f else s2
        }
    }

    /** Raises or lowers the level around a frequency, from the "Audio EQ Cookbook" of R. Bristow-Johnson. */
    private class Peak(private val sampleRate: Int, frequency: Float, decibels: Float, private val q: Float) {
        private val amplitude = 10f.pow(decibels / 40)
        private var b0 = 1f
        private var b2 = 0f
        private var a1 = 0f
        private var a2 = 0f
        private var s1 = 0f
        private var s2 = 0f

        init {
            tune(frequency)
        }

        fun tune(frequency: Float) {
            val angle = 2 * PI.toFloat() * frequency / sampleRate
            val alpha = sin(angle) / (2 * q)
            val a0 = 1 + alpha / amplitude
            b0 = (1 + alpha * amplitude) / a0
            b2 = (1 - alpha * amplitude) / a0
            a1 = -2 * cos(angle) / a0 // the same as b1
            a2 = (1 - alpha / amplitude) / a0
        }

        fun process(samples: FloatArray, count: Int) {
            var s1 = s1
            var s2 = s2
            for (i in 0 until count) {
                val x = samples[i]
                val y = b0 * x + s1
                s1 = a1 * (x - y) + s2
                s2 = b2 * x - a2 * y
                samples[i] = y
            }
            // tiny numbers are slow to calculate with
            this.s1 = if (abs(s1) < 1e-15f) 0f else s1
            this.s2 = if (abs(s2) < 1e-15f) 0f else s2
        }
    }

    /** A short and quiet reverberation, different for each ear. It doesn't have a direction. */
    private class Reverb(sampleRate: Int, private val gain: Float) {
        private val lines = floatArrayOf(23.3f, 29.7f, 33.1f, 37.9f)
            .map { FloatArray((it * sampleRate / 1000).toInt()) }.toTypedArray()
        private val positions = IntArray(4)
        private val lowPasses = FloatArray(4)
        private val outputs = Array(4) { FloatArray(MAX_BLOCK) }
        private val sums = FloatArray(MAX_BLOCK)
        private val room = FloatArray(MAX_BLOCK)
        private val feedback = FloatArray(4) { lineGain(lines[it].size.toFloat() / sampleRate) }
        private val damping = 1 - exp(-2 * PI.toFloat() * 3500 / sampleRate)
        private var highPass = 0f
        private val highPassCoefficient = 1 - exp(-2 * PI.toFloat() * 200 / sampleRate)

        fun process(input: FloatArray, left: FloatArray, right: FloatArray, count: Int) {
            // the shortest line is longer than a block, so each one can be read for the whole block at once
            for (n in 0..3) {
                val untilEnd = minOf(count, lines[n].size - positions[n])
                lines[n].copyInto(outputs[n], 0, positions[n], positions[n] + untilEnd)
                lines[n].copyInto(outputs[n], untilEnd, 0, count - untilEnd)
            }
            damp(input, count)
            mix(outputs[0], outputs[1], outputs[2], outputs[3], left, right, sums, count)
            for (n in 0..3) {
                val out = outputs[n]
                feed(out, sums, room, feedback[n], count)
                val untilEnd = minOf(count, lines[n].size - positions[n])
                out.copyInto(lines[n], positions[n], 0, untilEnd)
                out.copyInto(lines[n], 0, untilEnd, count)
                positions[n] = if (untilEnd < count) count - untilEnd else (positions[n] + count) % lines[n].size
            }
        }

        /** All in the same loop, so that the processor can work on one while it waits for another. */
        private fun damp(input: FloatArray, count: Int) {
            val (outA, outB, outC, outD) = outputs
            val room = room
            val coefficient = damping
            val highPassCoefficient = highPassCoefficient
            val gain = gain
            var (a, b, c, d) = lowPasses
            var low = highPass
            for (i in 0 until count) {
                low += (input[i] - low) * highPassCoefficient
                room[i] = (input[i] - low) * gain
                a += (outA[i] - a) * coefficient
                b += (outB[i] - b) * coefficient
                c += (outC[i] - c) * coefficient
                d += (outD[i] - d) * coefficient
                outA[i] = a
                outB[i] = b
                outC[i] = c
                outD[i] = d
            }
            highPass = low
            lowPasses[0] = a
            lowPasses[1] = b
            lowPasses[2] = c
            lowPasses[3] = d
        }

        private companion object {
            const val DECAY_SECONDS = 0.32f

            fun lineGain(seconds: Float) = exp(-6.9078f * seconds / DECAY_SECONDS)
        }
    }
}

// Most of the time is spent in these loops. ART handles 4 samples at once in them, as long as they stay simple: no state from
// one sample to the next, and at most one pair of arrays that are used at different positions.

/** 1, 2, 3... to change something progressively. */
private val Steps = FloatArray(240) { it + 1f }

private fun add(samples: FloatArray, out: FloatArray, count: Int) {
    for (i in 0 until count) out[i] += samples[i]
}

private fun crossfade(from: FloatArray, to: FloatArray, step: Float, out: FloatArray, count: Int) {
    val steps = Steps
    for (i in 0 until count) out[i] += from[i] + (to[i] - from[i]) * (steps[i] * step)
}

/** @param at of the first sample in [input], which has as many as the [filter] before it */
private fun convolve(input: FloatArray, at: Int, filter: FloatArray, out: FloatArray, count: Int) {
    out.fill(0f, 0, count)
    for (n in filter.indices step 4) {
        val a = filter[n]
        val b = filter[n + 1]
        val c = filter[n + 2]
        val d = filter[n + 3]
        val at0 = at - n
        val at1 = at - n - 1
        val at2 = at - n - 2
        val at3 = at - n - 3
        for (i in 0 until count) out[i] += input[at0 + i] * a + input[at1 + i] * b + input[at2 + i] * c + input[at3 + i] * d
    }
}

/** Moves what [left] and [right] have in common to [center]. */
private fun separate(
    left: FloatArray, right: FloatArray, center: FloatArray, mono: FloatArray, amount: Float, amountStep: Float, count: Int
) {
    val steps = Steps
    for (i in 0 until count) {
        val l = left[i]
        val r = right[i]
        val middle = (l + r) * 0.5f
        val common = middle * (amount + amountStep * steps[i])
        mono[i] = middle
        center[i] = common * 1.4142135f
        left[i] = l - common
        right[i] = r - common
    }
}

private fun filter(input: FloatArray, at: Int, taps: FloatArray, out: FloatArray, count: Int) {
    val a = taps[0]
    val b = taps[1]
    val c = taps[2]
    val d = taps[3]
    val e = taps[4]
    val at1 = at - 1
    val at2 = at - 2
    val at3 = at - 3
    val at4 = at - 4
    for (i in 0 until count) {
        out[i] = input[at + i] * a + input[at1 + i] * b + input[at2 + i] * c + input[at3 + i] * d + input[at4 + i] * e
    }
}

private fun addDirect(
    samples: FloatArray, brightness: Float, brightnessStep: Float, direct: FloatArray, bright: FloatArray, count: Int
) {
    val steps = Steps
    for (i in 0 until count) {
        val sample = samples[i]
        direct[i] += sample
        bright[i] += sample * (brightness + brightnessStep * steps[i])
    }
}

/** Cubic interpolation of a single sample. */
private fun interpolate(line: FloatArray, at: Int, delay: Float): Float {
    val whole = delay.toInt()
    val f = delay - whole
    val a = line[at - whole + 1]
    val b = line[at - whole]
    val c = line[at - whole - 1]
    val d = line[at - whole - 2]
    return b + f * 0.5f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)))
}

/** The same for a delay that changes, as long as its whole part doesn't. */
private fun interpolate(
    line: FloatArray, at: Int, fraction: Float, fractionStep: Float, gain: Float, out: FloatArray, from: Int, to: Int
) {
    val steps = Steps
    val before = at - 1
    val before2 = at - 2
    val after = at + 1
    for (i in from until to) {
        val f = fraction + fractionStep * steps[i]
        val a = line[after + i]
        val b = line[at + i]
        val c = line[before + i]
        val d = line[before2 + i]
        out[i] = (b + f * 0.5f * (c - a + f * (a * 2f - b * 5f + c * 4f - d + f * ((b - c) * 3f + d - a)))) * gain
    }
}

/** The part of the head shadow filter that depends on the direction. */
private fun applyShadow(
    samples: FloatArray, previous: Float, beta: Float, shadow: Float, shadowStep: Float, out: FloatArray, count: Int
) {
    val steps = Steps
    val first = shadow + shadowStep
    out[0] = samples[0] * (beta + first) + previous * (beta - first)
    // this array doesn't change here, so what comes before can be read at another position
    for (i in 1 until count) out[i] = samples[i - 1]
    for (i in 1 until count) {
        val current = shadow + shadowStep * steps[i]
        out[i] = samples[i] * (beta + current) + out[i] * (beta - current)
    }
}

/** Four reflections, each one between two samples. */
private fun addReflections(line: FloatArray, positions: IntArray, taps: FloatArray, out: FloatArray, count: Int) {
    val a = positions[0]
    val b = positions[1]
    val c = positions[2]
    val d = positions[3]
    val a1 = a - 1
    val b1 = b - 1
    val c1 = c - 1
    val d1 = d - 1
    val gainA = taps[0]
    val gainA1 = taps[1]
    val gainB = taps[2]
    val gainB1 = taps[3]
    val gainC = taps[4]
    val gainC1 = taps[5]
    val gainD = taps[6]
    val gainD1 = taps[7]
    for (i in 0 until count) {
        out[i] += line[a + i] * gainA + line[a1 + i] * gainA1 + line[b + i] * gainB + line[b1 + i] * gainB1 +
            line[c + i] * gainC + line[c1 + i] * gainC1 + line[d + i] * gainD + line[d1 + i] * gainD1
    }
}

private fun addMovingReflection(
    line: FloatArray, at: Int, fraction: Float, fractionStep: Float, gain: Float, gainStep: Float,
    out: FloatArray, from: Int, to: Int
) {
    val steps = Steps
    val before = at - 1
    for (i in from until to) {
        val step = steps[i]
        val near = line[at + i]
        out[i] += (gain + gainStep * step) * (near + (fraction + fractionStep * step) * (line[before + i] - near))
    }
}

/** A different mix for each ear, and a Householder matrix for the feedback, which keeps the energy. */
private fun mix(
    a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, left: FloatArray, right: FloatArray, sums: FloatArray, count: Int
) {
    for (i in 0 until count) {
        val outer = a[i] - d[i]
        val inner = b[i] - c[i]
        left[i] += outer - inner
        right[i] += outer + inner
        sums[i] = (a[i] + d[i] + (b[i] + c[i])) * 0.5f
    }
}

private fun feed(samples: FloatArray, sums: FloatArray, room: FloatArray, gain: Float, count: Int) {
    for (i in 0 until count) samples[i] = room[i] + (samples[i] - sums[i]) * gain
}
