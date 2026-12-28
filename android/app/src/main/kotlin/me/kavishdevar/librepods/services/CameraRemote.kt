package me.kavishdevar.librepods.services

import android.content.Context
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.repair.Need
import me.kavishdevar.librepods.repair.Repairs
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import me.kavishdevar.librepods.utils.isInCall
import java.io.IOException

private const val TAG = "CameraRemote"

/** Takes pictures from the stem of AirPods, by pressing the shutter button through Shizuku or root. */
class CameraRemote(private val context: Context, private val scope: CoroutineScope) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val isInCall = context.getSystemService(AudioManager::class.java).isInCall

    /** The accessibility service knows which app is open. Without it, any app using a camera counts, except in calls. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val isCameraOpen: Flow<Boolean> = LibrePodsAccessibilityService.instance.flatMapLatest { service ->
        // switching between the front and the back camera releases it for a moment
        val isInUse = isCameraInUse().delayFalse(1.seconds)
        if (service != null) {
            // Another window can show up while the camera app starts, or over it. So once it uses the camera, only
            // releasing it means that it's closed.
            combine(isInUse, LibrePodsAccessibilityService.isCameraOpen.delayFalse(2.seconds), ::Pair)
                .scan(false) { wasOpen, (isInUse, isCameraApp) -> isInUse && (wasOpen || isCameraApp) }
        } else combine(isInUse, isInCall) { isInUse, isInCall -> isInUse && !isInCall }
    }

    private val _isActive = MutableStateFlow(false)

    /** Whether the camera is open and the user wants to control it from AirPods. */
    val isActive = _isActive.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(device: AppleDevice) {
        scope.keepRunning {
            combine(device.aacpReady, device.settings) { ready, settings -> ready && settings.cameraAction != null }
                .distinctUntilChanged()
                .flatMapLatest { isEnabled -> if (isEnabled) isCameraOpen else flowOf(false) }
                .distinctUntilChanged()
                .collectLatest { isActive ->
                    Log.d(TAG, "active: $isActive")
                    _isActive.value = isActive
                    // keeps the privileged process ready, starting it for each picture would be too slow
                    if (isActive) ShizukuManager.service.collect {}
                }
        }
    }

    fun pressShutter() {
        scope.launch {
            val service = if (ShizukuManager.status.value == ShizukuStatus.READY) {
                // it may still be starting if the camera was just opened
                withTimeoutOrNull(3.seconds) { ShizukuManager.service.filterNotNull().first() }
            } else null

            try {
                if (service?.pressKey(KeyEvent.KEYCODE_CAMERA) == true) return@launch
            } catch (e: RemoteException) {
                Log.w(TAG, "the privileged service died", e)
            }

            pressShutterAsRoot()
        }
    }

    private fun pressShutterAsRoot() {
        try {
            Runtime.getRuntime().exec(arrayOf("su", "-c", "input keyevent ${KeyEvent.KEYCODE_CAMERA}"))
        } catch (e: IOException) {
            Log.w(TAG, "couldn't press the camera shutter, neither Shizuku nor root is available", e)
            // the camera stays in front, it may be for a picture that can't wait
            Repairs.notify(context, Need.SHIZUKU, listOf(R.string.camera_remote))
            // otherwise nothing tells why there is no picture
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, R.string.camera_control_shizuku_needed, Toast.LENGTH_LONG).show()
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Flow<Boolean>.delayFalse(duration: Duration) = transformLatest {
        if (!it) delay(duration)
        emit(it)
    }

    private fun isCameraInUse(): Flow<Boolean> = callbackFlow {
        val camerasInUse = mutableSetOf<String>()
        val callback = object : CameraManager.AvailabilityCallback() {
            override fun onCameraAvailable(cameraId: String) {
                camerasInUse -= cameraId
                trySend(camerasInUse.isNotEmpty())
            }

            override fun onCameraUnavailable(cameraId: String) {
                camerasInUse += cameraId
                trySend(camerasInUse.isNotEmpty())
            }
        }
        trySend(false)
        cameraManager.registerAvailabilityCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose { cameraManager.unregisterAvailabilityCallback(callback) }
    }.conflate()
}
