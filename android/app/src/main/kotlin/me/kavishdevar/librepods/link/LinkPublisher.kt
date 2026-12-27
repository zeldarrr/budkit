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

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.appfunctions.AirPodsStatus
import me.kavishdevar.librepods.appfunctions.statusOf
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.music.MusicService
import me.kavishdevar.librepods.services.keepRunning
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Tells the apps that use [LinkProvider] when to look again. Does nothing while there are none. */
class LinkPublisher(private val context: Context, private val scope: CoroutineScope) {
    private val access = (context.applicationContext as LibrePodsApplication).linkAccess

    fun observe(devices: Flow<List<AppleDevice>>) {
        val statuses = devices.eachOf { device ->
            combine(device.state, device.metadata, device.settings, device.connectionState) { state, metadata, settings, connection ->
                statusOf(device.macAddress.value, state, metadata, connection == ConnectionState.CONNECTED) to (settings.mediaSpatializerEnabled to settings.activeScene?.kind)
            }
        }
        announce(LinkContract.DEVICES, 500.milliseconds, statuses)
        announce(LinkContract.MEDIA, 500.milliseconds, MusicService.nowPlaying)
        announce(LinkContract.HEART, 1.seconds, devices.eachOf { device -> device.state.map { it.currentHeartRate } })

        // for the ones that aren't running
        scope.keepRunning {
            whileUsed(statuses.map { all -> all.map { (status, _) -> status.presence() } }).collect {
                access.grants.value.keys.filter { LinkScope.STATUS in access.scopesOf(it) }.forEach { packageName ->
                    context.sendBroadcast(Intent(LinkContract.ACTION_CHANGED).setPackage(packageName))
                }
                delay(2.seconds)
            }
        }
    }

    private fun AirPodsStatus.presence() = listOf(id, isConnected, isWorn)

    private fun announce(uri: Uri, interval: Duration, changes: Flow<Any?>) = scope.keepRunning {
        whileUsed(changes).collect {
            context.contentResolver.notifyChange(uri, null)
            // what changes in the meantime is told at once, after this
            delay(interval)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> whileUsed(changes: Flow<T>): Flow<T> = access.grants.map { it.isNotEmpty() }.distinctUntilChanged()
        .flatMapLatest { isUsed -> if (isUsed) changes.distinctUntilChanged().drop(1).conflate() else flowOf() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private inline fun <reified T> Flow<List<AppleDevice>>.eachOf(crossinline transform: (AppleDevice) -> Flow<T>): Flow<List<T>> =
        flatMapLatest { devices -> if (devices.isEmpty()) flowOf(emptyList()) else combine(devices.map { transform(it) }) { it.toList() } }
}
