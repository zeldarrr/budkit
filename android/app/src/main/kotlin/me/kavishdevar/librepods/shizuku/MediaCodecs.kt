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

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig
import android.bluetooth.BluetoothCodecStatus
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * What the sound is sent to headphones in. Choosing another one opens a new stream, without disconnecting them: what is
 * playing goes on. Needs BLUETOOTH_PRIVILEGED.
 */
@SuppressLint("MissingPermission", "PrivateApi", "DiscouragedPrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi")
internal object MediaCodecs {
    private val adapter: BluetoothAdapter by lazy {
        // processes that aren't started like apps don't have the modules of Android
        if (bluetoothOfShell() == null) Class.forName("android.app.ActivityThread")
            .getDeclaredMethod("initializeMainlineModules").apply { isAccessible = true }.invoke(null)
        bluetoothOfShell() ?: throw IOException("no Bluetooth")
    }

    /** It comes back by itself when Bluetooth is turned off and on. */
    private val profile: BluetoothProfile by lazy {
        val result = CompletableFuture<BluetoothProfile>()
        adapter.getProfileProxy(ShellIdentity.context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                result.complete(proxy)
            }

            override fun onServiceDisconnected(profile: Int) {}
        }, BluetoothProfile.A2DP)
        result.get(3, TimeUnit.SECONDS)
    }

    private fun bluetoothOfShell() = BluetoothManager::class.java.getDeclaredConstructor(Context::class.java)
        .apply { isAccessible = true }.newInstance(ShellIdentity.context).adapter

    fun current(macAddress: String): Int? {
        val device = connected(macAddress) ?: return null
        val status = profile.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java).invoke(profile, device)
        return (status as? BluetoothCodecStatus)?.codecConfig?.codecType
    }

    fun choose(macAddress: String, type: Int): Boolean {
        val device = connected(macAddress) ?: return false
        val config = BluetoothCodecConfig.Builder().setCodecType(type).setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST).build()
        profile.javaClass.getMethod("setCodecConfigPreference", BluetoothDevice::class.java, BluetoothCodecConfig::class.java)
            .invoke(profile, device, config)
        return true
    }

    private fun connected(macAddress: String) = adapter.getRemoteDevice(macAddress)
        .takeIf { profile.getConnectionState(it) == BluetoothProfile.STATE_CONNECTED }
}
