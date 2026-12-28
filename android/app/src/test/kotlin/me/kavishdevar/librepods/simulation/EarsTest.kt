package me.kavishdevar.librepods.simulation

import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.findmy.BudPlace
import me.kavishdevar.librepods.findmy.BudPlaces
import me.kavishdevar.librepods.findmy.BudSide
import me.kavishdevar.librepods.findmy.LostBudDetector
import me.kavishdevar.librepods.findmy.budPlaces
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

class EarsTest {
    @get:Rule
    val phone = SimulatedPhone()

    private val statuses = mapOf(
        IN_EAR to ComponentStatus.IN_EAR, OUT_OF_EAR to ComponentStatus.OUT_OF_EAR, IN_CASE to ComponentStatus.IN_CASE, GONE to ComponentStatus.DISCONNECTED
    )

    private fun connected(configure: SimulatedAirPods.() -> Unit = {}) = phone.airPods(configure).also { it.connect() }

    private fun SimulatedAirPods.known() = app.state.value.componentState.associate { it.component to it.status }

    private fun places(left: Int, right: Int) = mapOf(DeviceComponent.LEFT to statuses[left], DeviceComponent.RIGHT to statuses[right])

    @Test
    fun `each bud, for every place and both primary buds`() {
        val airPods = connected()
        for (isLeftPrimary in listOf(true, false)) {
            airPods.isLeftPrimary = isLeftPrimary
            airPods.send(airPods.rolePacket())
            for (left in statuses.keys) for (right in statuses.keys) {
                airPods.sendPlaces(left, right)
                assertEquals(places(left, right), airPods.known())
            }
        }
    }

    @Test
    fun `the primary bud goes in the case and the other one takes over, again and again`() {
        val airPods = connected()
        repeat(50) {
            airPods.sendPlaces(IN_CASE, IN_EAR)
            airPods.isLeftPrimary = false
            // the place of the buds doesn't change when only their role does
            airPods.send(airPods.rolePacket())
            assertEquals(places(IN_CASE, IN_EAR), airPods.known())
            airPods.sendPlaces(IN_EAR, IN_EAR)
            airPods.sendPlaces(IN_EAR, IN_CASE)
            airPods.isLeftPrimary = true
            airPods.send(airPods.rolePacket(), airPods.earPacket())
            assertEquals(places(IN_EAR, IN_CASE), airPods.known())
        }
    }

    @Test
    fun `both removed and put back within the same instant`() {
        val airPods = connected()
        airPods.send(message(0x06, 1, 0), message(0x06, 1, 1), message(0x06, 0, 1), message(0x06, 0, 0))
        assertEquals(places(IN_EAR, IN_EAR), airPods.known())
        airPods.send(*Array(500) { message(0x06, it % 2, (it / 2) % 2) }, message(0x06, 1, 0))
        assertEquals(places(OUT_OF_EAR, IN_EAR), airPods.known())
    }

    @Test
    fun `a place that doesn't exist changes nothing`() {
        val airPods = connected()
        for (place in listOf(4, 127, 128, 255)) airPods.send(message(0x06, place, 1), message(0x06, 1, place), message(0x06, 1), message(0x06))
        assertEquals(places(IN_EAR, IN_EAR), airPods.known())
    }

    @Test
    fun `a role that is cut changes nothing`() {
        val airPods = connected { isLeftPrimary = false }
        airPods.send(message(0x08, 1, 0), message(0x08, 1), message(0x08))
        assertEquals(DeviceComponent.RIGHT, airPods.app.state.value.primaryComponent)
        airPods.sendPlaces(IN_EAR, IN_CASE)
        assertEquals(places(IN_EAR, IN_CASE), airPods.known())
    }

    @Test
    fun `a bud that is lost, as the AirPods tell it`() {
        val airPods = connected()
        val detector = LostBudDetector()
        fun update() = detector.update(airPods.app.state.value.budPlaces()!!)
        val here = SimulatedBattery(SimulatedBattery.LEFT, 90, SimulatedBattery.NOT_CHARGING)
        val right = here.copy(component = SimulatedBattery.RIGHT)

        airPods.sendBatteries(here, right)
        update()
        airPods.sendPlaces(OUT_OF_EAR, IN_EAR)
        update()
        assertEquals(listOf(BudSide.LEFT), detector.justRemoved)
        assertNull(detector.missing)
        // only its battery tells that it's too far
        airPods.sendBatteries(here.copy(status = SimulatedBattery.DISCONNECTED), right)
        update()
        assertEquals(BudSide.LEFT, detector.missing)
        detector.report(BudSide.LEFT)
        airPods.sendBatteries(here, right)
        update()
        assertEquals(listOf(BudSide.LEFT), detector.found)
        // in the case, whose lid is then closed
        airPods.sendPlaces(IN_CASE, IN_EAR)
        update()
        airPods.sendBatteries(here.copy(status = SimulatedBattery.DISCONNECTED), right)
        airPods.sendPlaces(GONE, IN_EAR)
        update()
        assertNull(detector.missing)
    }

    @Test
    fun `nothing is ever lost while nobody wears the other bud, or right after the case`() {
        val random = Random(11)
        repeat(300) {
            val detector = LostBudDetector()
            val lastPlaces = mutableMapOf<BudSide, BudPlace>()
            repeat(40) {
                val places = BudPlaces(BudPlace.entries.random(random), BudPlace.entries.random(random))
                detector.update(places)
                val missing = detector.missing
                if (missing != null) {
                    val other = BudSide.entries.first { it != missing }
                    assertEquals(BudPlace.WORN, places[other])
                    assertEquals(BudPlace.UNREACHABLE, places[missing])
                    assert(lastPlaces[missing] != BudPlace.CASE) { "it was in the case" }
                    if (random.nextBoolean()) {
                        detector.report(missing)
                        // only once
                        detector.update(places)
                        assertNull(detector.missing)
                    }
                }
                BudSide.entries.forEach { side -> if (places[side] != BudPlace.UNREACHABLE) lastPlaces[side] = places[side] }
            }
        }
    }
}
