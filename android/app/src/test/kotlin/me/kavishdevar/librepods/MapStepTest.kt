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
import me.kavishdevar.librepods.guide.MapStep
import me.kavishdevar.librepods.guide.StepGuide
import me.kavishdevar.librepods.guide.StreetDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MapStepTest {
    private fun check(distance: Float?, side: Float?, instruction: String, vararg lines: String) {
        val step = MapStep.of(lines.toList())!!
        assertEquals(lines[0], instruction, step.instruction)
        if (distance == null) assertNull(lines[0], step.distance) else assertEquals(lines[0], distance, step.distance!!, 0.6f)
        if (side == null) assertNull("${lines[0]}: ${step.side}", step.side) else assertEquals(lines[0], side, step.side ?: Float.NaN, 0.1f)
    }

    @Test
    fun notifications() {
        // "In %1 · %2" and its translations are how Vela writes them
        check(40f, 85f, "Tourner à droite sur Rue Cler", "Dans 40 m · Tourner à droite sur Rue Cler", "6 min · 450 m · Arrivée 14:05")
        check(1_200f, -85f, "Tourner à gauche", "Dans 1,2 km · Tourner à gauche")
        check(1_200f, -85f, "Turn left onto Elm Street", "In 1.2 km · Turn left onto Elm Street")
        check(45.7f, 85f, "Turn right onto Left Bank Road", "In 150 ft · Turn right onto Left Bank Road")
        check(30f, -40f, "Serrer à gauche", "Dans 30\u00A0m · Serrer à gauche")
        check(null, 85f, "Tourner à droite sur Rue Cler", "Tourner à droite sur Rue Cler", "6 min · 450 m · Arrivée 14:05")
        // others only have the distance in the title
        check(200f, 85f, "Tournez à droite sur Rue de Grenelle", "200 m", "Tournez à droite sur Rue de Grenelle", "10 min · 1,2 km")
        check(200f, 40f, "Slight right toward Main St", "200 m - Slight right toward Main St")
        check(1_250f, 0f, "Continue straight", "1 250 m – Continue straight")
        check(90f, 85f, "Turn right", "Turn right", "90 m")
        check(60f, 85f, "Rechts abbiegen auf Linksstraße", "In 60 m · Rechts abbiegen auf Linksstraße")
    }

    @Test
    fun sides() {
        fun side(text: String) = MapStep.of(listOf(text))!!.side
        assertEquals(180f, side("Faire demi-tour"))
        assertEquals(180f, side("Make a U-turn at Rue Cler"))
        assertEquals(120f, side("Tourner franchement à droite"))
        assertEquals(40f, side("Tournez légèrement à droite vers Avenue de la Motte"))
        assertEquals(85f, side("Restez sur la droite"))
        assertEquals(-40f, side("Keep on the left"))
        assertEquals(0f, side("Continuer tout droit"))
        // not a side: these are names, or nothing tells
        assertEquals(0f, side("Continuer sur Quai de la Rive Gauche"))
        assertNull(side("Rue de la Paix"))
        assertNull(side("Au rond-point, prendre la 2e sortie"))
        assertNull(side("Navigation en cours"))
        assertNull(MapStep.of(emptyList()))
        assertNull(MapStep.of(listOf("40 m")))
    }

    @Test
    fun arrivals() {
        for (text in listOf("Arrivé", "Arrived", "Vous êtes arrivé", "You've arrived", "Vous êtes arrivé à destination.")) {
            assertTrue(text, MapStep.of(listOf(text, ""))!!.isArrival)
        }
        assertTrue(!MapStep.of(listOf("Dans 40 m · Arriver à votre destination"))!!.isArrival)
    }

    /** An arrow that starts at the bottom, and turns to [side] half way up. */
    private fun arrow(side: Int, size: Int = 64): FloatArray {
        val pixels = FloatArray(size * size)
        fun fill(columns: IntRange, rows: IntRange) {
            for (y in rows) for (x in columns) if (x in 0 until size && y in 0 until size) pixels[y * size + x] = 1f
        }
        val stem = if (side == 0) 32 else 32 - side * 12
        fill(stem - 3..stem + 3, 20..58)
        if (side == 0) for (i in 0..12) fill(32 - i..32 + i, 6 + i..6 + i)
        else {
            fill(if (side > 0) stem..stem + 24 else stem - 24..stem, 17..23)
            for (i in 0..10) fill((stem + side * (36 - i)).let { it..it }, 20 - i..20 + i)
        }
        return pixels
    }

    @Test
    fun arrows() {
        assertEquals(85f, MapStep.sideOf(arrow(1), 64))
        assertEquals(-85f, MapStep.sideOf(arrow(-1), 64))
        assertEquals(0f, MapStep.sideOf(arrow(0), 64))
        assertNull(MapStep.sideOf(FloatArray(64 * 64), 64))
        assertEquals(85f, MapStep.of(listOf("40 m · Rue Cler"), MapStep.sideOf(arrow(1), 64))!!.side)
    }

    /** What is heard on the way, as a map app updates its notification. */
    @Test
    fun aWholeWay() {
        val guide = StepGuide()
        val heard = mutableListOf<String>()
        var now = 0f
        fun walk(instruction: String, from: Int) {
            for (distance in from downTo 0 step 10) {
                // the last meters aren't always told
                val title = if (distance == 0) instruction else "Dans $distance m · $instruction"
                val cue = guide.onStep(MapStep.of(listOf(title))!!, now)
                if (cue != null) heard += "$distance " + when (cue) {
                    is StepGuide.Cue.Turn -> if (cue.isNow) "NOW ${cue.side}" else "SOON ${cue.side}"
                    is StepGuide.Cue.Straight -> "STRAIGHT"
                    StepGuide.Cue.Arrived -> "ARRIVED"
                }
                if (distance > 50) assertEquals(Beacon.SILENT, guide.beacon(now))
                if (distance <= 10 && "Tourner" in instruction) assertEquals(Beacon.OFTEN, guide.beacon(now))
                now += 7
            }
        }
        walk("Tourner à droite sur Rue Cler", 200)
        walk("Tourner à gauche", 120)
        walk("Tourner à gauche", 30) // the same text again, right after
        walk("Continuer sur Rue de Grenelle", 0)
        heard += "end " + guide.onStep(MapStep.of(listOf("Arrivé"))!!, now)!!.javaClass.simpleName
        assertNull(guide.onStep(MapStep.of(listOf("Arrivé"))!!, now))
        assertEquals(
            listOf("50 SOON 85.0", "10 NOW 85.0", "120 STRAIGHT", "50 SOON -85.0", "10 NOW -85.0", "30 SOON -85.0", "10 NOW -85.0",
                "0 STRAIGHT", "end Arrived"),
            heard
        )
    }

    @Test
    fun theSideFollowsTheHead() {
        val street = StreetDirection()
        repeat(500) { street.onHead(right = 170f, count = 1, elapsed = 0.02f) }
        assertEquals(85f, street.directionOf(85f), 1f)
        // looks at a window for a second while walking
        repeat(50) { street.onHead(right = -130f, count = 1, elapsed = 0.02f) }
        assertTrue("${street.directionOf(0f)}", street.directionOf(0f) < -40)
        repeat(1_000) { street.onHead(right = 170f, count = 1, elapsed = 0.02f) }

        // at the corner, turns to the right: the sound ends up in front
        street.isTurning = true
        repeat(100) { street.onHead(right = -105f, count = 1, elapsed = 0.02f) }
        assertEquals(0f, street.directionOf(85f), 2f)
        // the reports start again from another direction: nothing moved
        street.onHead(right = 20f, count = 2, elapsed = 0f)
        assertEquals(0f, street.directionOf(85f), 2f)
        assertTrue(abs(StreetDirection().directionOf(-85f) + 85f) < 0.1f)
    }
}
