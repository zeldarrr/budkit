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

package me.kavishdevar.librepods.guide

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import java.io.File
import java.io.IOException

/**
 * @param followsStreets sends the start and the destination to [Routes.SERVER]. Off until the user agrees
 * @param followsMapApps reads the directions of map apps in their notification, see [NavigationListener]
 * @param speaksMapSteps most map apps already do it
 * @param savedPlace where the user wants to come back to
 * @param recent the last destinations, the latest first
 */
@Serializable
data class GuideSettings(
    val followsStreets: Boolean = false,
    val followsMapApps: Boolean = false,
    val speaksMapSteps: Boolean = false,
    val savedPlace: Destination? = null,
    val recent: List<Destination> = emptyList()
) {
    fun withRecent(destination: Destination) =
        copy(recent = (listOf(destination) + recent.filter { it.name != destination.name }).take(3))
}

/** Only on this phone, and not in its backups. */
@OptIn(ExperimentalSerializationApi::class)
class GuideStore(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val file = File(context.noBackupFilesDir, "guide")

    private val _settings = MutableStateFlow(read())
    val settings = _settings.asStateFlow()

    fun update(transform: (GuideSettings) -> GuideSettings) {
        _settings.update(transform)
        scope.launch {
            mutex.withLock {
                try {
                    file.writeBytes(Cbor.encodeToByteArray(_settings.value))
                } catch (e: IOException) {
                    Log.w("GuideStore", "couldn't save", e)
                }
            }
        }
    }

    // a few bytes, and only when the page is opened
    private fun read(): GuideSettings = try {
        if (file.exists()) Cbor.decodeFromByteArray(file.readBytes()) else GuideSettings()
    } catch (e: IOException) {
        Log.w("GuideStore", "couldn't read", e)
        GuideSettings()
    } catch (e: SerializationException) {
        Log.w("GuideStore", "couldn't read", e)
        GuideSettings()
    }
}
