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

package me.kavishdevar.librepods.link

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.appfunctions.AirPodsPart
import me.kavishdevar.librepods.appfunctions.DeviceAccess
import me.kavishdevar.librepods.appfunctions.RemoteControlException
import me.kavishdevar.librepods.appfunctions.commandValue
import me.kavishdevar.librepods.appfunctions.parseChoice
import me.kavishdevar.librepods.appfunctions.requireCapability
import me.kavishdevar.librepods.appfunctions.statusOf
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.core.devices.listeningModes
import me.kavishdevar.librepods.music.MusicService
import me.kavishdevar.librepods.repair.Need
import me.kavishdevar.librepods.repair.Repairs
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The door for the other apps of the user, see `docs/budkit-link.md`. It's open to all of them, so everything here first
 * checks what the user allowed for the one that calls. The addresses of the AirPods, places, recordings, the volume and the
 * hearing aid are never part of it.
 */
class LinkProvider : ContentProvider() {
    private val application get() = context!!.applicationContext as LibrePodsApplication
    private val access by lazy { DeviceAccess(application) }

    override fun onCreate() = true

    /** The system checks that the package belongs to the one that calls. */
    private fun scopesOfCaller(): Set<LinkScope> {
        val caller = callingPackage ?: return emptySet()
        if (!application.externalControlRepository.settings.value.isEnabled) return emptySet()
        return application.linkAccess.scopesOf(caller).also { if (it.isNotEmpty()) application.linkAccess.onUsed(caller) }
    }

    private fun Set<LinkScope>.require(scope: LinkScope) {
        if (scope !in this) throw SecurityException("The user didn't share \"${scope.id}\" with this app. Ask for it with ${LinkContract.ACTION_REQUEST_ACCESS}.")
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val scopes = scopesOfCaller()
        val cursor = when (uri.path) {
            "/v1/devices" -> {
                scopes.require(LinkScope.STATUS)
                devices(scopes)
            }
            "/v1/media" -> {
                scopes.require(LinkScope.MEDIA)
                media()
            }
            "/v1/heart" -> {
                scopes.require(LinkScope.HEART)
                heart()
            }
            else -> return null
        }
        cursor.setNotificationUri(application.contentResolver, uri)
        return cursor
    }

    private fun devices(scopes: Set<LinkScope>): MatrixCursor {
        val cursor = MatrixCursor(DEVICE_COLUMNS)
        val seesPresence = LinkScope.PRESENCE in scopes
        load().sortedByDescending { it.isConnected() }.forEach { device ->
            val status = statusOf(access.idOf(device), device.state.value, device.metadata.value, device.isConnected())
            fun battery(part: AirPodsPart?) = arrayOf<Any?>(part?.batteryPercent, part?.isCharging.toInt(), part?.isBatteryCurrent.toInt())
            cursor.addRow(
                arrayOf<Any?>(
                    status.id, status.name, status.model, status.isConnected.toInt(),
                    *battery(status.left), *battery(status.right), *battery(status.case), *battery(status.headphones),
                    status.listeningMode, device.settings.value.mediaSpatializerEnabled.toInt(), device.settings.value.activeScene?.kind?.name,
                    if (seesPresence) status.isWorn.toInt() else null,
                    if (seesPresence) status.left?.placement else null,
                    if (seesPresence) status.right?.placement else null
                )
            )
        }
        return cursor
    }

    private fun media() = MatrixCursor(MEDIA_COLUMNS).apply {
        MusicService.nowPlaying.value?.let { addRow(arrayOf<Any?>(it.title, it.artist, it.album, it.isPlaying.toInt(), it.duration, it.channels, it.isSurround.toInt())) }
    }

    private fun heart() = MatrixCursor(HEART_COLUMNS).apply {
        load().firstOrNull { it.isConnected() }?.state?.value?.currentHeartRate?.let { addRow(arrayOf<Any?>(it.bpm, it.timestamp.toEpochMilliseconds())) }
    }

    /** Called on a thread made for this, which can wait. */
    private fun load(): List<AppleDevice> = try {
        runBlocking { access.devices() }
    } catch (e: RemoteControlException) {
        Log.w(TAG, "no device to tell about", e)
        emptyList()
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val scopes = scopesOfCaller()
        // to know what to ask for
        if (method == "access") return Bundle().apply {
            putInt("version", VERSION)
            putStringArray("scopes", scopes.map { it.id }.toTypedArray())
        }
        return try {
            Bundle().apply {
                runBlocking { answer(method, extras ?: Bundle.EMPTY, scopes, this@apply) }
                putBoolean("ok", true)
            }
        } catch (e: RemoteControlException) {
            Bundle().apply {
                putBoolean("ok", false)
                putString("error", e.message)
            }
        }
    }

