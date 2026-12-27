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

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.DynamicsProcessing
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.audio.EqCurve
import me.kavishdevar.librepods.audio.EqSteps
import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.utils.MediaController
import kotlin.time.Duration.Companion.seconds

private const val TAG = "EqualizerController"

/**
 * Applies the parametric equalizer to what is played on AirPods, with an effect of Android. It needs no permission, and
 * videos stay in sync. [SpatialAudioController] does it instead with the spatial audio of BudKit, or when it has to be exact.
 */
class EqualizerController(private val context: Context, private val scope: CoroutineScope) {
    fun observe(device: AppleDevice) {
        scope.launch(Dispatchers.Default) {
            val isWanted = combine(device.connectionState, device.settings, MediaController.isSpatializerOn) { state, settings, isSpatial ->
                state == ConnectionState.CONNECTED && settings.parametricEq.isEnabled && settings.parametricEq.bands.isNotEmpty() && !isSpatial
            }.distinctUntilChanged()

            isWanted
                .flatMapLatest { if (it) isPlayingOn(device) else flowOf(false) }
                .distinctUntilChanged()
                .collectLatest { isOn -> if (isOn) keepApplying(device) }
        }
    }

    private suspend fun keepApplying(device: AppleDevice) {
        while (true) {
            var effect: DynamicsProcessing? = null
            try {
                effect = createEffect()
                Log.i(TAG, "on")
                val current = effect
                device.settings.map { it.parametricEq.bands }.distinctUntilChanged().conflate().collect { bands ->
                    apply(current, bands)
                    if (!current.enabled) current.enabled = true
                }
            } catch (e: IllegalStateException) {
                // also thrown when this is cancelled
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "the effect was lost", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "couldn't use the effect", e)
            } finally {
                effect?.release()
                Log.i(TAG, "off")
            }
            // the audio service may be restarting
            delay(5.seconds)
        }
    }

    private fun createEffect(): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2, true, EqSteps.BANDS, false, 0, true, EqSteps.BANDS, false
        ).build()
        // 0 is everything that is played
        return DynamicsProcessing(0, 0, config)
    }

    private fun apply(effect: DynamicsProcessing, bands: List<EqBand>) {
        val curve = EqCurve(bands)
        val steps = EqSteps(curve)
        // this takes a moment, in which nothing may get louder
        effect.setInputGainAllChannelsTo(minOf(curve.preamp, effect.getInputGainByChannelIndex(0)))
        effect.setPreEqAllChannelsTo(steps.first.toEq())
        effect.setPostEqAllChannelsTo(steps.second.toEq())
        effect.setInputGainAllChannelsTo(curve.preamp)
    }

    private fun List<EqSteps.Step>.toEq() = DynamicsProcessing.Eq(true, true, size).also { eq ->
        forEachIndexed { index, step ->
            eq.getBand(index).apply {
                isEnabled = true
                cutoffFrequency = step.cutoff
                gain = step.gain
            }
        }
    }

    /** Never on the speaker of the phone, or on something else that is connected. */
    private fun isPlayingOn(device: AppleDevice): Flow<Boolean> = callbackFlow {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val handler = Handler(Looper.getMainLooper())
        val devicesCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                trySend(Unit)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                trySend(Unit)
            }
        }
        // for when another output is chosen while both stay connected
        val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                trySend(Unit)
            }
        }
        trySend(Unit)
        audioManager.registerAudioDeviceCallback(devicesCallback, handler)
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
        awaitClose {
            audioManager.unregisterAudioDeviceCallback(devicesCallback)
            audioManager.unregisterAudioPlaybackCallback(playbackCallback)
        }
    }.conflate().map { MediaController.isPlayingOn(device.macAddress.value) }
}
