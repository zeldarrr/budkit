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

import me.kavishdevar.librepods.guide.Beacon
import me.kavishdevar.librepods.guide.Guide
import me.kavishdevar.librepods.guide.HeadingTracker
import me.kavishdevar.librepods.guide.LatLon
import me.kavishdevar.librepods.guide.Phrase
import me.kavishdevar.librepods.guide.Route
import me.kavishdevar.librepods.guide.RouteTracker
import me.kavishdevar.librepods.guide.StepDetector
import me.kavishdevar.librepods.guide.turnBetween
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class GuideTest {
    private val start = LatLon(48.8584, 2.2945)

    /** 200 m to the north, 150 m to the east, 10 m to the north, 120 m to the east, then 180 m to the south. */
    private fun route(): Route {
        val points = mutableListOf(start)
        for ((bearing, distance) in listOf(0f to 200f, 90f to 150f, 0f to 10f, 90f to 120f, 180f to 180f)) {
            points += points.last().moved(bearing, distance)
        }
        return Route(points, listOf(0 to "A", 1 to "B", 2 to null, 3 to "C", 4 to "D", 5 to null))
    }

    @Test
    fun geometry() {
        val east = start.moved(90f, 300f)
        assertEquals(300f, start.distanceTo(east), 0.5f)
        assertEquals(90f, start.bearingTo(east), 0.1f)
        assertEquals(20f, turnBetween(350f, 10f), 0.001f)
        assertEquals(-170f, turnBetween(180f, 10f), 0.001f)
    }

    @Test
    fun turnsOfARoute() {
        val turns = route().turns
        assertEquals("$turns", "B", turns.first().street)
        assertEquals(90f, turns.first().angle, 2f)
        assertEquals(200f, turns.first().at, 1f)
        assertEquals("D", turns.last().street)
        assertEquals(90f, turns.last().angle, 2f)
    }

    /** Following the route with bad locations: each turn is announced once, in order, close to where it is. */
    @Test
    fun walkWithBadLocations() {
        for (seed in 0 until 40L) {
            val said = walk(seed, noise = 12f, reported = 15f)
            val nows = said.filter { it.second is Phrase.Now }
            assertTrue("seed $seed: $said", said.first().second is Phrase.Start)
            assertTrue("seed $seed: $said", said.last().second is Phrase.Arrived)
            assertEquals("seed $seed: $said", said.count { it.second is Phrase.Arrived }, 1)
            assertFalse("seed $seed: $said", said.any { it.second is Phrase.WrongWay || it.second is Phrase.NewRoute })
            assertEquals("seed $seed: $said", "B", (nows.first().second as Phrase.Now).turn.street)
            assertTrue("seed $seed: said at ${nows.first().first}", nows.first().first in 172f..212f)
            val last = nows.last()
            val lastTurn = (last.second as Phrase.Now).let { it.next ?: it.turn }
            assertEquals("seed $seed: $said", "D", lastTurn.street)
            assertTrue("seed $seed: said at ${last.first}", last.first in 450f..492f)
        }
    }

    /** The location disappears for 100 m, on both sides of a turn: the steps are enough. */
    @Test
    fun walkWithoutLocation() {
        for (seed in 0 until 20L) {
            val said = walk(seed, noise = 6f, reported = 8f, lost = 150f..250f)
            val turn = said.first { it.second is Phrase.Now }
            assertTrue("seed $seed: said at ${turn.first}, $said", turn.first in 165f..225f)
            assertTrue("seed $seed: $said", said.any { it.second is Phrase.Inaccurate })
            assertTrue("seed $seed: $said", said.last().second is Phrase.Arrived)
        }
    }

    /** @return what was said, with how far along the route the user really was */
    private fun walk(seed: Long, noise: Float, reported: Float, lost: ClosedFloatingPointRange<Float>? = null): List<Pair<Float, Phrase>> {
        val random = Random(seed)
        val route = route()
        val guide = Guide(route.end, route)
        val said = mutableListOf<Pair<Float, Phrase>>()
        var along = 0f
        var time = 0f
        // locations are wrong in the same direction for a while
        var east = 0f
        var north = 0f
        var steps = 0f
        while (time < 1_200 && !guide.isArrived) {
            time += 0.2f
            along = minOf(along + 1.35f * 0.2f, route.length)
            val heading = route.bearingAt(along) + 15 * random.nextGaussian().toFloat()
            steps += 0.2f * 1.9f
            if (steps >= 1) {
                steps -= 1
                guide.onWalked(0.7f, heading)
            }
            if ((time * 5).toInt() % 5 == 0) {
                east += (-0.1f * east) + noise * 0.4f * random.nextGaussian().toFloat()
                north += (-0.1f * north) + noise * 0.4f * random.nextGaussian().toFloat()
                if (lost == null || along !in lost) {
                    guide.onFix(route.pointAt(along).moved(90f, east).moved(0f, north), reported, time)
                }
            }
            guide.next(time, heading)?.let { said += along to it }
        }
        return said
    }

    @Test
    fun wrongWay() {
        val route = route()
        val guide = Guide(route.end, route)
        var time = 0f
        val said = mutableListOf<Phrase>()
        fun step(along: Float, heading: Float) {
            time += 1
            guide.onFix(route.pointAt(along), 5f, time)
            guide.next(time, heading)?.let { said += it }
        }
        for (i in 0..80) step(i * 1.3f, 0f)
        assertFalse(said.any { it is Phrase.WrongWay })
        for (i in 0..40) step(104 - i * 1.3f, 180f)
        assertTrue("$said", said.any { it is Phrase.WrongWay })
    }

    @Test
    fun anotherStreet() {
        val route = route()
        val tracker = RouteTracker(route)
        for (i in 0..30) tracker.onFix(route.pointAt(i * 1.3f), 8f)
        assertFalse(tracker.isOffRoute)
        // to the west instead of the north
        val corner = route.pointAt(39f)
        for (i in 0..50) tracker.onFix(corner.moved(270f, i * 1.3f), 8f)
        assertTrue(tracker.isOffRoute)
    }

    @Test
    fun straightToTheDestination() {
        val destination = start.moved(45f, 350f)
        val guide = Guide(destination, null)
        val said = mutableListOf<Phrase>()
        var time = 0f
        for (i in 0..300) {
            time += 1
            guide.onFix(start.moved(45f, i * 1.3f), 6f, time)
            guide.next(time, 0f)?.let { said += it }
            if (guide.isArrived) break
        }
        assertEquals(Phrase.Start(350, 45f).distance, (said.first() as Phrase.Start).distance)
        assertEquals(45f, (said.first() as Phrase.Start).angle!!, 1f)
        assertTrue("$said", said.count { it is Phrase.Remaining } in 2..3)
        assertTrue("$said", said.last() is Phrase.Arrived)
    }

    @Test
    fun beaconStaysQuietWhenLost() {
        val route = route()
        val guide = Guide(route.end, null)
        guide.onFix(start, 10f, 0f)
        guide.next(0.1f, 0f)
        assertEquals(Beacon.OFTEN, guide.beacon(1f, 80f))
        assertEquals(Beacon.RARE, guide.beacon(1f, 5f))
        assertEquals(Beacon.SILENT, guide.beacon(1f, null))
        assertEquals(Beacon.SILENT, guide.beacon(60f, 80f))
    }

    /** The head faces 40° away from the zero of AirPods, which nothing tells. */
    @Test
    fun headingFromWalking() {
        val tracker = HeadingTracker()
        assertNull(tracker.heading)
        val random = Random(1)
        fun walk(course: Float, seconds: Int, zero: Float) = repeat(seconds) {
            repeat(50) { tracker.onHead(course + zero + 6 * random.nextGaussian().toFloat(), hasRestarted = false, elapsed = 0.02f) }
            tracker.onCourse(course + 12 * random.nextGaussian().toFloat())
        }
        walk(course = 10f, seconds = 20, zero = 40f)
        assertNotNull(tracker.heading)
        assertEquals(0f, turnBetween(10f, tracker.heading!!), 14f)

        // turning the head doesn't change where the north is
        repeat(100) { tracker.onHead(10f + 40 + 70, hasRestarted = false, elapsed = 0.02f) }
        tracker.onCourse(10f)
        assertEquals(80f, tracker.heading!!, 16f)

        // the other bud takes over
        tracker.onHead(-20f, hasRestarted = true, elapsed = 0.02f)
        assertEquals(80f, tracker.heading!!, 16f)

        walk(course = 100f, seconds = 30, zero = -130f)
        assertEquals(0f, turnBetween(100f, tracker.heading!!), 14f)
    }

    @Test
    fun steps() {
        val detector = StepDetector()
        // 2 steps per second for 30 s
        val walking = (0 until 1_500).count { detector.add(0.2f * sin(2 * PI.toFloat() * 2 * it / 50), 0.02f) }
        assertTrue("$walking steps", abs(walking - 60) <= 2)
        val random = Random(2)
        val still = StepDetector()
        assertEquals(0, (0 until 1_500).count { still.add(0.01f * random.nextGaussian().toFloat(), 0.02f) })
    }
}
