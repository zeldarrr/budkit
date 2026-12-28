package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.ALLOW_OFF_OPTION
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE_CONFIGS
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.ListeningModeCycle
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.ADAPTIVE
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.NOISE_CANCELLATION
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.OFF
import me.kavishdevar.librepods.core.devices.ListeningModeCycle.TRANSPARENCY
import me.kavishdevar.librepods.core.devices.listeningModeCycleOf
import me.kavishdevar.librepods.database.Converters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListeningModeCycleTest {
    private fun state(vararg controls: Pair<ControlCommandIdentifier, Int>) =
        AppleState(controlStates = controls.associate { (id, value) -> id to byteArrayOf(value.toByte()) })

    @Test
    fun `there are always two modes, whatever is known`() {
        assertEquals(TRANSPARENCY or NOISE_CANCELLATION, ListeningModeCycle.of(null, isOffAllowed = false))
        for (modes in 0..0xFF) for (isOffAllowed in listOf(true, false)) {
            val cycle = ListeningModeCycle.of(modes, isOffAllowed)
            assertEquals("$modes", true, Integer.bitCount(cycle) >= 2)
            assertEquals("$modes", true, isOffAllowed || cycle and OFF == 0)
        }
    }

    @Test
    fun `a good choice stays as it is`() {
        val all = OFF or TRANSPARENCY or ADAPTIVE or NOISE_CANCELLATION
        assertEquals(all, ListeningModeCycle.of(all, isOffAllowed = true))
        assertEquals(TRANSPARENCY or ADAPTIVE, ListeningModeCycle.of(TRANSPARENCY or ADAPTIVE, isOffAllowed = false))
    }

    @Test
    fun `the last two can't be removed`() {
        assertEquals(TRANSPARENCY or ADAPTIVE, ListeningModeCycle.toggled(TRANSPARENCY or ADAPTIVE or OFF, OFF))
        assertNull(ListeningModeCycle.toggled(TRANSPARENCY or ADAPTIVE, ADAPTIVE))
    }

    @Test
    fun `AirPods that just connected don't say it, and the choice is still there`() {
        val settings = AppleSettings(chosenControls = mapOf(LISTENING_MODE_CONFIGS to (OFF or ADAPTIVE), ALLOW_OFF_OPTION to 1))
        assertEquals(OFF or ADAPTIVE, listeningModeCycleOf(state(), settings))
        // what they say comes first
        assertEquals(TRANSPARENCY or ADAPTIVE, listeningModeCycleOf(state(LISTENING_MODE_CONFIGS to (TRANSPARENCY or ADAPTIVE)), settings))
        assertEquals(ListeningModeCycle.DEFAULT, listeningModeCycleOf(state(), AppleSettings()))
    }

    @Test
    fun `it goes round, and starts at the first one from anywhere else`() {
        val modes = OFF or TRANSPARENCY or NOISE_CANCELLATION
        assertEquals(listOf(3, 2, 1), generateSequence(1) { ListeningModeCycle.next(modes, it) }.drop(1).take(3).toList())
        assertEquals(1, ListeningModeCycle.next(modes, 4))
        assertEquals(3, ListeningModeCycle.next(ListeningModeCycle.DEFAULT, null))
    }

    @Test
    fun `the choice is saved, and settings that can't be read don't stop the app`() {
        val converters = Converters
        val settings = AppleSettings(chosenControls = mapOf(LISTENING_MODE_CONFIGS to 0x0E))
        assertEquals(settings, converters.bytesToAppleSettings(converters.appleSettingsToBytes(settings)))
        assertEquals(AppleSettings(), converters.bytesToAppleSettings(byteArrayOf(1, 2, 3)))
        assertEquals(AppleSettings(), converters.bytesToAppleSettings(byteArrayOf()))
    }
}
