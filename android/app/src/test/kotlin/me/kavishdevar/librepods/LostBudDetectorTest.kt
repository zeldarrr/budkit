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

import me.kavishdevar.librepods.findmy.BudPlace
import me.kavishdevar.librepods.findmy.BudPlace.CASE
import me.kavishdevar.librepods.findmy.BudPlace.OUT
import me.kavishdevar.librepods.findmy.BudPlace.UNREACHABLE
import me.kavishdevar.librepods.findmy.BudPlace.WORN
import me.kavishdevar.librepods.findmy.BudPlaces
import me.kavishdevar.librepods.findmy.BudSide
import me.kavishdevar.librepods.findmy.LostBudDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LostBudDetectorTest {
    private val detector = LostBudDetector()

    private fun update(left: BudPlace, right: BudPlace) = detector.update(BudPlaces(left, right))

    @Test
    fun fallsWhileWalking() {
        update(WORN, WORN)
        update(OUT, WORN)
        assertEquals(listOf(BudSide.LEFT), detector.justRemoved)
        assertNull(detector.missing)

        update(UNREACHABLE, WORN)
        assertEquals(emptyList<BudSide>(), detector.justRemoved)
        assertEquals(BudSide.LEFT, detector.missing)

        // only once
        detector.report(BudSide.LEFT)
        update(UNREACHABLE, WORN)
        assertNull(detector.missing)

        update(OUT, WORN)
        assertEquals(listOf(BudSide.LEFT), detector.found)
        update(OUT, WORN)
        assertEquals(emptyList<BudSide>(), detector.found)
    }

    @Test
    fun putAwayInTheCase() {
        update(WORN, WORN)
        update(OUT, WORN)
        update(CASE, WORN)
        // the lid is closed
        update(UNREACHABLE, WORN)
        assertNull(detector.missing)
    }

    @Test
    fun leftAtHomeOnPurpose() {
        // the other one was never worn
        update(CASE, WORN)
        update(UNREACHABLE, WORN)
        assertNull(detector.missing)
    }

    @Test
    fun nobodyWearsThem() {
        update(WORN, WORN)
        update(OUT, OUT)
        assertEquals(emptyList<BudSide>(), detector.justRemoved)
        update(UNREACHABLE, OUT)
        assertNull(detector.missing)
    }

    @Test
    fun backBeforeTheAlert() {
        update(WORN, WORN)
        update(WORN, UNREACHABLE)
        assertEquals(BudSide.RIGHT, detector.missing)
        update(WORN, WORN)
        assertNull(detector.missing)
        assertEquals(emptyList<BudSide>(), detector.found)
    }
}
