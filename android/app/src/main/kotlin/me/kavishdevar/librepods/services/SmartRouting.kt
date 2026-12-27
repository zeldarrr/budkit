package me.kavishdevar.librepods.services

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.aacp.types.AppleEvent
import me.kavishdevar.librepods.core.bluetooth.aacp.types.AudioSourceType
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.utils.redactMac
import me.kavishdevar.librepods.data.xposed.XposedRemotePrefProvider
import me.kavishdevar.librepods.presentation.overlays.IslandType
import me.kavishdevar.librepods.utils.MediaController
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SmartRouting"

/**
 * Shares AirPods between this phone and another host connected at the same time.
 *
 * AirPods only allow a second host when this one identifies as an Apple device, so everything here is a no-op unless
 * the VendorID hook is enabled. [scope] must not run on the main thread, reading the local address may invoke su.
 */
class SmartRouting(
    private val context: Context,
    private val scope: CoroutineScope,
    private val showIsland: (device: AppleDevice, type: IslandType, reversed: Boolean, otherDeviceName: String?) -> Unit
) {
    private val isEnabled: Boolean
        get() = XposedRemotePrefProvider.create().getBoolean("vendor_id_hook", false)

    // the other host asked for the audio back; don't take it again until the user moves it here
    private val reversedDevices = mutableSetOf<MacAddress>()

    private val localMac: String? by lazy { readLocalMac() }

    fun observe(device: AppleDevice) {
        scope.keepRunning {
            device.events.collect { event ->
                if (!isEnabled) return@collect
                when (event) {
                    is AppleEvent.OwnershipToFalseRequest -> onOwnershipRequested(device, event)
                    is AppleEvent.ShowNearbyUi -> showIsland(
                        device,
                        IslandType.MOVED_TO_OTHER_DEVICE,
                        false,
                        device.hostName(event.sender)
                    )
                    is AppleEvent.StemPress, AppleEvent.SleepDetected -> {}
                }
            }
        }

        scope.keepRunning {
            var previouslyOwned = device.state.value.owns
            device.state.map { it.owns }.distinctUntilChanged().collect { owns ->
                if (previouslyOwned && !owns && isEnabled) onOwnershipLost(device)
                previouslyOwned = owns
            }
        }

        scope.keepRunning {
            device.state.map { it.audioSource }.distinctUntilChanged().collect { source ->
                if (source.type == AudioSourceType.NONE || !isEnabled) return@collect
                val localMac = localMac ?: return@collect
                if (source.mac.value != localMac) {
                    Log.d(TAG, "another host is the audio source, giving up ownership")
                    device.setControlCommand(ControlCommandIdentifier.OWNS_CONNECTION, 0x00.toByte())
                }
            }
        }

        scope.keepRunning {
            var knownHosts = emptySet<MacAddress>()
            device.state.map { state -> state.connectedDevices.map { it.macAddress }.toSet() }
                .distinctUntilChanged()
                .collect { hosts ->
                    val newHosts = hosts - knownHosts
                    knownHosts = hosts
                    if (newHosts.isEmpty() || !isEnabled) return@collect
                    val localMac = localMac ?: return@collect
                    newHosts.filter { it.value != localMac }.forEach { host ->
                        device.aacp.sendMediaInformationNewDevice(localMac, host.value)
                        device.aacp.sendAddTiPiDevice(localMac, host.value)
                    }
                }
        }
    }

    fun onPlaybackChanged(device: AppleDevice, isActive: Boolean) {
        scope.launch {
            if (!isEnabled) return@launch
            localMac?.let { device.aacp.sendMediaInformataion(it, isActive) }
        }
    }

    fun takeOver(device: AppleDevice, resumeMusic: Boolean) {
        scope.launch {
            if (!isEnabled) return@launch
            val localMac = localMac ?: return@launch
            val state = device.state.value

            if (state.connectedDevices.none { it.macAddress.value != localMac }) return@launch
            if (device.macAddress in reversedDevices) {
                Log.d(TAG, "not taking over, the other host reversed the last takeover")
                return@launch
            }

            val owns = state.controlStates[ControlCommandIdentifier.OWNS_CONNECTION]?.getOrNull(0) == 0x01.toByte()
            val otherHostPlaying = state.audioSource.type != AudioSourceType.NONE && state.audioSource.mac.value != localMac
            if (owns && !otherHostPlaying) return@launch

            Log.i(TAG, "taking over ${device.macAddress.toRedactedString()}")
            device.setControlCommand(ControlCommandIdentifier.OWNS_CONNECTION, 0x01.toByte())
            device.aacp.sendMediaInformataion(localMac)
            device.aacp.sendSmartRoutingShowUI(localMac)
            device.aacp.sendHijackRequest(localMac)
            device.connectAudio()
            showIsland(device, IslandType.CONNECTED, false, null)

            if (resumeMusic) {
                delay(500.milliseconds) // A2DP takes time to connect, and AirPods pause the media once it is
                MediaController.sendPlay(replayWhenPaused = true)
                delay(1.seconds)
                MediaController.sendPlay(force = true)
            }
        }
    }

    fun onDisconnected(device: AppleDevice) {
        reversedDevices -= device.macAddress
    }

    private fun onOwnershipRequested(device: AppleDevice, event: AppleEvent.OwnershipToFalseRequest) {
        Log.i(TAG, "${event.sender.redactMac()} took over, reversed: ${event.reverseTapped}")
        if (event.reverseTapped) reversedDevices += device.macAddress

        device.setControlCommand(ControlCommandIdentifier.OWNS_CONNECTION, 0x00.toByte())
        MediaController.sendPause()
        device.disconnectAudio()
        showIsland(
            device,
            IslandType.MOVED_TO_OTHER_DEVICE,
            event.reverseTapped,
            device.hostName(event.sender)
        )
    }

    private fun onOwnershipLost(device: AppleDevice) {
        Log.i(TAG, "ownership lost for ${device.macAddress.toRedactedString()}")
        MediaController.recentlyLostOwnership = true
        scope.launch {
            delay(3.seconds)
            MediaController.recentlyLostOwnership = false
        }
        MediaController.sendPause()
        MediaController.pausedForOtherDevice = true
        device.disconnectAudio()
    }

    private fun AppleDevice.hostName(mac: String): String? =
        state.value.connectedDevices.find { it.macAddress.value == mac }?.type

    @SuppressLint("MissingPermission", "HardwareIds")
    private fun readLocalMac(): String? {
        val address = if (context.checkSelfPermission(LOCAL_MAC_ADDRESS) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        ) {
            context.getSystemService(BluetoothManager::class.java).adapter.address
        } else {
            try {
                val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "settings get secure bluetooth_address"))
                process.inputStream.bufferedReader().use { it.readLine() }.takeIf { process.waitFor() == 0 }
            } catch (e: Exception) {
                Log.w(TAG, "couldn't read the local address, probably not rooted", e)
                null
            }
        }

        return address?.trim()?.uppercase()?.takeIf { it.matches(Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}")) }
            .also { if (it == null) Log.w(TAG, "local address unavailable, multi-device is disabled") }
    }

    private companion object {
        const val LOCAL_MAC_ADDRESS = "android.permission.LOCAL_MAC_ADDRESS"
    }
}