    private suspend fun answer(method: String, extras: Bundle, scopes: Set<LinkScope>, result: Bundle) {
        val id = extras.getString("device")
        when (method) {
            "setMode" -> {
                scopes.require(LinkScope.CONTROL)
                val mode = parseChoice<NoiseControlMode>(extras.getString("mode").orEmpty(), "mode")
                val device = access.connectedDevice(id)
                device.requireCapability(BaseCapability.LISTENING_MODE, "listening modes")
                if (mode !in AirPodsSpecs.getSpec(device.metadata.value.model).listeningModes) throw RemoteControlException.NotSupported("These AirPods don't have this mode.")
                if (!device.setListeningMode(mode.commandValue)) throw RemoteControlException.Failed("The command couldn't be sent to the AirPods.")
            }

            "setSurround" -> {
                scopes.require(LinkScope.CONTROL)
                val isEnabled = extras.getBoolean("enabled")
                val device = access.device(id)
                device.requireCapability(BaseCapability.HEAD_GESTURES, "the motion sensors that surround needs")
                if (isEnabled && ShizukuManager.status.value != ShizukuStatus.READY) {
                    context?.let { Repairs.notify(it, Need.SHIZUKU, listOf(R.string.media_spatializer)) }
                    throw RemoteControlException.SetupNeeded("Surround needs Shizuku, which isn't ready.")
                }
                device.updateSettings { it.copy(mediaSpatializerEnabled = isEnabled) }
            }

            // without one, back to what there was
            "setScene" -> {
                scopes.require(LinkScope.CONTROL)
                val device = access.device(id)
                when (val scene = extras.getString("scene")) {
                    null -> device.stopScene()
                    else -> device.startScene(parseChoice<SceneKind>(scene, "scene"))
                }
            }

            "connect" -> {
                scopes.require(LinkScope.CONTROL)
                val device = access.device(id)
                if (!device.isConnected() && !access.service().connect(device)) throw RemoteControlException.Failed("The AirPods couldn't be connected.")
            }

            "disconnect" -> {
                scopes.require(LinkScope.CONTROL)
                access.device(id).run { if (connectionState.value != ConnectionState.DISCONNECTED) disconnect() }
            }

            // whatever plays, like the buttons of headphones
            "media" -> {
                scopes.require(LinkScope.CONTROL)
                val key = when (extras.getString("action")) {
                    "playPause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
                    "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                    "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    else -> throw RemoteControlException.InvalidValue("The action is playPause, play, pause, next or previous.")
                }
                val audioManager = application.getSystemService(AudioManager::class.java)
                audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            }

            // yes or no, without the hands
            "awaitGesture" -> {
                scopes.require(LinkScope.HEAD)
                val device = access.connectedDevice(id)
                device.requireCapability(BaseCapability.HEAD_GESTURES, "motion sensors")
                val timeout = extras.getLong("timeout", 10_000).coerceIn(1_000, MAX_GESTURE_TIMEOUT.inWholeMilliseconds).milliseconds
                val isYes = withTimeoutOrNull(timeout) { device.awaitHeadGesture() }
                result.putString("gesture", when (isYes) {
                    true -> "yes"
                    false -> "no"
                    null -> "none"
                })
            }

            else -> throw RemoteControlException.NotSupported("This version of BudKit doesn't know \"$method\".")
        }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.dir/vnd.budkit.link"

    // everything is changed with call
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    private fun AppleDevice.isConnected() = connectionState.value == ConnectionState.CONNECTED

    /** Cursors don't have booleans. */
    private fun Boolean?.toInt(): Int? = this?.let { if (it) 1 else 0 }

    private companion object {
        const val TAG = "LinkProvider"
        const val VERSION = 1
        val MAX_GESTURE_TIMEOUT = 20.seconds

        val DEVICE_COLUMNS = arrayOf(
            "id", "name", "model", "connected",
            "left", "left_charging", "left_current", "right", "right_charging", "right_current",
            "case", "case_charging", "case_current", "headphones", "headphones_charging", "headphones_current",
            "mode", "surround", "scene", "worn", "left_place", "right_place"
        )
        val MEDIA_COLUMNS = arrayOf("title", "artist", "album", "playing", "duration", "channels", "surround")
        val HEART_COLUMNS = arrayOf("bpm", "time")
    }
}
