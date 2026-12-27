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

package me.kavishdevar.librepods.core.utils

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.kavishdevar.librepods.core.data.apple.AppleMotionReport
import me.kavishdevar.librepods.core.devices.DeviceComponent
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

object HeadTracking {
    private const val TAG = "AppleMotionReport"
    private const val SERVICE_HEADER_SIZE = 9
    private const val LEGACY_VERSION = 3
    private const val LEGACY_REPORT_SIZE = 49
    private const val COMPACT_REPORT_SIZE = 47
    private const val DROP_FLAG = 0x0080
    private const val GYRO_BIAS_FLAG = 0x0200

    // the orientation starts from scratch after a pause, or when the other bud takes over
    private const val MAX_GAP_US = 2_000_000L
    private const val MAX_STEP = 1.0f // rad, heads don't turn that much between two reports

    private val _motionReport = MutableStateFlow<AppleMotionReport?>(null)
    val motionReport = _motionReport.asStateFlow()

    private val _referenceQuaternion = MutableStateFlow<FloatArray?>(null)
    val referenceQuaternion = _referenceQuaternion.asStateFlow()

    private val _headQuaternion = MutableStateFlow(floatArrayOf(0f, 0f, 0f, 1f))
    val headQuaternion = _headQuaternion.asStateFlow()

    fun recenter() {
        _motionReport.value?.quaternion?.let { rawQ ->
            if (!(rawQ[0] == 0f && rawQ[1] == 0f && rawQ[2] == 0f && rawQ[3] == 1f)) {
                _referenceQuaternion.value = rawQ.toFloatArray()
            }
        }
    }

    private var primary: DeviceComponent? = null
    private var headFrame = HeadFrame.LEFT

