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

package me.kavishdevar.librepods.appfunctions

import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.database.heartrate.HeartRateBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Instant

class RemoteControlTest {
    private data class FakeDevice(val id: String, val name: String, val isConnected: Boolean = false)

    private fun choose(devices: List<FakeDevice>, idOrName: String? = null) = chooseDevice(
        devices = devices,
        idOrName = idOrName,
        id = FakeDevice::id,
        name = FakeDevice::name,
        isConnected = FakeDevice::isConnected
    )

    private val pro = FakeDevice("aaaa", "AirPods Pro")
    private val max = FakeDevice("bbbb", "AirPods Max", isConnected = true)

    @Test
    fun usesTheConnectedDeviceByDefault() {
        assertEquals(max, choose(listOf(pro, max)))
        assertEquals(max, choose(listOf(pro, max), " "))
        assertEquals(pro, choose(listOf(pro)))
    }

    @Test
    fun findsDevicesByIdOrName() {
        assertEquals(pro, choose(listOf(pro, max), "AAAA"))
        assertEquals(pro, choose(listOf(pro, max), "airpods pro"))
        assertThrows(RemoteControlException.NotFound::class.java) { choose(listOf(pro, max), "cccc") }
    }

    @Test
    fun doesNotGuessBetweenDevices() {
        assertThrows(RemoteControlException.NotFound::class.java) { choose(emptyList()) }
        assertThrows(RemoteControlException.NotFound::class.java) { choose(listOf(pro, max.copy(isConnected = false))) }
        assertThrows(RemoteControlException.InvalidValue::class.java) {
            choose(listOf(pro, max.copy(name = pro.name)), pro.name)
        }
    }

    @Test
    fun deviceIdsHideTheAddress() {
        val id = deviceIdOf("AA:BB:CC:DD:EE:FF", "phone")
        assertEquals(8, id.length)
        assertEquals(id, deviceIdOf("AA:BB:CC:DD:EE:FF", "phone"))
        assertNotEquals(id, deviceIdOf("AA:BB:CC:DD:EE:FE", "phone"))
        assertNotEquals(id, deviceIdOf("AA:BB:CC:DD:EE:FF", "other phone"))
    }

    @Test
    fun parsesChoices() {
        assertEquals(NoiseControlMode.NOISE_CANCELLATION, parseChoice<NoiseControlMode>("noise cancellation", "mode"))
        assertEquals(NoiseControlMode.ADAPTIVE, parseChoice<NoiseControlMode>(" Adaptive ", "mode"))
        val error = assertThrows(RemoteControlException.InvalidValue::class.java) { parseChoice<BudSide>("top", "side") }
        assertEquals("`side` must be one of LEFT, RIGHT, BOTH.", error.message)
    }

    @Test
    fun listeningModesMatchTheProtocol() {
        assertEquals(listOf(1, 2, 3, 4), NoiseControlMode.entries.map { it.commandValue })
        assertEquals(NoiseControlMode.TRANSPARENCY, listeningModeOf(3))
        assertNull(listeningModeOf(0))
        assertNull(listeningModeOf(9))
    }

    @Test
    fun parsesTheCameraRemote() {
        assertNull(parseCameraRemote("off"))
        assertEquals(StemPressType.SINGLE_PRESS, parseCameraRemote("ONE_PRESS"))
        assertEquals(StemPressType.LONG_PRESS, parseCameraRemote("long press"))
        assertThrows(RemoteControlException.InvalidValue::class.java) { parseCameraRemote("DOUBLE") }
    }

    @Test
    fun checksNumbers() {
        assertEquals(100, requireRange(100, 0..100, "level"))
        assertThrows(RemoteControlException.InvalidValue::class.java) { requireRange(101, 0..100, "level") }
        assertThrows(RemoteControlException.InvalidValue::class.java) { requireRange(-1, 0..100, "level") }
        assertEquals(24, rangeOrDefault(0, 1..168, 24, "hours"))
        assertEquals(1, rangeOrDefault(1, 1..168, 24, "hours"))
        assertThrows(RemoteControlException.InvalidValue::class.java) { rangeOrDefault(-1, 1..168, 24, "hours") }
    }

    @Test
    fun checksNames() {
        assertEquals("Mes AirPods", parseName(" Mes AirPods "))
        assertThrows(RemoteControlException.InvalidValue::class.java) { parseName("  ") }
        assertThrows(RemoteControlException.InvalidValue::class.java) { parseName("a\nb") }
        assertThrows(RemoteControlException.InvalidValue::class.java) { parseName("a".repeat(64)) }
    }

    @Test
    fun changesOnlyTheChosenStem() {
        val settings = AppleSettings()

        assertEquals(
            settings.copy(leftDoublePressAction = StemAction.PLAY_PAUSE),
            settings.withStemAction(BudSide.LEFT, StemPress.DOUBLE, StemPressAction.PLAY_PAUSE)
        )
        assertEquals(
            settings.copy(rightTriplePressAction = StemAction.NEXT_TRACK),
            settings.withStemAction(BudSide.RIGHT, StemPress.TRIPLE, StemPressAction.NEXT_TRACK)
        )
        assertEquals(
            settings.copy(leftLongPressAction = StemAction.DIGITAL_ASSISTANT, rightLongPressAction = StemAction.DIGITAL_ASSISTANT),
            settings.withStemAction(BudSide.BOTH, StemPress.LONG, StemPressAction.ASSISTANT)
        )
        assertEquals(
            settings.copy(rightLongPressAction = StemAction.NEXT_TRACK),
            settings.withStemAction(BudSide.RIGHT, StemPress.LONG, StemPressAction.NEXT_TRACK)
        )
    }

    @Test
    fun allStemActionsHaveAName() {
        StemAction.entries.forEach { assertEquals(it, StemPressAction.of(it).action) }
    }

    @Test
    fun heartRateTotalsAreWeighted() {
        fun bucket(min: Int, max: Int, average: Double, count: Int) =
            HeartRateBucket(Instant.fromEpochSeconds(0), min, max, average, count)

        assertNull(totalsOf(emptyList()))
        assertEquals(
            HeartRateTotals(min = 55, max = 120, average = 63, sampleCount = 100),
            totalsOf(listOf(bucket(55, 70, 60.0, 95), bucket(100, 120, 110.0, 5)))
        )
    }

    @Test
    fun sensitiveFunctionsNeedBothSettings() {
        val defaults = ExternalControlSettings()
        assertTrue(defaults.allows(isSensitive = false))
        assertFalse(defaults.allows(isSensitive = true))
        assertTrue(ExternalControlSettings(isEnabled = true, isSensitiveEnabled = true).allows(isSensitive = true))
        assertFalse(ExternalControlSettings(isEnabled = false, isSensitiveEnabled = true).allows(isSensitive = true))
        assertFalse(ExternalControlSettings(isEnabled = false, isSensitiveEnabled = true).allows(isSensitive = false))
    }

    /** Otherwise they couldn't be turned off for other apps. */
    @Test
    fun allFunctionsAreListed() {
        val declared = Class.forName("me.kavishdevar.librepods.appfunctions.LibrePodsAppFunctionService")
            .fields.filter { it.name.startsWith("FUNCTION_ID_") }
            .map { it.get(null) as String }

        assertTrue(declared.isNotEmpty())
        assertEquals(declared.toSet(), LibrePodsFunctions.ids.keys)
        assertTrue(LibrePodsFunctions.regular.intersect(LibrePodsFunctions.sensitive).isEmpty())
    }
}
