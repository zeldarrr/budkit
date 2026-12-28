package me.kavishdevar.librepods.simulation

import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.ALLOW_OFF_OPTION
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.EAR_DETECTION_CONFIG
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE_CONFIGS
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.MIC_MODE
import me.kavishdevar.librepods.core.devices.ListeningModeCycle
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.ADAPTIVE
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.NOISE_CANCELLATION
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.OFF
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.TRANSPARENCY
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.presentation.screens.apple.isConversationAware
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** AirPods Pro 3 forget some of the settings at each connection, and never say so. */
class ChosenControlsTest {
    @get:Rule
    val phone = SimulatedPhone()

    /** Like the service does. */
    private fun SimulatedAirPods.connectAndRestore() {
        connect(then = 2.seconds)
        forgetPackets()
        app.restoreChosenControls()
        phone.advance(1.seconds)
    }

    private fun SimulatedAirPods.sentControls() = packetsOf(0x09).map { ControlCommandIdentifier.fromByte(it[6])!! to it[7].toInt() }

    @Test
    fun `what was chosen is sent back once, off before the list that has it`() {
        val airPods = phone.airPods()
        airPods.connect()
        assertTrue(airPods.app.toggleListeningMode(OFF))
        airPods.app.setControlCommand(MIC_MODE, 2)
        airPods.app.setControlCommand(CONVERSATION_DETECT_CONFIG, true)
        phone.advance(1.seconds)

        repeat(3) {
            airPods.disappear()
            airPods.connectAndRestore()
            assertEquals(
                listOf(ALLOW_OFF_OPTION to 1, MIC_MODE to 2, LISTENING_MODE_CONFIGS to (OFF or TRANSPARENCY or NOISE_CANCELLATION)),
                airPods.sentControls().sortedBy { (identifier, _) -> listOf(ALLOW_OFF_OPTION, MIC_MODE, LISTENING_MODE_CONFIGS).indexOf(identifier) }
            )
            assertEquals(ALLOW_OFF_OPTION, airPods.sentControls().first().first)
        }
    }

    @Test
    fun `turning conversation detection off tells the AirPods, and nothing turns it on again`() {
        val airPods = phone.airPods { controls[CONVERSATION_DETECT_CONFIG] = 1 }
        airPods.connect()
        assertTrue(airPods.app.state.value.isConversationAware)

        airPods.app.setControlCommand(CONVERSATION_DETECT_CONFIG, false)
        phone.advance(1.seconds)
        assertEquals(listOf(2), airPods.sentValues(CONVERSATION_DETECT_CONFIG))
        assertFalse(airPods.app.state.value.isConversationAware)

        airPods.disappear()
        airPods.connectAndRestore()
        assertEquals(emptyList<Int>(), airPods.sentValues(CONVERSATION_DETECT_CONFIG))
        assertFalse(airPods.app.state.value.isConversationAware)
    }

    @Test
    fun `without a choice, only the list of modes that the app shows is sent`() {
        val airPods = phone.airPods()
        airPods.connectAndRestore()
        assertEquals(listOf(LISTENING_MODE_CONFIGS to ListeningModeCycle.DEFAULT), airPods.sentControls())
    }

    @Test
    fun `what AirPods say by themselves isn't replaced`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.setControlCommand(EAR_DETECTION_CONFIG, true)
        airPods.app.setControlCommand(MIC_MODE, 1)
        airPods.disappear()

