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

package me.kavishdevar.librepods.shizuku

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Events of include/uapi/linux/uhid.h, and reports of the Android head tracker HID protocol. */
object HeadTrackerHid {
    const val UHID_GET_REPORT = 9
    const val UHID_SET_REPORT = 13
    private const val UHID_GET_REPORT_REPLY = 10
    private const val UHID_CREATE2 = 11
    private const val UHID_INPUT2 = 12
    private const val UHID_SET_REPORT_REPLY = 14

    const val REPORT_INPUT = 1
    const val REPORT_IDENTITY = 2

    // The last field allows 0 to 127, the HAL rejects anything above
    const val MAX_DISCONTINUITY_COUNT = 127

    // struct uhid_event: u32 type, then struct uhid_create2_req, the biggest member of its union
    const val EVENT_SIZE = 4 + 128 + 64 + 64 + 2 + 2 + 4 * 4 + 4096

    private const val BUS_VIRTUAL = 0x06
    private const val EIO = 5

    // exactly 23 characters, which is what tells the HAL that this is a head tracker
    private const val PROTOCOL_IDENTIFIER = "#AndroidHeadTracker#1.0"

    // From O-Pose (https://github.com/fengkaobanli/O-Pose), MIT License, Copyright (c) 2026 SpazPeek Contributors
    val descriptor = (
        // feature report 2: protocol identifier, persistent unique id
        "052009e1a1018502" +
            "0a08031500257f75089517b103" +
            "0a02031580257f75089510b103" +
            // feature report 1: reporting state, power state, report interval
            "8501" +
            "0a16031500250175019501a1020a40080a4108b100c0" +
            "0a19031500250175019501a1020a55080a5108b100c0" +
            "0a0e031500253f350a456475069501660110550db102" +
            // input report 1: rotation vector, angular velocity, discontinuity count
            "0a440516018026ff7f37604f46ed47a1b0b9125508751095038102" +
            "0a450516018026ff7f35e045205500751095038102" +
            "0a46051500257f350045005500750895018102c0"
        ).hexToByteArray()

    fun createEvent(macAddress: String): ByteArray = event(EVENT_SIZE, UHID_CREATE2) {
        val nameStart = position()
        put(PROTOCOL_IDENTIFIER.toByteArray())
        position(nameStart + 128 + 64) // name, phys
        val uniqueIdStart = position()
        put("bt:${macAddress.replace(":", "")}".toByteArray())
        position(uniqueIdStart + 64)
        putShort(descriptor.size.toShort())
        putShort(BUS_VIRTUAL.toShort())
        putInt(0x1234) // vendor
        putInt(0x5678) // product
        putInt(0x0100) // version
        putInt(0) // country
        put(descriptor)
    }

    fun inputEvent(pose: IntArray, discontinuityCount: Int): ByteArray {
        require(pose.size == 6)
        return event(4 + 2 + 14, UHID_INPUT2) {
            putShort(14)
            put(REPORT_INPUT.toByte())
            pose.forEach { putShort(it.coerceIn(-32767, 32767).toShort()) }
            put(discontinuityCount.coerceIn(0, MAX_DISCONTINUITY_COUNT).toByte())
        }
    }

    // the unique id ties the sensor to the audio device with this address
    fun identityReport(macAddress: ByteArray): ByteArray =
        byteArrayOf(REPORT_IDENTITY.toByte()) + PROTOCOL_IDENTIFIER.toByteArray() +
            ByteArray(8) + "BT".toByteArray() + macAddress

    fun getReportReply(id: Int, report: ByteArray?): ByteArray {
        val data = report ?: ByteArray(0)
        return event(4 + 4 + 2 + 2 + data.size, UHID_GET_REPORT_REPLY) {
            putInt(id)
            putShort(if (report != null) 0 else EIO.toShort())
            putShort(data.size.toShort())
            put(data)
        }
    }

    fun setReportReply(id: Int): ByteArray = event(4 + 4 + 2, UHID_SET_REPORT_REPLY) {
        putInt(id)
        putShort(0)
    }

    private inline fun event(size: Int, type: Int, block: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(type)
            block()
        }.array()
}
