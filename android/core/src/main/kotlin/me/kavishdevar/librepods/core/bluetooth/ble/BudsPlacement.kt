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

package me.kavishdevar.librepods.core.bluetooth.ble

/**
 * Where the buds are, from the bytes that they advertise without encryption. One of them, the primary bud, sends it for
 * both.
 *
 * @param status the byte that follows the model
 * @param lid the byte that follows the battery
 */
class BudsPlacement(status: Int, private val lid: Int) {
    val isPrimaryLeft = status and 0x20 != 0

    private val isPrimaryInCase = status and 0x40 != 0
    private val isOneInCase = status and 0x10 != 0
    private val areBothInCase = status and 0x04 != 0
    private val isOtherInCase = areBothInCase || (isOneInCase && !isPrimaryInCase)

    // which one is first depends on the case
    private val isLeftFirst = isPrimaryLeft xor isPrimaryInCase

    val isLeftInEar = status and (if (isLeftFirst) 0x08 else 0x02) != 0
    val isRightInEar = status and (if (isLeftFirst) 0x02 else 0x08) != 0

    val isLeftInCase = !isLeftInEar && (if (isPrimaryLeft) isPrimaryInCase else isOtherInCase)
    val isRightInCase = !isRightInEar && (if (isPrimaryLeft) isOtherInCase else isPrimaryInCase)

    /** The buds only know about the lid while they are in the case: otherwise, it's never open. */
    val isLidOpen = lid and 0x08 == 0 && (isLeftInCase || isRightInCase)
}
