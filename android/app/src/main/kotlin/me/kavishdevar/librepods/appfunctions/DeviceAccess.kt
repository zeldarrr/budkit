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

package me.kavishdevar.librepods.appfunctions

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.services.LibrePodsService
import kotlin.time.Duration.Companion.seconds

private const val TAG = "DeviceAccess"

private val SERVICE_TIMEOUT = 5.seconds
private val CONNECTION_TIMEOUT = 20.seconds

// AirPods ignore everything until the first exchanges are over
private val READY_TIMEOUT = 10.seconds

/** The devices of [LibrePodsService], which is started if needed. */
internal class DeviceAccess(private val context: Context) {
    private val service = MutableStateFlow<LibrePodsService?>(null)
    private var isBound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service.value = (binder as? LibrePodsService.LocalBinder)?.getService()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service.value = null
        }
    }

    /** Unlike the address, it says nothing about the AirPods to other apps. */
    @SuppressLint("HardwareIds")
    private val salt = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()

    fun idOf(device: AppleDevice): String = deviceIdOf(device.macAddress.value, salt)

    suspend fun service(): LibrePodsService {
        val application = context.applicationContext as LibrePodsApplication
        if (
            !application.appDataRepository.state.value.hasCompletedOnboarding ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            throw RemoteControlException.SetupNeeded("LibrePods isn't set up yet. The user has to open it first.")
        }

        bind()
        return withTimeoutOrNull(SERVICE_TIMEOUT) { service.filterNotNull().first() }
            ?: throw RemoteControlException.Failed("LibrePods couldn't be started. Opening it may help.")
    }

    suspend fun devices(): List<AppleDevice> = service().devices.value.values.filterIsInstance<AppleDevice>()

    suspend fun device(idOrName: String?): AppleDevice = chooseDevice(
        devices = devices(),
        idOrName = idOrName,
        id = ::idOf,
        name = { it.metadata.value.name },
        isConnected = { it.connectionState.value == ConnectionState.CONNECTED }
    )

    /** AirPods that can receive commands. */
    suspend fun connectedDevice(idOrName: String?): AppleDevice {
        val device = device(idOrName)
        val name = device.metadata.value.name

        val state = withTimeoutOrNull(CONNECTION_TIMEOUT) {
            device.connectionState.first { it != ConnectionState.CONNECTING }
        }
        if (state != ConnectionState.CONNECTED) {
            throw RemoteControlException.NotSupported("\"$name\" isn't connected to this phone, which this needs.")
        }

        withTimeoutOrNull(READY_TIMEOUT) { device.aacpReady.first { it } }
            ?: throw RemoteControlException.Failed("\"$name\" is connected but doesn't answer yet.")
        return device
    }

    @Synchronized
    private fun bind() {
        if (isBound) return
        val intent = Intent(context, LibrePodsService::class.java)
        try {
            // so that it goes on after the app functions are done with it
            context.startForegroundService(intent)
        } catch (e: Exception) {
            Log.w(TAG, "the service can't be started from the background, it only runs for as long as it is used", e)
        }
        isBound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    @Synchronized
    fun close() {
        if (isBound) context.unbindService(connection)
        isBound = false
        service.value = null
    }
}

internal fun AppleDevice.hasCapability(capability: BaseCapability): Boolean =
    capability in AirPodsSpecs.getSpec(metadata.value.model).baseCapabilities

internal fun AppleDevice.requireCapability(capability: BaseCapability, feature: String) {
    if (!hasCapability(capability)) {
        throw RemoteControlException.NotSupported("\"${metadata.value.name}\" doesn't have $feature.")
    }
}
