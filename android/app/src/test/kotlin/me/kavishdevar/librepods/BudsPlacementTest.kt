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

import me.kavishdevar.librepods.core.bluetooth.ble.BudsPlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudsPlacementTest {
    @Test
    fun bothInTheCase() {
        for (status in listOf(0x55, 0x75)) {
            val open = BudsPlacement(status = status, lid = 0x31)
            assertTrue(open.isLeftInCase && open.isRightInCase)
            assertFalse(open.isLeftInEar || open.isRightInEar)
            assertTrue(open.isLidOpen)
            assertFalse(BudsPlacement(status = status, lid = 0x39).isLidOpen)
        }
    }

    @Test
    fun bothWorn() {
        for (status in listOf(0x2B, 0x0B)) {
            val placement = BudsPlacement(status = status, lid = 0x00)
            assertTrue(placement.isLeftInEar && placement.isRightInEar)
            assertFalse(placement.isLeftInCase || placement.isRightInCase)
            // the lid says nothing when they're out of the case
            assertFalse(placement.isLidOpen)
        }
    }

    @Test
    fun oneInTheCase() {
        // the left one is primary and out of the case
        val placement = BudsPlacement(status = 0x31, lid = 0x11)
        assertEquals(false to true, placement.isLeftInCase to placement.isRightInCase)
        assertTrue(placement.isLidOpen)
    }

    @Test
    fun onTheDesk() {
        // AirPods Pro 3, received while they were lying next to the phone
        val placement = BudsPlacement(status = 0x01, lid = 0x10)
        assertFalse(placement.isLeftInCase || placement.isRightInCase || placement.isLeftInEar || placement.isRightInEar)
        assertFalse(placement.isLidOpen)
    }
}
