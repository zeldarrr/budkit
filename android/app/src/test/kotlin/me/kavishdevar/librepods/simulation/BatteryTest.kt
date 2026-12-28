package me.kavishdevar.librepods.simulation

import me.kavishdevar.librepods.appfunctions.statusOf
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatteryComponent.CASE
import me.kavishdevar.librepods.core.devices.BatteryComponent.HEADSET
import me.kavishdevar.librepods.core.devices.BatteryComponent.LEFT
import me.kavishdevar.librepods.core.devices.BatteryComponent.RIGHT
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.BatteryStatus.CHARGING
import me.kavishdevar.librepods.core.devices.BatteryStatus.DISCONNECTED
import me.kavishdevar.librepods.core.devices.BatteryStatus.NOT_CHARGING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class BatteryTest {
    @get:Rule
    val phone = SimulatedPhone()

    private fun SimulatedAirPods.batteryOf(component: BatteryComponent) =
        app.state.value.battery.filter { it.component == component }.also { assert(it.size <= 1) { "$it" } }.firstOrNull()

    private fun SimulatedAirPods.levels() = app.state.value.battery.associate { it.component to it.level }

    private val leftBud = SimulatedBattery(SimulatedBattery.LEFT, 70, SimulatedBattery.NOT_CHARGING)
    private val rightBud = SimulatedBattery(SimulatedBattery.RIGHT, 60, SimulatedBattery.NOT_CHARGING)
    private val itsCase = SimulatedBattery(SimulatedBattery.CASE, 50, SimulatedBattery.NOT_CHARGING)

    private fun connected() = phone.airPods { batteries = listOf(leftBud, rightBud, itsCase) }.also { it.connect() }

    @Test
    fun `empty and full`() {
        val airPods = connected()
        for (level in listOf(0, 1, 99, 100)) {
            airPods.sendBatteries(leftBud.copy(level = level), rightBud, itsCase)
            assertEquals(mapOf(LEFT to level, RIGHT to 60, CASE to 50), airPods.levels())
        }
    }

    @Test
    fun `a level that isn't one doesn't replace the last one that was`() {
        val airPods = connected()
        for (level in listOf(101, 127, 128, 200, 255)) {
            airPods.sendBatteries(leftBud.copy(level = level), rightBud.copy(level = 40), itsCase)
            assertEquals("$level", mapOf(LEFT to 70, RIGHT to 40, CASE to 50), airPods.levels())
        }
    }

    @Test
    fun `a bud that isn't seen anymore, whatever level it says`() {
        val airPods = connected()
        for (level in listOf(0, 127, 255)) {
            airPods.sendBatteries(leftBud.copy(level = level, status = SimulatedBattery.DISCONNECTED), rightBud, itsCase)
            // the last level that it had, and it's known that it's old
            assertEquals(70 to DISCONNECTED, airPods.batteryOf(LEFT)?.let { it.level to it.status })
            airPods.sendBatteries(leftBud, rightBud, itsCase)
            assertEquals(70 to NOT_CHARGING, airPods.batteryOf(LEFT)?.let { it.level to it.status })
        }
    }

    @Test
    fun `without the setting that keeps old levels`() {
        val airPods = connected()
        airPods.app.updateSettings { it.copy(cacheDisconnectedComponentBattery = false) }
        airPods.sendBatteries(leftBud.copy(level = 255, status = SimulatedBattery.DISCONNECTED), rightBud)
        assertEquals(mapOf(LEFT to 0, RIGHT to 60), airPods.levels())
    }

    @Test
    fun `a case that never was seen has no level`() {
        val airPods = phone.airPods()
        airPods.connect()
        val status = statusOf("id", airPods.app.state.value, airPods.app.metadata.value, isConnected = true)
        assertNull(status.case?.batteryPercent)
        assertEquals(90, status.left?.batteryPercent)
    }

    @Test
    fun `parts and statuses of the future don't hide the others`() {
        val airPods = connected()
        airPods.sendBatteries(SimulatedBattery(16, 30, SimulatedBattery.NOT_CHARGING), leftBud.copy(level = 33), rightBud.copy(level = 34, status = 9), itsCase.copy(level = 35))
        assertEquals(mapOf(LEFT to 33, RIGHT to 34, CASE to 35), airPods.levels())
        assertEquals(BatteryStatus.UNKNOWN, airPods.batteryOf(RIGHT)?.status)
    }

    @Test
    fun `the same bud twice in a packet`() {
        val airPods = connected()
        airPods.sendBatteries(leftBud.copy(level = 10), leftBud.copy(level = 20), rightBud)
        assertEquals(20, airPods.batteryOf(LEFT)?.level)
    }

    @Test
    fun `one bud in the case and the other worn, going back and forth`() {
        val airPods = connected()
        repeat(100) { index ->
            val status = if (index % 2 == 0) SimulatedBattery.CHARGING else SimulatedBattery.DISCONNECTED
            airPods.sendBatteries(leftBud.copy(status = status, level = if (index % 2 == 0) 71 else 0), rightBud, itsCase)
            assertEquals(71 to (if (index % 2 == 0) CHARGING else DISCONNECTED), airPods.batteryOf(LEFT)?.let { it.level to it.status })
            assertEquals(60 to NOT_CHARGING, airPods.batteryOf(RIGHT)?.let { it.level to it.status })
        }
    }

    @Test
    fun `AirPods Max only have one`() {
        val airPods = phone.airPods {
            modelNumber = "A2096"
            batteries = listOf(SimulatedBattery(SimulatedBattery.HEADSET, 88, SimulatedBattery.NOT_CHARGING))
        }
        airPods.connect()
        assertEquals(mapOf(HEADSET to 88), airPods.levels())
        val status = statusOf("id", airPods.app.state.value, airPods.app.metadata.value, isConnected = true)
        assertEquals(88, status.headphones?.batteryPercent)
    }

    @Test
    fun `the levels stay there after they disconnect, as old ones`() {
        val airPods = connected()
        airPods.disappear()
        assertEquals(mapOf(LEFT to 70, RIGHT to 60, CASE to 50), airPods.levels())
        assertEquals(setOf(DISCONNECTED), airPods.app.state.value.battery.map { it.status }.toSet())
    }
}
