package me.kavishdevar.librepods.database

import android.util.Log
import androidx.room3.ColumnTypeConverter
import com.materialkolor.PaletteStyle
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.data.apple.AppleCache
import me.kavishdevar.librepods.core.devices.AppleMetadata
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.data.app.AccessibilitySettings
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.data.app.IslandSettings
import me.kavishdevar.librepods.data.app.ProximityCardSettings
import kotlin.time.Instant

object Converters {
    val cbor = Cbor {
        ignoreUnknownKeys = true
    }

    /** The app couldn't even start anymore with settings that can't be read. The default ones are better than that. */
    private inline fun <reified T> decodeOr(bytes: ByteArray, default: () -> T): T = try {
        cbor.decodeFromByteArray(bytes)
    } catch (e: IllegalArgumentException) {
        // a SerializationException is one
        Log.e("Converters", "couldn't read ${T::class.simpleName}, back to the default", e)
        default()
    }

    @ColumnTypeConverter
    fun macAddressToString(mac: MacAddress): String = mac.value

    @ColumnTypeConverter
    fun stringToMacAddress(value: String): MacAddress = MacAddress(value)

    @ColumnTypeConverter
    fun appleSettingsToBytes(settings: AppleSettings): ByteArray =
        cbor.encodeToByteArray(settings)

    @ColumnTypeConverter
    fun bytesToAppleSettings(bytes: ByteArray): AppleSettings =
        decodeOr(bytes) { AppleSettings() }

    @ColumnTypeConverter
    fun appleMetadataToBytes(metadata: AppleMetadata): ByteArray =
        cbor.encodeToByteArray(metadata)

    @ColumnTypeConverter
    fun bytesToAppleMetadata(bytes: ByteArray): AppleMetadata =
        decodeOr(bytes) { AppleMetadata() }

    @ColumnTypeConverter
    fun appleCacheToBytes(cache: AppleCache): ByteArray =
        cbor.encodeToByteArray(cache)

    @ColumnTypeConverter
    fun bytesToAppleCache(bytes: ByteArray): AppleCache =
        decodeOr(bytes) { AppleCache() }

    @ColumnTypeConverter
    fun kotlinInstantToLong(instant: Instant): Long =
        instant.toEpochMilliseconds()

    @ColumnTypeConverter
    fun longToKotlinInstant(millis: Long): Instant =
        Instant.fromEpochMilliseconds(millis)

    @ColumnTypeConverter
    fun accessibilitySettingsToBytes(settings: AccessibilitySettings): ByteArray =
        cbor.encodeToByteArray(settings)

    @ColumnTypeConverter
    fun bytesToAccessibilitySettings(bytes: ByteArray): AccessibilitySettings =
        decodeOr(bytes) { AccessibilitySettings() }

    @ColumnTypeConverter
    fun lookToBytes(look: Look): ByteArray =
        cbor.encodeToByteArray(look)

    @ColumnTypeConverter
    fun bytesToLook(bytes: ByteArray): Look =
        decodeOr(bytes) { Look() }

    @ColumnTypeConverter
    fun islandSettingsToByte(settings: IslandSettings): ByteArray =
        cbor.encodeToByteArray(settings)

    @ColumnTypeConverter
    fun bytesToIslandSettings(bytes: ByteArray): IslandSettings =
        decodeOr(bytes) { IslandSettings() }

    @ColumnTypeConverter
    fun proximityCardSettingsToByte(settings: ProximityCardSettings): ByteArray =
        cbor.encodeToByteArray(settings)

    @ColumnTypeConverter
    fun bytesToProximityCardSettings(bytes: ByteArray): ProximityCardSettings =
        decodeOr(bytes) { ProximityCardSettings() }

    @ColumnTypeConverter
    fun paletteStyleToString(style: PaletteStyle): String =
        style.name

    @ColumnTypeConverter
    fun stringToPaletteStyle(name: String): PaletteStyle =
        PaletteStyle.parse(name)
}
