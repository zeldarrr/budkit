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

import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleMetadata
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatterySource
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.devices.DeviceComponentState
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.core.devices.listeningModes
import me.kavishdevar.librepods.presentation.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.time.Instant

class AirPodsReportTest {
    private val pro3 = AppleMetadata(name = "Mes AirPods", model = AirPodsModel.AIRPODS_PRO_3)

    private val state = AppleState(
        componentState = setOf(
            DeviceComponentState(DeviceComponent.LEFT, ComponentStatus.IN_EAR),
            DeviceComponentState(DeviceComponent.RIGHT, ComponentStatus.IN_CASE)
        ),
        battery = setOf(
            Battery(BatteryComponent.LEFT, 80, BatteryStatus.NOT_CHARGING, BatterySource.AACP, 0),
            Battery(BatteryComponent.RIGHT, 95, BatteryStatus.CHARGING, BatterySource.AACP, 0),
            Battery(BatteryComponent.CASE, 40, BatteryStatus.DISCONNECTED, BatterySource.AACP, 0)
        ),
        controlStates = mapOf(
            ControlCommandIdentifier.LISTENING_MODE to byteArrayOf(4),
            ControlCommandIdentifier.AUTO_ANC_STRENGTH to byteArrayOf(30),
            ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG to byteArrayOf(1),
            ControlCommandIdentifier.ADAPTIVE_VOLUME_CONFIG to byteArrayOf(2)
        )
    )

    @Test
    fun reportsConnectedAirPods() {
        val status = statusOf("id", state, pro3, isConnected = true)

        assertEquals("AirPods Pro 3", status.model)
        assertTrue(status.isWorn)
        assertEquals(AirPodsPart(80, isCharging = false, isBatteryCurrent = true, placement = "IN_EAR"), status.left)
        assertEquals(AirPodsPart(95, isCharging = true, isBatteryCurrent = true, placement = "IN_CASE"), status.right)
        assertEquals(AirPodsPart(40, isCharging = false, isBatteryCurrent = false, placement = null), status.case)
        assertNull(status.headphones)
        assertEquals("ADAPTIVE", status.listeningMode)
        assertEquals(30, status.adaptiveLevel)
    }

    @Test
    fun disconnectedAirPodsAreNotWorn() {
        val status = statusOf("id", state, pro3, isConnected = false)

        assertFalse(status.isWorn)
        assertNull(status.left?.placement)
        assertEquals(80, status.left?.batteryPercent)
        assertNull(status.listeningMode)
        assertNull(status.adaptiveLevel)
    }

    @Test
    fun offIsAlwaysAvailable() {
        assertEquals(NoiseControlMode.entries.toSet(), AirPodsSpecs.getSpec(pro3.model).listeningModes.toSet())
        assertTrue(AirPodsSpecs.getSpec(AirPodsModel.AIRPODS_2).listeningModes.isEmpty())
    }

    @Test
    fun settingsAreNullWhenUnknownOrUnsupported() {
        val settings = settingsOf(state, AppleSettings(cameraAction = StemPressType.SINGLE_PRESS), pro3, hasCameraRemote = true)
        assertEquals(true, settings.conversationAwareness)
        assertEquals(false, settings.personalizedVolume)
        assertNull(settings.sleepDetection)
        assertEquals("ONE_PRESS", settings.cameraRemote)
        assertEquals(StemActions("NEXT_TRACK", "PREVIOUS_TRACK", "LISTENING_MODE"), settings.leftStem)

        val old = settingsOf(state, AppleSettings(), AppleMetadata(model = AirPodsModel.AIRPODS_2), hasCameraRemote = true)
        assertNull(old.conversationAwareness)
        assertNull(old.spatialAudio)
        assertNull(old.leftStem)
        assertNull(old.cameraRemote)
    }

    @Test
    fun writesDatesWithTheirOffset() {
        assertEquals(
            "2026-12-27T01:02:03+01:00",
            Instant.parse("2026-12-27T00:02:03.456Z").toIsoString(ZoneId.of("Europe/Paris"))
        )
    }

    @Test
    fun pagesOpenAboveTheOnesTheyAreIn() {
        val address = "AA:BB:CC:DD:EE:FF"
        val device = MacAddress(address)
        assertEquals(
            listOf(Screen.DeviceList, Screen.AppleScreen(device), Screen.Sound(device), Screen.ParametricEqualizer(device), Screen.Equalizer(device)),
            AppPage.screensOf("EQUALIZER", address)
        )
        assertEquals(
            listOf(Screen.DeviceList, Screen.AppleScreen(device), Screen.DeviceMore(device), Screen.Connection(device)),
            AppPage.screensOf("CONNECTION_AND_BATTERY", address)
        )
        assertEquals(listOf(Screen.DeviceList, Screen.AppSettings, Screen.ExternalControl), AppPage.screensOf("CONTROL_BY_OTHER_APPS", null))
        assertTrue(AppPage.screensOf("SOUND", null).isEmpty())
        assertTrue(AppPage.screensOf("HEARING_AID", address).isEmpty())
        assertTrue(AppPage.screensOf(null, null).isEmpty())
    }
}
