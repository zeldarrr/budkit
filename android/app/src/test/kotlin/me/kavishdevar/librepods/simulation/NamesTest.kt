package me.kavishdevar.librepods.simulation

import me.kavishdevar.librepods.core.bluetooth.aacp.packet.InformationPacket
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.AppleMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class NamesTest {
    @get:Rule
    val phone = SimulatedPhone()

    private val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"

    @Test
    fun `the example of the documentation`() {
        val packet = hex(
            "04 00 04 00 1d 00 02 d5 00 04 00 41 69 72 50 6f 64 73 20 50 72 6f 00 41 33 30 34 38 00 41 70 70 6c 65 20 49 6e 63 2e 00 51 58 4e 52 " +
                "48 48 59 58 50 36 00 36 31 2e 31 38 36 38 30 34 30 30 30 32 30 30 30 30 30 30 2e 32 37 31 33 00 36 31 2e 31 38 36 38 30 34 30 30 " +
                "30 32 30 30 30 30 30 30 2e 32 37 31 33 00 31 2e 30 2e 30 00 63 6f 6d 2e 61 70 70 6c 65 2e 61 63 63 65 73 73 6f 72 79 2e 75 70 64 " +
                "61 74 65 72 2e 61 70 70 2e 37 31 00 48 59 39 4c 54 32 45 46 32 36 4a 59 00 48 33 50 4c 57 48 44 4a 32 36 4b 30 00 36 33 35 37 35 " +
                "33 36 00 89 31 2a 65 67 a5 40 0f 84 a3 ca 23 49 47 ef d4 0b 90 d7 84 36 ae 59 46"
        )
        val expected = AppleMetadata(
            name = "AirPods Pro", model = AirPodsModel.AIRPODS_PRO_2_USBC, modelName = "AirPods Pro", modelNumber = "A3048",
            manufacturer = "Apple Inc.", serialNumber = "QXNRHHYXP6", leftSerialNumber = "HY9LT2EF26JY", rightSerialNumber = "H3PLWHDJ26K0",
            version1 = "61.1868040002000000.2713", version2 = "61.1868040002000000.2713", version3 = "6357536",
            hardwareRevision = "1.0.0", updaterIdentifier = "com.apple.accessory.updater.app.71"
        )
        assertEquals(expected, InformationPacket.parse(packet).metadata)
    }

    @Test
    fun `names of every length and language`() {
        val names = listOf(
            "A", "AirPods Pro", "Écouteurs de Zoé", "\u0627\u0644\u0633\u0645\u0627\u0639\u0627\u062A", "\u8033\u673A", "\uD83C\uDFA7", family, "a\tb",
            "x".repeat(50), "x".repeat(60), "x".repeat(300), family.repeat(16), " "
        )
        for (name in names) {
            val airPods = phone.airPods { this.name = name }
            airPods.connect()
            val metadata = airPods.app.metadata.value
            // a blank one can't be seen
            assertEquals(name.ifBlank { "Bluetooth name" }, metadata.name)
            assertEquals(name, AirPodsModel.AIRPODS_PRO_3, metadata.model)
            assertEquals("A3063", metadata.modelNumber)
            assertEquals("SERIALLEFT" to "SERIALRIGHT", metadata.leftSerialNumber to metadata.rightSerialNumber)
        }
    }

    @Test
    fun `AirPods without a name are still AirPods Pro 3`() {
        val airPods = phone.airPods { name = "" }
        airPods.connect()
        assertEquals("Bluetooth name", airPods.app.metadata.value.name)
        assertEquals(AirPodsModel.AIRPODS_PRO_3, airPods.app.metadata.value.model)
        assertEquals("8454371", airPods.app.metadata.value.version3)
    }

    @Test
    fun `renaming with what a keyboard can write`() {
        val airPods = phone.airPods()
        airPods.connect()
        for (name in listOf("Zoé", family, "x".repeat(300), "\"quotes\" 100%")) {
            airPods.app.renameDevice(name)
            phone.time.settle()
            assertEquals(name, airPods.name)
            assertEquals(name, airPods.app.metadata.value.name)
            airPods.disappear()
            airPods.connect()
            assertEquals(name, airPods.app.metadata.value.name)
            assertEquals(AirPodsModel.AIRPODS_PRO_3, airPods.app.metadata.value.model)
        }
    }

    @Test
    fun `AirPods that aren't there keep their name`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.disappear()
        airPods.app.renameDevice("Never received")
        assertEquals("AirPods", airPods.app.metadata.value.name)
    }

    @Test
    fun `the color that the advertisements gave stays`() {
        val airPods = phone.airPods()
        airPods.connect()
        val color = airPods.app.metadata.value.color
        airPods.send(airPods.informationPacket())
        assertEquals(color, airPods.app.metadata.value.color)
    }

    @Test
    fun `the equalizer of AirPods that aren't there doesn't change`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.setCustomEq(10, 20, 30)
        airPods.app.setCustomEqEnabled(true)
        assertEquals(listOf(2, 10, 20, 30), airPods.app.state.value.customEq.let { listOf(it.state, it.low, it.mid, it.high) })
        airPods.disappear()
        airPods.app.setCustomEq(90, 90, 90)
        airPods.app.setCustomEqEnabled(false)
        assertEquals(listOf(2, 10, 20, 30), airPods.app.state.value.customEq.let { listOf(it.state, it.low, it.mid, it.high) })
    }

    @Test
    fun `an equalizer that can't be`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.send(message(0x63, 5, 0, 1, 2, 10, 20, 30))
        val known = airPods.app.state.value.customEq
        airPods.send(message(0x63, 5, 0, 1, 2, 101, 20, 30), message(0x63, 5, 0, 1, 2, 10, 255, 30), message(0x63, 6, 0, 1, 2, 10, 25, 30))
        assertEquals(known, airPods.app.state.value.customEq)
        assertTrue(airPods.app.aacpReady.value)
        phone.advance(1.seconds)
    }
}
