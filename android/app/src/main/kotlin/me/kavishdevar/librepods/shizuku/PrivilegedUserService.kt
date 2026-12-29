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

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.annotation.Keep
import java.io.IOException
import kotlin.system.exitProcess
import me.kavishdevar.librepods.audio.SoundLevels
import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.data.EqBandType
import me.kavishdevar.librepods.core.data.SpatialProfile

private const val TAG = "LibrePodsPrivileged"

// like a launcher does: a new task, or the one it already has
private val OPEN_FLAGS = (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED).toString()

/**
 * Runs in its own process, started by Shizuku with the shell identity. The shell can use /dev/uhid and holds
 * MODIFY_AUDIO_ROUTING, neither of which a regular app can get.
 */
@Keep
class PrivilegedUserService @Keep constructor() : IPrivilegedService.Stub() {
    private var headTracker: UhidHeadTracker? = null
    private var microphone: MicrophoneInjector? = null
    private var mediaSpatializer: MediaSpatializer? = null

    override fun linkToClient(client: IBinder) {
        client.linkToDeath({
            Log.i(TAG, "the app died, exiting")
            destroy()
        }, 0)
    }

    @Synchronized
    override fun startHeadTracker(macAddress: String): Boolean {
        stopHeadTracker()
        return try {
            headTracker = UhidHeadTracker(macAddress)
            true
        } catch (e: Exception) {
            Log.e(TAG, "couldn't create the head tracker", e)
            false
        }
    }

    override fun sendHeadPose(pose: IntArray, discontinuityCount: Int) {
        try {
            mediaSpatializer?.onHeadPose(pose, discontinuityCount)
            headTracker?.send(pose, discontinuityCount)
        } catch (e: Exception) {
            Log.w(TAG, "couldn't send the head pose", e)
        }
    }

    @Synchronized
    override fun stopHeadTracker() {
        headTracker?.close()
        headTracker = null
    }

    @Synchronized
    override fun startMicrophone(): Boolean {
        stopMicrophone()
        // AudioPolicy checks the permissions of the caller, which would be the app
        val identity = Binder.clearCallingIdentity()
        return try {
            // the app starts this service again when it dies
            microphone = MicrophoneInjector(onError = { exitProcess(1) })
            true
        } catch (e: Throwable) { // reflection can also throw errors
            Log.e(TAG, "couldn't inject the microphone", e)
            false
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun writeMicrophone(pcm: ByteArray) {
        microphone?.write(pcm)
    }

    @Synchronized
    override fun stopMicrophone() {
        microphone?.close()
        microphone = null
    }

    @Synchronized
    override fun startMediaSpatializer(macAddress: String): Boolean {
        stopMediaSpatializer()
        val appUid = Binder.getCallingUid()
        val identity = Binder.clearCallingIdentity()
        return try {
            mediaSpatializer = MediaSpatializer(macAddress, appUid, spatialProfile, isSpatialized, onError = { exitProcess(1) })
                .also { it.equalizer = equalizer }
            true
        } catch (e: Throwable) { // reflection can also throw errors
            Log.e(TAG, "couldn't spatialize media", e)
            false
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    @Synchronized
    override fun stopMediaSpatializer() {
        mediaSpatializer?.close()
        mediaSpatializer = null
    }

    override fun getSoundLevels(): FloatArray = mediaSpatializer?.readLevels() ?: FloatArray(SoundLevels.CHANNELS)

    override fun getPlayedChannels(): Int = try {
        PlayedChannels.count()
    } catch (e: Exception) {
        Log.w(TAG, "couldn't get what is playing", e)
        0
    }

    override fun getPlayingUids(): IntArray = try {
        PlayedChannels.uids()
    } catch (e: Exception) {
        Log.w(TAG, "couldn't get which apps are playing", e)
        IntArray(0)
    }

    private var spatialProfile = SpatialProfile()

    @Synchronized
    override fun setSpatialProfile(headSize: Float, earNotch: Float, room: Float) {
        spatialProfile = SpatialProfile(headSize, earNotch, room)
        mediaSpatializer?.profile = spatialProfile
    }

    private var isSpatialized = true

    @Synchronized
    override fun setSpatialized(isSpatialized: Boolean) {
        this.isSpatialized = isSpatialized
    }

    private var equalizer = emptyList<EqBand>()

    @Synchronized
    override fun setEqualizer(bands: FloatArray) {
        equalizer = bands.asList().chunked(4) { (type, frequency, gain, q) ->
            EqBand(EqBandType.entries[type.toInt()], frequency, gain, q)
        }
        mediaSpatializer?.equalizer = equalizer
    }

    override fun pressKey(keyCode: Int): Boolean = try {
        KeyInjector.press(keyCode)
    } catch (e: Throwable) { // reflection can also throw errors
        Log.e(TAG, "couldn't press the key", e)
        false
    }

    override fun getIdleTimeMs(): Long = UserActivity.idleTime()

    override fun pauseMedia() {
        val identity = Binder.clearCallingIdentity()
        try {
            PlayingMedia.pause()
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    @Synchronized
    override fun getMediaCodec(macAddress: String): Int = asShell { MediaCodecs.current(macAddress) } ?: -1

    @Synchronized
    override fun setMediaCodec(macAddress: String, type: Int): Boolean = asShell { MediaCodecs.choose(macAddress, type) } ?: false

    private fun <T> asShell(block: () -> T): T? {
        val identity = Binder.clearCallingIdentity()
        return try {
            block()
        } catch (e: Throwable) { // reflection can also throw errors
            Log.e(TAG, "couldn't reach the Bluetooth stream", e)
            null
        } finally {
            Binder.restoreCallingIdentity(identity)
        }
    }

    override fun openActivity(component: String): Boolean = try {
        val process = ProcessBuilder(
            "am", "start", "-a", Intent.ACTION_MAIN, "-c", Intent.CATEGORY_LAUNCHER, "-f", OPEN_FLAGS, "-n", component
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        // it doesn't always fail with an exit code
        (process.waitFor() == 0 && "Error" !in output).also { if (!it) Log.w(TAG, "couldn't open $component: $output") }
    } catch (e: IOException) {
        Log.e(TAG, "couldn't open $component", e)
        false
    }

    override fun destroy() {
        try {
            stopHeadTracker()
            stopMicrophone()
            stopMediaSpatializer()
        } finally {
            exitProcess(0)
        }
    }
}
