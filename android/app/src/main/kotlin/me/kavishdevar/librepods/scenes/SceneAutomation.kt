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

package me.kavishdevar.librepods.scenes

import android.content.Context
import android.media.AudioManager
import android.os.RemoteException
import android.util.Log
import androidx.annotation.StringRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.Scene
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.services.keepRunning
import me.kavishdevar.librepods.services.playbackChanges
import me.kavishdevar.librepods.shizuku.IPrivilegedService
import me.kavishdevar.librepods.shizuku.ShizukuManager
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SceneAutomation"

@get:StringRes
val SceneKind.label: Int
    get() = when (this) {
        SceneKind.FOCUS -> R.string.scene_focus
        SceneKind.OUTSIDE -> R.string.scene_outside
        SceneKind.CINEMA -> R.string.scene_cinema
        SceneKind.MUSIC -> R.string.scene_music
    }

/** Decides when the scene of an app starts and stops. What the user does by hand always wins. */
internal class SceneDecision(
    /** The app that already had its scene, even if the user stopped it since: it isn't started again until something else plays. */
    private var handled: String? = null
) {
    sealed interface Change {
        data class Start(val kind: SceneKind, val app: String) : Change
        data object Stop : Change
    }


    /** @param playing packages. @param isByHand whether the user chose the scene that is on */
    fun update(playing: Set<String>, scenes: List<Scene>, isByHand: Boolean): Change? {
        // an app that goes on isn't replaced by another one
        handled?.let { app -> if (app in playing && scenes.any { app in it.apps }) return null }
        val scene = scenes.firstOrNull { scene -> scene.apps.any { it in playing } }
        if (scene == null) return if (handled == null) null else Change.Stop.also { handled = null }
        val app = scene.apps.first { it in playing }
        handled = app
        return if (isByHand) null else Change.Start(scene.kind, app)
    }

    fun isStopping(playing: Set<String>, scenes: List<Scene>) = handled != null && scenes.none { scene -> scene.apps.any { it in playing } }
}

/** Starts the scene of an app when it plays something, and stops it after. Does nothing while no app has one. */
class SceneAutomation(private val context: Context, private val scope: CoroutineScope) {
    fun observe(device: AppleDevice) = scope.keepRunning(Dispatchers.Default) {
        combine(device.aacpReady, device.settings) { isReady, settings -> isReady to settings.scenes.any { it.apps.isNotEmpty() } }
            .distinctUntilChanged()
            .collectLatest { (isReady, isUsed) ->
                // it stays on while the AirPods are away, they need to be there to go back to their listening mode
                if (!isReady) return@collectLatest
                if (!isUsed) return@collectLatest stop(device)
                ShizukuManager.service.collectLatest { service ->
                    if (service != null) return@collectLatest follow(device, service)
                    // nobody can tell when the app is done anymore
                    delay(WITHOUT_SERVICE)
                    stop(device)
                }
            }
    }

    private suspend fun follow(device: AppleDevice, service: IPrivilegedService) {
        val decision = SceneDecision(handled = device.settings.value.activeScene?.app)
        try {
            playbackChanges(context.getSystemService(AudioManager::class.java)).collectLatest {
                // what replaces a sound with another one, like between two songs
                delay(SETTLE)
                val playing = service.playingUids.flatMapTo(mutableSetOf()) { context.packageManager.getPackagesForUid(it).orEmpty().asList() }
                if (decision.isStopping(playing, device.settings.value.scenes)) delay(if (playing.isEmpty()) PAUSE else OTHER_APP)

                val settings = device.settings.value
                when (val change = decision.update(playing, settings.scenes, isByHand = settings.activeScene?.app == null && settings.activeScene != null)) {
                    is SceneDecision.Change.Start -> {
                        Log.i(TAG, "${change.kind} starts by itself")
                        device.startScene(change.kind, change.app)
                    }
                    SceneDecision.Change.Stop -> stop(device)
                    null -> {}
                }
            }
        } catch (e: RemoteException) {
            // there will be another one
            Log.d(TAG, "the privileged service died", e)
        }
    }

    private fun stop(device: AppleDevice) {
        if (device.settings.value.activeScene?.app == null) return
        Log.i(TAG, "the scene of the app stops")
        device.stopScene()
    }

    private companion object {
        val SETTLE = 300.milliseconds
        val PAUSE = 60.seconds
        val OTHER_APP = 5.seconds
        val WITHOUT_SERVICE = 60.seconds
    }
}
