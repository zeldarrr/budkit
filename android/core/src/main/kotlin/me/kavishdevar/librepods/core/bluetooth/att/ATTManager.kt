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

package me.kavishdevar.librepods.core.bluetooth.att

import android.bluetooth.BluetoothSocket
import android.os.ParcelUuid
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.core.utils.debugLog
import me.kavishdevar.librepods.core.devices.Device
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

enum class ATTHandle(val value: Int) {
    TRANSPARENCY(0x18),
    LOUD_SOUND_REDUCTION(0x1B),
    HEARING_AID(0x2A)
}

// AirPods drop the whole connection every few seconds if ATT is kept open, so every operation uses a short-lived socket
class ATTManager(
    private val device: Device<*, *, *>,
    private val dispatcher: CoroutineDispatcher
) {
    private val macParts = device.macAddress.value.split(":")
    private val TAG = "ATTManager[${macParts[0]}:${macParts[1]}:${macParts[2]}]"

    private val mutex = Mutex()

    suspend fun readCharacteristic(handle: ATTHandle): ByteArray? = readCharacteristics(handle)[handle]

    suspend fun readCharacteristics(vararg handles: ATTHandle): Map<ATTHandle, ByteArray> {
        val values = mutableMapOf<ATTHandle, ByteArray>()
        withSocket { socket ->
            handles.forEach { handle ->
                socket.request(byteArrayOf(READ_REQUEST, handle.value.toByte(), 0x00), READ_RESPONSE)
                    ?.let { values[handle] = it.copyOfRange(1, it.size) }
            }
        }
        return values
    }

    suspend fun writeCharacteristic(handle: ATTHandle, data: ByteArray): Boolean = withSocket { socket ->
        socket.request(byteArrayOf(WRITE_REQUEST, handle.value.toByte(), 0x00) + data, WRITE_RESPONSE) != null
    } ?: false

    private suspend fun <T> withSocket(block: (BluetoothSocket) -> T): T? = mutex.withLock {
        withContext(dispatcher) {
            val socket = try {
                device.createSocket(ParcelUuid.fromString("00000000-0000-0000-0000-000000000000"), PSM_ATT)
            } catch (e: Exception) {
                Log.e(TAG, "failed to create socket", e)
                return@withContext null
            }

            coroutineScope {
                // connect() and read() block and ignore cancellation, closing the socket is the only way to unblock them
                val timeout = launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        delay(OPERATION_TIMEOUT)
                        Log.w(TAG, "timed out")
                    } finally {
                        // also when the caller is cancelled
                        socket.closeQuietly()
                    }
                }

                try {
                    socket.connect()
                    block(socket)
                } catch (e: IOException) {
                    Log.e(TAG, "ATT operation failed", e)
                    null
                } finally {
                    timeout.cancel()
                    socket.closeQuietly()
                }
            }
        }
    }

    private fun BluetoothSocket.request(pdu: ByteArray, responseOpcode: Byte): ByteArray? {
        debugLog("ATTManager") { "sending: ${pdu.toHexString()}" }
        outputStream.write(pdu)
        outputStream.flush()

        val buffer = ByteArray(1024)
        while (true) {
            val length = inputStream.read(buffer)
            if (length <= 0) return null

            val response = buffer.copyOf(length)
            debugLog("ATTManager") { "received: ${response.toHexString()}" }
            when (response[0]) {
                responseOpcode -> return response
                ERROR_RESPONSE -> return null
            }
        }
    }

    private fun BluetoothSocket.closeQuietly() {
        try {
            close()
        } catch (e: IOException) {
            Log.w(TAG, "failed to close socket", e)
        }
    }

    private companion object {
        const val PSM_ATT = 31

        const val ERROR_RESPONSE: Byte = 0x01
        const val READ_REQUEST: Byte = 0x0A
        const val READ_RESPONSE: Byte = 0x0B
        const val WRITE_REQUEST: Byte = 0x12
        const val WRITE_RESPONSE: Byte = 0x13

        val OPERATION_TIMEOUT = 5.seconds
    }
}
