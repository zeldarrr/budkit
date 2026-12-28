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

package me.kavishdevar.librepods.sleep

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.sqrt

/** Whether someone moves the phone: tilting it, walking with it. Not the small movements of a bed. */
internal class MotionDetector {
    private var first: FloatArray? = null

    /** @param acceleration with the one of the gravity, in m/s² */
    fun onSample(acceleration: FloatArray): Boolean {
        val first = first ?: run {
            first = acceleration.copyOf(3)
            return false
        }
        val (x, y, z) = FloatArray(3) { acceleration[it] - first[it] }
        return sqrt(x * x + y * y + z * z) > THRESHOLD
    }

    private companion object {
        // about 10 degrees
        const val THRESHOLD = 1.7f
    }
}

/** Never emits on a phone that can't tell, or when the user doesn't let the app know. */
internal fun Context.movements(): Flow<Unit> = callbackFlow {
    val sensors = getSystemService(SensorManager::class.java)
    val detector = MotionDetector()
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (detector.onSample(event.values)) trySend(Unit)
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {}
    }
    sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_NORMAL) }
    awaitClose { sensors.unregisterListener(listener) }
}
