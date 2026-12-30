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

package me.kavishdevar.librepods.core.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// TODO: make DeviceComponent, BatteryComponent, and StemPressBud the same with helpers to parse from byte for specific messages
enum class StemPressBud(val value: Byte) {
    LEFT(0x01), RIGHT(0x02);

    companion object {
        fun fromByte(byte: Byte): StemPressBud? = entries.find { it.value == byte }
    }
}

@Serializable
enum class StemPressType(val value: Byte) {
    SINGLE_PRESS(0x05), DOUBLE_PRESS(0x06), TRIPLE_PRESS(0x07), LONG_PRESS(0x08);

    companion object {
        fun fromByte(byte: Byte): StemPressType? = entries.find { it.value == byte }
    }
}

@Serializable
enum class StemAction {
    PLAY_PAUSE,
    PREVIOUS_TRACK,
    NEXT_TRACK,
    DIGITAL_ASSISTANT,
    CYCLE_listening_mode_MODES,

    /** Turns the spatial audio of BudKit on or off. */
    SPATIAL_AUDIO,
    EQUALIZER,
    FLASHLIGHT,

    /** The one of [me.kavishdevar.librepods.core.devices.AppleSettings.stemApp]. */
    OPEN_APP;
    companion object {
        fun fromString(action: String): StemAction? {
            return entries.find { it.name == action }
        }
        val defaultActions: Map<StemPressType, StemAction> = mapOf(
            StemPressType.SINGLE_PRESS to PLAY_PAUSE,
            StemPressType.DOUBLE_PRESS to NEXT_TRACK,
            StemPressType.TRIPLE_PRESS to PREVIOUS_TRACK,
            StemPressType.LONG_PRESS to CYCLE_listening_mode_MODES,
        )
    }
}

/** What was saved by another version may not exist in this one. The press does what it usually does then, and the other settings stay. */
sealed class SavedStemAction(private val press: StemPressType) : KSerializer<StemAction> {
    override val descriptor = PrimitiveSerialDescriptor("StemAction.$press", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: StemAction) = encoder.encodeString(value.name)
    override fun deserialize(decoder: Decoder): StemAction =
        StemAction.fromString(decoder.decodeString()) ?: StemAction.defaultActions.getValue(press)

    object Double : SavedStemAction(StemPressType.DOUBLE_PRESS)
    object Triple : SavedStemAction(StemPressType.TRIPLE_PRESS)
    object Long : SavedStemAction(StemPressType.LONG_PRESS)
}
