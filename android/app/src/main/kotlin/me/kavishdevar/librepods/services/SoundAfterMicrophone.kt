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

import android.bluetooth.BluetoothCodecConfig
import android.content.Context
import android.media.AudioManager
import android.os.RemoteException
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.shizuku.IPrivilegedService
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import me.kavishdevar.librepods.utils.isInCall
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SoundAfterMicrophone"

/**
 * When AirPods stop sending their microphone while music plays, one of them often stays silent until they go back to their
 * case. Sending them the sound in another way for a while wakes it up: see [SilentBudRepair].
 */
class SoundAfterMicrophone(context: Context, private val scope: CoroutineScope) {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    fun observe(device: AppleDevice) {
        val repair = SilentBudRepair()
        val address = device.macAddress.value
        scope.keepRunning {
            // what starts to record again during the repair stops it, and it's done after that
            device.isMicrophoneInUse.dropWhile { !it }.collectLatest { isInUse ->
                if (isInUse) return@collectLatest
                // calls don't use this stream, it has to be left alone until they end
                audioManager.isInCall.first { !it }
                if (!device.aacpReady.value) return@collectLatest

                if (ShizukuManager.status.value == ShizukuStatus.READY) withService { service ->
                    repair.run(object : SoundStream {
                        override fun codec() = service.getMediaCodec(address).takeIf { it >= 0 }
                        override fun choose(codec: Int) = service.setMediaCodec(address, codec)
                    })
                } else {
                    // interrupts what is playing, and only works on some phones
                    device.reconnectA2dp()
                }
            }
        }
    }

    /** The privileged process only runs while it's needed. */
    private suspend fun withService(block: suspend (IPrivilegedService) -> Unit) = coroutineScope {
        val services = ShizukuManager.service.stateIn(this, SharingStarted.Eagerly, null)
        try {
            val service = withTimeoutOrNull(5.seconds) { services.filterNotNull().first() }
            if (service != null) block(service) else Log.w(TAG, "nothing can repair the sound")
        } catch (e: RemoteException) {
            Log.w(TAG, "the privileged service died", e)
        } finally {
            coroutineContext.cancelChildren()
        }
    }
}

/** The way the sound is sent, as one of the types of [BluetoothCodecConfig]. */
interface SoundStream {
    /** null when nothing can be played on them. */
    fun codec(): Int?
    fun choose(codec: Int): Boolean
}

/**
 * Seen with AirPods Pro 3: both buds play again as soon as the sound is sent in SBC, and still do after going back to AAC,
 * if that isn't too soon. After half a second, one of them was silent again. After 5 seconds, both played.
 *
 * Only two very short interruptions are heard, since the music goes on in between.
 */
class SilentBudRepair(private val wait: Duration = 5.seconds) {
    /** What to go back to. It's kept when the repair is interrupted, or the other codec would stay. */
    private var usual: Int? = null

    suspend fun run(stream: SoundStream) {
        val codec = usual ?: stream.codec() ?: return
        val other = if (codec == BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC) BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC
        else BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC
        if (!stream.choose(other)) return
        usual = codec
        Log.i(TAG, "waking up both buds")
        delay(wait)
        stream.choose(codec)
        usual = null
    }
}
