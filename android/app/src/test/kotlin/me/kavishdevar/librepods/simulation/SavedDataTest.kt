package me.kavishdevar.librepods.simulation

import androidx.navigation3.runtime.NavBackStack
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.AbstractDecoder
import kotlinx.serialization.modules.EmptySerializersModule
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.aacp.types.MagicKeyType
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.apple.AppleCache
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.AppleMetadata
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.database.Converters
import me.kavishdevar.librepods.presentation.navigation.SavedPages
import me.kavishdevar.librepods.presentation.navigation.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** What the app finds in its database when it starts: it can't even open if one of these throws. */
class SavedDataTest {
    private val settings = AppleSettings(
        parametricEq = AppleSettings().parametricEq.copy(isEnabled = true),
        chosenControls = mapOf(ControlCommandIdentifier.LISTENING_MODE_CONFIGS to 7), stemApps = mapOf("LEFT LONG_PRESS" to "com.example")
    )

    private val cache = AppleCache(
        magicKeys = mapOf(MagicKeyType.IRK to ByteArray(16) { it.toByte() }), controlStates = mapOf(ControlCommandIdentifier.LISTENING_MODE to bytes(2))
    )
    private val metadata = AppleMetadata(name = "Écouteurs \uD83C\uDFA7", model = AirPodsModel.AIRPODS_PRO_3, modelNumber = "A3063")

    /** What is saved, and how it's read. */
    private val readers: List<Pair<ByteArray, (ByteArray) -> Any>> = listOf(
        Converters.appleSettingsToBytes(settings) to Converters::bytesToAppleSettings,
        Converters.appleCacheToBytes(cache) to Converters::bytesToAppleCache
    )

    @Test
    fun `everything comes back as it was saved`() {
        assertEquals(settings, Converters.bytesToAppleSettings(Converters.appleSettingsToBytes(settings)))
        assertEquals(metadata, Converters.bytesToAppleMetadata(Converters.appleMetadataToBytes(metadata)))
        val read = Converters.bytesToAppleCache(Converters.appleCacheToBytes(cache))
        assertTrue(read.magicKeys.getValue(MagicKeyType.IRK).contentEquals(cache.magicKeys.getValue(MagicKeyType.IRK)))
        assertTrue(read.controlStates.getValue(ControlCommandIdentifier.LISTENING_MODE).contentEquals(bytes(2)))
    }

    @Test
    fun `nothing at all is the default settings`() {
        assertEquals(AppleSettings(), Converters.bytesToAppleSettings(bytes()))
        assertEquals(AppleCache(), Converters.bytesToAppleCache(bytes()))
    }

    @Test
    fun `cut, damaged and random`() {
        val random = Random(17)
        for ((saved, read) in readers) {
            for (length in saved.indices) read(saved.copyOf(length))
            repeat(5_000) {
                read(saved.copyOf().also { bytes -> repeat(random.nextInt(1, 4)) { bytes[random.nextInt(bytes.size)] = random.nextInt().toByte() } })
            }
            repeat(5_000) { read(random.nextBytes(random.nextInt(0, 60))) }
        }
    }

    @Test
    fun `a name that can't be read doesn't take the settings with it`() {
        val saved = Converters.appleMetadataToBytes(metadata)
        for (length in saved.indices) Converters.bytesToAppleMetadata(saved.copyOf(length))
    }

    @Test
    fun `settings of a newer version keep what this one knows`() {
        // {"earDetectionEnabled": false, "whatever": {"a": [1, 2]}, "postureAlertThreshold": 35}
        fun text(value: String) = bytes(0x60 or value.length).takeIf { value.length < 24 }!! + value.toByteArray()
        val saved = bytes(0xBF) + text("earDetectionEnabled") + bytes(0xF4) + text("whatever") + bytes(0xA1) + text("a") + bytes(0x82, 1, 2) +
            text("postureAlertThreshold") + bytes(0x18, 35) + bytes(0xFF)
        assertEquals(AppleSettings(earDetectionEnabled = false, postureAlertThreshold = 35), Converters.bytesToAppleSettings(saved))
    }

    @Test
    fun `an action that this version doesn't have`() {
        val settings = settings.copy(leftDoublePressAction = StemAction.PLAY_PAUSE, rightLongPressAction = StemAction.EQUALIZER)
        val saved = Converters.appleSettingsToBytes(settings)
        val name = "PLAY_PAUSE".toByteArray()
        val start = (0..saved.size - name.size).first { i -> name.indices.all { saved[i + it] == name[it] } }
        // up to beta 3
        "NEXT_SCENE".toByteArray().copyInto(saved, start)
        assertEquals(settings.copy(leftDoublePressAction = StemAction.NEXT_TRACK), Converters.bytesToAppleSettings(saved))
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun `a page that this version doesn't have`() {
        val pages = NavBackStack<Screen>(Screen.DeviceList, Screen.Tools(MacAddress("00:11:22:33:44:55")))
        val saved = Converters.cbor.encodeToByteArray(SavedPages, pages)
        assertEquals(pages.toList(), Converters.cbor.decodeFromByteArray(SavedPages, saved).toList())
        // Android gives them in another format, that says it the same way
        val gone = object : AbstractDecoder() {
            override val serializersModule = EmptySerializersModule()
            override fun decodeElementIndex(descriptor: SerialDescriptor) = throw SerializationException("no such page")
        }
        assertEquals(listOf<Screen>(Screen.DeviceList), SavedPages.deserialize(gone).toList())
    }
}