        // another firmware
        airPods.silentControls = setOf(LISTENING_MODE_CONFIGS)
        airPods.controls[EAR_DETECTION_CONFIG] = 2
        airPods.connectAndRestore()
        assertEquals(listOf(LISTENING_MODE_CONFIGS to ListeningModeCycle.DEFAULT), airPods.sentControls())
        assertEquals(2, airPods.app.state.value.controlStates[EAR_DETECTION_CONFIG]?.get(0)?.toInt())
    }

    @Test
    fun `the first connection after the phone restarted`() {
        val before = phone.airPods()
        before.connect()
        before.app.toggleListeningMode(ADAPTIVE)
        before.app.setControlCommand(MIC_MODE, 2)
        val saved = before.app.state.value
        val settings = before.app.settings.value
        before.disappear()

        // the service shows what was known the last time until they connect, see prepare()
        val after = phone.airPods()
        after.app.loadInitialState(saved.copy(battery = emptySet(), aacpPackets = emptyList()), settings, before.app.metadata.value)
        after.connectAndRestore()
        assertEquals(
            setOf(MIC_MODE to 2, LISTENING_MODE_CONFIGS to (ADAPTIVE or TRANSPARENCY or NOISE_CANCELLATION)),
            after.sentControls().toSet()
        )
    }

    @Test
    fun `nothing is sent to AirPods without listening modes`() {
        val airPods = phone.airPods { modelNumber = "A2032" }
        airPods.connectAndRestore()
        assertEquals(emptyList<Any>(), airPods.sentControls())
    }

    @Test
    fun `restoring what was chosen after they are gone again does nothing`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.setControlCommand(MIC_MODE, 2)
        airPods.disappear()
        airPods.app.restoreChosenControls()
        assertTrue(airPods.app.state.value.controlStates.isEmpty())
        assertEquals(mapOf(MIC_MODE to 2), airPods.app.settings.value.chosenControls)
    }

    @Test
    fun `there are always two modes left, whatever is toggled, in any order`() {
        val airPods = phone.airPods()
        airPods.connect()
        val random = Random(42)
        val modes = listOf(OFF, NOISE_CANCELLATION, TRANSPARENCY, ADAPTIVE)
        repeat(400) { round ->
            val mode = modes[random.nextInt(4)]
            val before = airPods.app.listeningModeCycle
            val isDone = airPods.app.toggleListeningMode(mode)
            phone.time.settle()
            assertEquals(if (isDone) before xor mode else before, airPods.app.listeningModeCycle)
            if (round % 50 == 49) {
                airPods.disappear()
                airPods.connect()
                airPods.app.restoreChosenControls()
                phone.time.settle()
            }
        }
        val sent = airPods.sentValues(LISTENING_MODE_CONFIGS)
        assertTrue(sent.size > 100)
        assertTrue(sent.all { Integer.bitCount(it) >= 2 })
        // the real AirPods have the same as what is shown
        assertEquals(airPods.controls[LISTENING_MODE_CONFIGS], airPods.app.listeningModeCycle)
        assertEquals(modes.toSet(), modes.filter { mode -> sent.any { it and mode != 0 } }.toSet())
    }

    @Test
    fun `the list of modes that only AirPods know, and that isn't one`() {
        val airPods = phone.airPods()
        airPods.connect()
        for (value in 0..255) {
            airPods.sendControl(LISTENING_MODE_CONFIGS, value)
            val cycle = airPods.app.listeningModeCycle
            assertTrue("$value", Integer.bitCount(cycle) >= 2)
            assertTrue("$value", cycle in 0..15)
            // pressing always goes to a mode that exists
            airPods.app.cycleListeningMode()
            assertTrue("$value", airPods.sentValues(LISTENING_MODE).last() in 1..4)
        }
    }

    @Test
    fun `off, without being allowed before`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.setListeningMode(1)
        phone.advance(2.seconds)
        assertEquals(1, airPods.controls[LISTENING_MODE])
        assertEquals(NoiseControlMode.OFF, airPods.app.listeningMode)
    }

    @Test
    fun `the mode that was chosen doesn't go back and forth`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.setListeningMode(4)
        repeat(20) {
            assertEquals(NoiseControlMode.ADAPTIVE, airPods.app.listeningMode)
            phone.advance(100.milliseconds)
        }
        assertEquals(4, airPods.controls[LISTENING_MODE])
    }

    @Test
    fun `AirPods that refuse a mode have the last word`() {
        val airPods = phone.airPods { modeChangeDuration = 1000.seconds }
        airPods.connect()
        airPods.app.setListeningMode(4)
        phone.advance(1.seconds)
        assertEquals(NoiseControlMode.ADAPTIVE, airPods.app.listeningMode)
        phone.advance(2.seconds)
        assertEquals(NoiseControlMode.NOISE_CANCELLATION, airPods.app.listeningMode)
    }

    @Test
    fun `changing the mode ten times in a second ends with the last one`() {
        val airPods = phone.airPods()
        airPods.connect()
        for (mode in listOf(3, 4, 2, 3, 4, 2, 3, 4, 2, 3)) {
            airPods.app.setListeningMode(mode)
            phone.advance(100.milliseconds)
        }
        phone.advance(5.seconds)
        assertEquals(3, airPods.controls[LISTENING_MODE])
        assertEquals(NoiseControlMode.TRANSPARENCY, airPods.app.listeningMode)
    }

    @Test
    fun `two quick choices, the second one being the mode they still have`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.setListeningMode(3)
        phone.advance(100.milliseconds)
        // back to noise cancellation, which they say they have, before they go through the other one
        airPods.app.setListeningMode(2)
        repeat(50) {
            assertEquals(NoiseControlMode.NOISE_CANCELLATION, airPods.app.listeningMode)
            phone.advance(100.milliseconds)
        }
        // from then on, what happens on the stem is known right away
        airPods.sendControl(LISTENING_MODE, 4)
        assertEquals(NoiseControlMode.ADAPTIVE, airPods.app.listeningMode)
    }

    @Test
    fun `a press on the stem right after the app chose another mode`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.setListeningMode(4)
        phone.advance(2.seconds)
        airPods.sendControl(LISTENING_MODE, 3)
        // it isn't an old answer, it was already answered
        assertEquals(NoiseControlMode.TRANSPARENCY, airPods.app.listeningMode)
    }

    @Test
    fun `a mode that doesn't exist`() {
        val airPods = phone.airPods()
        airPods.connect()
        for (value in listOf(0, 5, 127, 128, 255)) {
            airPods.sendControl(LISTENING_MODE, value)
            assertNull("$value", airPods.app.listeningMode)
            // goes back to one that does
            airPods.app.cycleListeningMode()
            assertEquals(3, airPods.sentValues(LISTENING_MODE).last())
            phone.advance(3.seconds)
        }
    }

    @Test
    fun `what isn't connected can't be told anything, and nothing is saved`() {
        val airPods = phone.airPods()
        assertFalse(airPods.app.setControlCommand(MIC_MODE, 2))
        assertFalse(airPods.app.setListeningMode(1))
        airPods.app.toggleListeningMode(ADAPTIVE)
        airPods.app.cycleListeningMode()
        assertTrue(airPods.app.settings.value.chosenControls.isEmpty())
        assertTrue(airPods.app.state.value.controlStates.isEmpty())
        assertEquals(0, airPods.packets.size)
    }
}
