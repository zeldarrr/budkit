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

package me.kavishdevar.librepods.services

import android.content.ActivityNotFoundException
import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.repair.Need
import me.kavishdevar.librepods.repair.Repairs
import me.kavishdevar.librepods.scenes.label
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import kotlin.time.Duration.Companion.seconds

private const val TAG = "StemShortcuts"

/** What presses on AirPods can do on the phone, besides controlling media. They say what they did, nobody sees a switch. */
internal class StemShortcuts(private val context: Context) {
    suspend fun toggleSpatialAudio(device: AppleDevice) {
        // it isn't heard without Shizuku, even if it's on: they want to hear it then, not to turn it off
        val isWaiting = ShizukuManager.status.value != ShizukuStatus.READY
        val isOn = isWaiting || !device.settings.value.mediaSpatializerEnabled
        device.updateSettings { it.copy(mediaSpatializerEnabled = isOn) }
        if (isWaiting) {
            // it starts by itself after that
            Repairs.ask(context, Need.SHIZUKU, listOf(R.string.media_spatializer))
            return say(R.string.shortcut_needs_shizuku)
        }
        say(if (isOn) R.string.shortcut_spatial_audio_on else R.string.shortcut_spatial_audio_off)
    }

    suspend fun toggleEqualizer(device: AppleDevice) {
        val isOn = !device.settings.value.parametricEq.isEnabled
        device.updateSettings { it.copy(parametricEq = it.parametricEq.copy(isEnabled = isOn)) }
        say(if (isOn) R.string.shortcut_equalizer_on else R.string.shortcut_equalizer_off)
        if (isOn && device.settings.value.parametricEq.isExact && ShizukuManager.status.value != ShizukuStatus.READY) {
            Repairs.ask(context, Need.SHIZUKU, listOf(R.string.equalizer))
        }
    }

    suspend fun nextScene(device: AppleDevice) {
        val next = device.settings.value.activeScene.let { active ->
            if (active == null) SceneKind.entries.first() else SceneKind.entries.getOrNull(active.kind.ordinal + 1)
        }
        if (next == null) device.stopScene() else device.startScene(next)
        say(next?.label ?: R.string.scene_off)
    }

    suspend fun toggleFlashlight() {
        val cameraManager = context.getSystemService(CameraManager::class.java)
        try {
            val camera = cameraManager.cameraIdList.firstOrNull { id ->
                val characteristics = cameraManager.getCameraCharacteristics(id)
                characteristics[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true &&
                    characteristics[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK
            }
            // null while the camera is used
            val isOn = camera?.let { withTimeoutOrNull(1.seconds) { cameraManager.isTorchOn(it) } }
            if (isOn == null) say(R.string.shortcut_flashlight_unavailable) else cameraManager.setTorchMode(camera, !isOn)
        } catch (e: CameraAccessException) {
            Log.w(TAG, "couldn't use the flashlight", e)
            say(R.string.shortcut_flashlight_unavailable)
        }
    }

    suspend fun openApp(packageName: String?) {
        val intent = packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }
        val component = intent?.component ?: return say(R.string.shortcut_app_missing)

        if (ShizukuManager.status.value == ShizukuStatus.READY) {
            try {
                val service = withTimeoutOrNull(3.seconds) { ShizukuManager.service.filterNotNull().first() }
                if (service?.openActivity(component.flattenToString()) == true) return
            } catch (e: RemoteException) {
                Log.w(TAG, "the privileged service died", e)
            }
        }

        // Android silently ignores this from the background without one of these
        val accessibilityService = LibrePodsAccessibilityService.instance.value
        if (accessibilityService == null && !Settings.canDrawOverlays(context)) {
            Repairs.ask(context, Need.OPEN_APPS)
            return say(R.string.shortcut_app_not_allowed)
        }
        try {
            (accessibilityService ?: context).startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "$packageName is gone", e)
            say(R.string.shortcut_app_missing)
        }
    }

    private suspend fun say(@StringRes text: Int) = withContext(Dispatchers.Main) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}

private suspend fun CameraManager.isTorchOn(camera: String): Boolean = callbackFlow {
    val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == camera) trySend(enabled)
        }
    }
    // this gives the current state right away
    registerTorchCallback(callback, Handler(Looper.getMainLooper()))
    awaitClose { unregisterTorchCallback(callback) }
}.first()