    /** @param primary the bud that should be sending the reports */
    fun updateFromPayload(payload: ByteArray, primary: DeviceComponent): Boolean {
        if (payload.size < SERVICE_HEADER_SIZE) {
            Log.w(TAG, "Motion payload too short for service header: ${payload.size} bytes")
            return false
        }

        val reportSize = payload.size - SERVICE_HEADER_SIZE
        if (reportSize == 0) return false
        val version = payload[SERVICE_HEADER_SIZE].toInt() and 0xFF
        val validSize = (version == LEGACY_VERSION && reportSize == LEGACY_REPORT_SIZE) ||
            (version >= 4 && reportSize == COMPACT_REPORT_SIZE)
        if (!validSize) {
            Log.w(TAG, "Unknown motion report layout: version=$version, size=$reportSize, payload=${payload.toHexString()}")
            return false
        }

        // around 50 reports per second: read in place, and use lists backed by a FloatArray rather than boxed values
        fun u8(offset: Int) = payload[SERVICE_HEADER_SIZE + offset].toInt() and 0xFF
        fun u16(offset: Int): Int = u8(offset) or (u8(offset + 1) shl 8)
        fun s16(offset: Int): Int = u16(offset).let { if (it and 0x8000 != 0) it - 0x10000 else it }
        fun u32(offset: Int): UInt = u16(offset).toUInt() or (u16(offset + 2).toUInt() shl 16)
        fun s8(offset: Int): Int = payload[SERVICE_HEADER_SIZE + offset].toInt()
        fun vector16(offset: Int, scale: Float): List<Float> =
            floatArrayOf(s16(offset) * scale, s16(offset + 2) * scale, s16(offset + 4) * scale).asList()

        val flags = u16(1)
        val timestamp = u32(3).toULong() or (u32(7).toULong() shl 32)
        val sequence = u16(45)
        val dropped = flags and DROP_FLAG != 0

        val qx = s16(11) / 32767f
        val qy = s16(13) / 32767f
        val qz = s16(15) / 32767f
        val qw = sqrt((1f - qx * qx - qy * qy - qz * qz).coerceAtLeast(0f))
        val norm = sqrt(qx * qx + qy * qy + qz * qz + qw * qw)
        val x = if (norm == 0f) 0f else qx / norm
        val y = if (norm == 0f) 0f else qy / norm
        val z = if (norm == 0f) 0f else qz / norm
        val w = if (norm == 0f) 1f else qw / norm

        val pitch = Math.toDegrees(atan2(2.0 * (w * x + y * z), 1.0 - 2.0 * (x * x + y * y))).toFloat()
        val yaw = Math.toDegrees(atan2(2.0 * (w * z + x * y), 1.0 - 2.0 * (y * y + z * z))).toFloat()

        val covariance = if (version < 5) {
            floatArrayOf(u16(23) * (1f / 8388608f), u16(25) * (1f / 8388608f), u16(27) * (1f / 8388608f)).asList()
        } else {
            val value = u16(23) * (1f / 8388608f)
            floatArrayOf(value, value, value).asList()
        }
        val hasAuxiliaryStatus = version > 5
        val auxiliaryStatus = if (hasAuxiliaryStatus) u8(25) else null
        val hasGyroBias = version >= 5 && flags and GYRO_BIAS_FLAG != 0 &&
            (s8(26) != 0 || s8(27) != 0 || s8(28) != 0)
        val gyroBias = if (hasGyroBias) floatArrayOf(s8(26) / 127f, s8(27) / 127f, s8(28) / 127f).asList() else null
        val noise = Float.fromBits(u32(41).toInt())
        val quiescentMode = when {
            flags and 0x4000 != 0 -> 1
            flags and 0x8000 != 0 -> 2
            else -> 0
        }

        val isIdentity = x == 0f && y == 0f && z == 0f && w == 1f
        val attitude = floatArrayOf(x, y, z, w).asList()
        val restarted = !dropped && !isIdentity && hasRestarted(attitude, timestamp.toLong())
        if (!dropped && !isIdentity && (restarted || primary != this.primary)) {
            this.primary = primary
            headFrame = HeadFrame.of(primary, attitude)
        }

        val parsed = AppleMotionReport(
            version = version,
            flags = flags,
            sensorTimestampUs = timestamp,
            quaternion = attitude,
            rotationRate = vector16(17, 1f / 512f),
            biasCovariance = covariance,
            auxiliaryStatus = auxiliaryStatus,
            gyroBias = gyroBias,
            userAcceleration = vector16(29, 1f / 1024f),
            filteredAcceleration = vector16(35, 1f / 1024f),
            quiescentNoise = noise,
            quiescentMode = quiescentMode,
            sequence = sequence,
            pitchDegrees = pitch,
            yawDegrees = yaw,
            dropped = dropped,
            headFrame = headFrame
        )

        debugLog(TAG) {
            "serviceHeader=${payload.toHexString(endIndex = SERVICE_HEADER_SIZE)} ${parsed.toDebugString()}"
        }
        if (dropped) return false
        // before the report, for those who use both
        if (restarted) _referenceQuaternion.value = floatArrayOf(x, y, z, w)
        _motionReport.value = parsed

        if (!isIdentity) {
            if (_referenceQuaternion.value == null) {
                _referenceQuaternion.value = floatArrayOf(x, y, z, w)
            }
            val r = _referenceQuaternion.value!!

            // conjugate(reference) * quaternion
            val rx = -r[0]
            val ry = -r[1]
            val rz = -r[2]
            val rw = r[3]
            val sx = rw * x + rx * w + ry * z - rz * y
            val sy = rw * y - rx * z + ry * w + rz * x
            val sz = rw * z + rx * y - ry * x + rz * w
            val sw = rw * w - rx * x - ry * y - rz * z

            // as seen by someone who faces the user
            val (right, forward, up) = headFrame.toHead(listOf(sx, sy, sz))
            _headQuaternion.value = floatArrayOf(-right, up, forward, sw)
        }

        PostureTracker.evaluatePosture(parsed)

        return true
    }

    private fun hasRestarted(attitude: List<Float>, timestampUs: Long): Boolean {
        val last = _motionReport.value ?: return true
        val (x, y, z, w) = last.quaternion
        if (x == 0f && y == 0f && z == 0f && w == 1f) return true
        if (abs(timestampUs - last.sensorTimestampUs.toLong()) > MAX_GAP_US) return true

        val similarity = abs(x * attitude[0] + y * attitude[1] + z * attitude[2] + w * attitude[3])
        return 2 * acos(similarity.coerceAtMost(1f)) > MAX_STEP
    }

    fun reset() {
        _motionReport.value = null
    }
}
