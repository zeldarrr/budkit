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

package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.BinauralRenderer
import me.kavishdevar.librepods.audio.ListeningEnhancer
import me.kavishdevar.librepods.core.data.SpatialProfile
import me.kavishdevar.librepods.guide.GuideSounds
import me.kavishdevar.librepods.guide.LatLon
import me.kavishdevar.librepods.guide.Routes
import me.kavishdevar.librepods.guide.SharedPlace
import me.kavishdevar.librepods.tools.HeadMouse
import me.kavishdevar.librepods.tools.HeadPointer
import me.kavishdevar.librepods.tools.MouseReport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class ToolsTest {
    private val degrees = PI.toFloat() / 180

    /** @return right, down and notches after [seconds] with the same movement, in degrees per second */
    private fun HeadPointer.turn(right: Float, down: Float, seconds: Float, tilt: Float = 0f): IntArray {
        val total = IntArray(3)
        repeat((seconds * 50).toInt()) {
            add(up = -down * degrees, left = -right * degrees, tilt = tilt, elapsed = 0.02f)
            repeat(2) { take().forEachIndexed { index, value -> total[index] += value } }
        }
        repeat(30) { take().forEachIndexed { index, value -> total[index] += value } }
        return total
    }

    @Test
    fun pointerFollowsTheHead() {
        val (right, down, wheel) = HeadPointer().turn(right = 60f, down = 0f, seconds = 0.5f)
        assertTrue("$right", right in 900..1_900)
        assertEquals(0, down)
        assertEquals(0, wheel)
        assertTrue(HeadPointer().turn(right = -60f, down = 0f, seconds = 0.5f)[0] < -900)
        assertTrue(HeadPointer().turn(right = 0f, down = 30f, seconds = 0.5f)[1] > 200)
        assertTrue(HeadPointer().turn(right = 0f, down = -30f, seconds = 0.5f)[1] < -200)
    }

    @Test
    fun slowIsPrecise() {
        // the same angle moves the pointer less when it's done slowly
        val slow = HeadPointer().turn(right = 5f, down = 0f, seconds = 2f)[0]
        val fast = HeadPointer().turn(right = 80f, down = 0f, seconds = 0.125f)[0]
        assertTrue("$slow and $fast", slow > 80 && fast > 1.5 * slow)
    }

    @Test
    fun stillHeadsDontMoveIt() {
        val pointer = HeadPointer()
        val random = Random(4)
        val total = IntArray(3)
        repeat(50 * 60) {
            // breathing and the noise of the sensor
            pointer.add((random.nextFloat() - 0.5f) * 0.02f, (random.nextFloat() - 0.5f) * 0.02f, 3f, 0.02f)
            pointer.take().forEachIndexed { index, value -> total[index] += value }
        }
        assertArrayEquals(intArrayOf(0, 0, 0), total)
    }

    @Test
    fun leaningScrolls() {
        val pointer = HeadPointer()
        pointer.turn(0f, 0f, 0.5f, tilt = 4f) // that's how this head usually is
        val down = pointer.turn(right = 20f, down = 0f, seconds = 1f, tilt = 24f)
        assertTrue("${down[2]}", down[2] in -8..-3)
        assertEquals(0, down[0])
        assertTrue(pointer.turn(0f, 0f, 1f, tilt = -20f)[2] > 3)
        assertEquals(0, pointer.turn(0f, 0f, 1f, tilt = 10f)[2])
    }

    @Test
    fun tiltOfTheHead() {
        // x to the right ear, y forward, z up: turning around y moves the right ear down
        assertEquals(20f, HeadMouse.tiltToTheRight(floatArrayOf(0f, 20 * degrees, 0f, 0f, 0f, 0f)), 0.1f)
        assertEquals(-20f, HeadMouse.tiltToTheRight(floatArrayOf(0f, -20 * degrees, 0f, 0f, 0f, 0f)), 0.1f)
        assertEquals(0f, HeadMouse.tiltToTheRight(floatArrayOf(0f, 0f, 70 * degrees, 0f, 0f, 0f)), 0.1f)
        assertEquals(0f, HeadMouse.tiltToTheRight(floatArrayOf(-30 * degrees, 0f, 0f, 0f, 0f, 0f)), 0.1f)
    }

    @Test
    fun mouseReport() {
        assertArrayEquals(byteArrayOf(1, 0x2C, 1, 0xFF.toByte(), 0xFF.toByte(), 0xFE.toByte()), MouseReport.of(MouseReport.LEFT, 300, -1, -2))
        // what the descriptor announces: 8 bits of buttons, 2 times 16 bits, and the wheel
        assertEquals(6, MouseReport.of(0).size)
    }

    private fun level(samples: FloatArray, from: Int): Float {
        var sum = 0.0
        for (i in from until samples.size) sum += samples[i] * samples[i]
        return (10 * log10(sum / (samples.size - from) + 1e-12)).toFloat()
    }

    private fun enhanced(decibels: Float, boost: Float): FloatArray {
        val enhancer = ListeningEnhancer(48_000).apply { this.boost = boost }
        val amplitude = sqrt(2f) * Math.pow(10.0, decibels / 20.0).toFloat()
        val samples = FloatArray(48_000 * 2) { amplitude * sin(2 * PI.toFloat() * 500 * it / 48_000) }
        val block = FloatArray(480)
        for (start in samples.indices step 480) {
            samples.copyInto(block, 0, start, start + 480)
            enhancer.process(block, 480)
            block.copyInto(samples, start)
        }
        return samples
    }

    @Test
    fun quietVoicesAreAmplifiedAndLoudOnesAreNot() {
        for (boost in listOf(20f, 32f, 42f)) {
            val quiet = level(enhanced(-66f, boost), 48_000) + 66
            assertTrue("$boost dB: $quiet", abs(quiet - boost) < 2)
            val shout = enhanced(-3f, boost)
            assertTrue("$boost dB: ${level(shout, 48_000)}", level(shout, 48_000) < -12)
            assertTrue(shout.all { abs(it) <= ListeningEnhancer.CEILING })
        }
        // someone at one meter, then at the other end of the room. Music is around -18 dB
        for ((voice, boost) in listOf(-52f to 32f, -62f to 42f)) {
            val heard = level(enhanced(voice, boost), 48_000)
            assertTrue("$voice dB: $heard", heard in -24f..-14f)
        }
        // a door that slams after a silence
        val enhancer = ListeningEnhancer(48_000).apply { boost = 42f }
        val silence = FloatArray(48_000)
        enhancer.process(silence, silence.size)
        val bang = FloatArray(4_800) { if (it % 2 == 0) 1f else -1f }
        assertTrue(enhancer.process(bang, bang.size) <= ListeningEnhancer.CEILING)
        // the noise of the microphone in a silent room
        val noise = level(enhanced(-90f, 42f), 48_000)
        assertTrue("$noise", noise < -50)
    }

    @Test
    fun sharedPlaces() {
        val tower = LatLon(48.8584, 2.2945)
        fun position(text: String) = SharedPlace.of(text)?.position
        assertEquals(tower, position("geo:48.8584,2.2945"))
        assertEquals(tower, position("geo:48.8584,2.2945?z=17"))
        assertEquals(SharedPlace(tower, "Tour Eiffel"), SharedPlace.of("geo:0,0?q=48.8584,2.2945(Tour+Eiffel)"))
        assertEquals(SharedPlace(tower, "Tour Eiffel"), SharedPlace.of("geo:48.8584,2.2945?q=Tour%20Eiffel"))
        assertEquals(SharedPlace(null, "Tour Eiffel, Paris"), SharedPlace.of("geo:0,0?q=Tour%20Eiffel%2C%20Paris"))
        assertEquals(tower, position("https://maps.google.com/?q=48.8584,2.2945"))
        assertEquals(tower, position("https://www.google.com/maps/place/Tour+Eiffel/@48.8,2.2,17z/data=!3m1!4b1!3d48.8584!4d2.2945"))
        assertEquals(tower, position("https://www.openstreetmap.org/?mlat=48.8584&mlon=2.2945#map=17/48.1/2.1"))
        assertEquals(tower, position("48.8584, 2.2945"))
        assertEquals(SharedPlace(null, "Tour Eiffel Avenue Gustave Eiffel"), SharedPlace.of("Tour Eiffel\nAvenue Gustave Eiffel\nhttps://maps.app.goo.gl/abc"))
        assertEquals(SharedPlace(null, "12, 14 rue de Rivoli"), SharedPlace.of("12, 14 rue de Rivoli"))
        assertNull(SharedPlace.of("https://maps.app.goo.gl/abc"))
        assertNull(SharedPlace.of("  "))
    }

    @Test
    fun routeFromTheServer() {
        val start = LatLon(48.8584, 2.2945)
        val corner = start.moved(0f, 120f)
        val end = corner.moved(90f, 80f)
        val shape = encode(listOf(start, corner, end))
        assertEquals(start.latitude, Routes.decode(shape)[0].latitude, 1e-6)
        val route = Routes.parse(
            """{"trip":{"legs":[{"shape":${org.json.JSONObject.quote(shape)},"maneuvers":[
                {"type":1,"begin_shape_index":0},
                {"type":10,"begin_shape_index":1,"street_names":["Rue Cler","D 5"]},
                {"type":4,"begin_shape_index":2}]}]}}"""
        )!!
        assertEquals(200f, route.length, 1f)
        assertEquals(1, route.turns.size)
        assertEquals("Rue Cler", route.turns[0].street)
        assertNull(Routes.parse("""{"error":"no path"}"""))
        assertNull(Routes.parse("<html>"))
        org.json.JSONObject(Routes.request(start, end))
    }

    private fun encode(points: List<LatLon>): String = buildString {
        fun add(value: Int) {
            var rest = if (value < 0) (value shl 1).inv() else value shl 1
            while (rest >= 0x20) {
                append(((rest and 0x1F or 0x20) + 63).toChar())
                rest = rest shr 5
            }
            append((rest + 63).toChar())
        }
        var latitude = 0
        var longitude = 0
        for (point in points) {
            val y = Math.round(point.latitude * 1e6).toInt()
            val x = Math.round(point.longitude * 1e6).toInt()
            add(y - latitude)
            add(x - longitude)
            latitude = y
            longitude = x
        }
    }

    @Test
    fun speechFile() {
        val samples = ShortArray(22_050) { (8_000 * sin(2 * PI * 440 * it / 22_050)).toInt().toShort() }
        val bytes = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(22_050).putInt(44_100).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(samples.size * 2)
        samples.forEach { bytes.putShort(it) }
        val file = File.createTempFile("speech", ".wav")
        try {
            file.writeBytes(bytes.array())
            val read = GuideSounds.readWav(file)
            assertEquals(48_000, read.size.toFloat().toInt(), 5)
            assertEquals(8_000 / 32_768f, read.max(), 0.01f)
        } finally {
            file.delete()
        }
    }

    private fun assertEquals(expected: Int, actual: Int, tolerance: Int) = assertTrue("$actual", abs(expected - actual) <= tolerance)

    /** "To the right" is heard from the right. */
    @Test
    fun sidesOfTheGuide() {
        for (azimuth in listOf(75f, -75f, 30f, -30f)) {
            val mono = GuideSounds.turn
            val input = ShortArray(mono.size / 480 * 960) { (mono[it / 2] * 32767).toInt().toShort() }
            val output = ShortArray(input.size)
            val half = azimuth * PI.toFloat() / 360
            BinauralRenderer(48_000, SpatialProfile(room = GuideSounds.ROOM)).process(input, output, input.size / 2, floatArrayOf(0f, 0f, sin(half), cos(half)))
            val left = output.filterIndexed { index, _ -> index % 2 == 0 }.sumOf { it.toDouble() * it }
            val right = output.filterIndexed { index, _ -> index % 2 == 1 }.sumOf { it.toDouble() * it }
            assertTrue("$azimuth: $left, $right", (if (azimuth > 0) right / left else left / right) > if (abs(azimuth) > 45) 1.4 else 1.1)
        }
    }

    @Test
    fun guideSoundsAreNotLoud() {
        for (sound in listOf(GuideSounds.aligned, GuideSounds.turn, GuideSounds.arrived)) {
            assertTrue(sound.maxOf { abs(it) } in 0.2f..0.31f)
            assertTrue(abs(sound.last()) < 0.01f)
        }
    }
}
