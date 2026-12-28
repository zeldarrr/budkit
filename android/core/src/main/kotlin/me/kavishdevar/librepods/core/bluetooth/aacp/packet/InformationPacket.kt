package me.kavishdevar.librepods.core.bluetooth.aacp.packet

import android.util.Log
import me.kavishdevar.librepods.core.bluetooth.aacp.types.MessageOpcode
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleMetadata
import me.kavishdevar.librepods.core.devices.PacketDestination

private const val TAG = "InformationPacket"

data class InformationPacket(
    val metadata: AppleMetadata,
    override val payload: ByteArray
): AACPPacket {
    override val destination: PacketDestination = PacketDestination.HOST

    override val type: AACPPacketType = AACPPacketType.MESSAGE
    override val service: Byte = 0x04

    override val opcode = MessageOpcode.INFORMATION

    companion object {
        fun parse(
            packet: ByteArray,
        ): InformationPacket {
            val payload = packet.copyOfRange(6, packet.size)

            var index = startOfStrings(payload)

            val strings = mutableListOf<String>()
            // AirPods can have no name, and what comes next isn't their name then
            if (index < payload.size && payload[index] == 0x00.toByte()) strings.add("")
            while (index < payload.size) {
                // skip 0x00 bytes
                while (index < payload.size && payload[index] == 0x00.toByte()) index++
                if (index >= payload.size) break
                val start = index
                // find next 0x00 byte
                while (index < payload.size && payload[index] != 0x00.toByte()) index++
                val str = payload.sliceArray(start until index).decodeToString()
                strings.add(str)
            }

            // some of them are serial numbers
            Log.i(TAG, "parsed ${strings.size} strings")

            require(strings.size >= 2) { "Information packet too short: ${strings.size} strings" }

            val model = AirPodsModel.fromModelNumber(strings[1])

            return InformationPacket(
                metadata = AppleMetadata(
                    name = strings.getOrNull(0) ?: "",
                    model = model,
                    modelName = AirPodsSpecs.getSpec(model).displayName,
                    modelNumber = strings.getOrNull(1) ?: "",
                    manufacturer = strings.getOrNull(2) ?: "",
                    serialNumber = strings.getOrNull(3) ?: "",
                    leftSerialNumber = strings.getOrNull(8) ?: "",
                    rightSerialNumber = strings.getOrNull(9) ?: "",
                    version1 = strings.getOrNull(4) ?: "",
                    version2 = strings.getOrNull(5) ?: "",
                    version3 = strings.getOrNull(10) ?: "",
                    hardwareRevision = strings.getOrNull(6) ?: "",
                    updaterIdentifier = strings.getOrNull(7) ?: ""
                ),
                payload = payload
            )
        }

        private fun startOfStrings(payload: ByteArray): Int {
            // a type, the size of the rest in two bytes, 04 and 00. A long name makes the second byte of the size different from 0
            if (payload.size > 5 && payload[3] == 0x04.toByte() && payload[4] == 0x00.toByte()) return 5

            // the header of other AirPods, if there is one: two values that end with 0
            var index = 0
            repeat(2) {
                while (index < payload.size && payload[index] != 0x00.toByte()) index++
                while (index < payload.size && payload[index] == 0x00.toByte()) index++
            }
            return index
        }
    }
}

