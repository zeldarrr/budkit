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

package me.kavishdevar.librepods.findmy

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import android.util.Log
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "LastPlaces"

/** @param accuracy radius in meters, @param time in milliseconds since 1970 */
@Serializable
data class LastPlace(val latitude: Double, val longitude: Double, val accuracy: Float, val time: Long) {
    /** Opens the map app picked by the user. */
    fun mapIntent(label: String): Intent {
        val position = String.format(Locale.ROOT, "%.6f,%.6f", latitude, longitude)
        return Intent(Intent.ACTION_VIEW, "geo:$position?q=$position(${android.net.Uri.encode(label)})".toUri())
    }
}

enum class LocationAccess {
    /** This version of the app doesn't ask for it. */
    UNSUPPORTED,
    DENIED,

    /** AirPods are rarely lost while looking at the app. */
    ONLY_WHILE_USED,

    /** The location of the phone is turned off, for all apps. */
    TURNED_OFF,
    GRANTED
}

/**
 * Where the AirPods were when they were last heard. It never leaves the phone, and isn't in its backups. Only the last place
 * is kept.
 */
@OptIn(ExperimentalSerializationApi::class)
class LastPlaces(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val file = File(context.noBackupFilesDir, "last_places")

    private val _places = MutableStateFlow(emptyMap<String, LastPlace>())
    val places = _places.asStateFlow()

    init {
        scope.launch {
            mutex.withLock {
                try {
                    if (file.exists()) _places.value = Cbor.decodeFromByteArray<Map<String, LastPlace>>(file.readBytes())
                } catch (e: IOException) {
                    Log.w(TAG, "couldn't read the last places", e)
                } catch (e: SerializationException) {
                    Log.w(TAG, "couldn't read the last places", e)
                }
            }
        }
    }

    fun access(): LocationAccess = when {
        BuildConfig.PLAY_BUILD -> LocationAccess.UNSUPPORTED
        !isGranted(Manifest.permission.ACCESS_FINE_LOCATION) && !isGranted(Manifest.permission.ACCESS_COARSE_LOCATION) ->
            LocationAccess.DENIED
        !isGranted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) -> LocationAccess.ONLY_WHILE_USED
        context.getSystemService(LocationManager::class.java)?.isLocationEnabled != true -> LocationAccess.TURNED_OFF
        else -> LocationAccess.GRANTED
    }

    /** Remembers that the AirPods with this [macAddress] are here. null if the location is unknown. */
    suspend fun remember(macAddress: MacAddress): LastPlace? {
        val location = locate() ?: return null
        val place = LastPlace(location.latitude, location.longitude, location.accuracy, System.currentTimeMillis())
        save { it + (macAddress.value to place) }
        return place
    }

    suspend fun forget(macAddress: MacAddress) = save { it - macAddress.value }

    private suspend fun save(transform: (Map<String, LastPlace>) -> Map<String, LastPlace>) = mutex.withLock {
        _places.update(transform)
        try {
            file.writeBytes(Cbor.encodeToByteArray(_places.value))
        } catch (e: IOException) {
            Log.w(TAG, "couldn't save the last places", e)
        }
    }

    private fun isGranted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // in access
    private suspend fun locate(): Location? {
        if (access() != LocationAccess.GRANTED) return null
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .find { manager.isProviderEnabled(it) } ?: return null

        val request = LocationRequest.Builder(0)
            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
            .setDurationMillis(TIMEOUT.inWholeMilliseconds)
            .build()
        val location = suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            manager.getCurrentLocation(provider, request, signal, context.mainExecutor) { continuation.resume(it) }
        }
        if (location != null) return location

        // inside, there's often no signal: the last known one is close enough if it isn't old
        return manager.getLastKnownLocation(provider)?.takeIf { it.elapsedRealtimeAgeMillis < MAX_AGE.inWholeMilliseconds }
    }

    private companion object {
        val TIMEOUT = 25.seconds
        val MAX_AGE = 3.minutes
    }
}
