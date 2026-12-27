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

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import me.kavishdevar.librepods.BuildConfig
import rikka.shizuku.Shizuku
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

private const val TAG = "ShizukuManager"

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

enum class ShizukuStatus {
    NOT_RUNNING,
    PERMISSION_NEEDED,
    READY
}

object ShizukuManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val client = Binder()

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status = _status.asStateFlow()

    /** The privileged process runs while this is collected. null when it isn't available. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val service: Flow<IPrivilegedService?> = status
        .flatMapLatest { if (it == ShizukuStatus.READY) bindService() else flowOf(null) }
        .shareIn(scope, SharingStarted.WhileSubscribed(1000, replayExpirationMillis = 0), replay = 1)

    init {
        Shizuku.addBinderReceivedListenerSticky(::updateStatus)
        Shizuku.addBinderDeadListener { _status.value = ShizukuStatus.NOT_RUNNING }
        Shizuku.addRequestPermissionResultListener { _, _ -> updateStatus() }
    }

    fun requestPermission() {
        if (status.value != ShizukuStatus.PERMISSION_NEEDED) return
        try {
            Shizuku.requestPermission(0)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "couldn't request the permission", e)
        }
    }

    private fun updateStatus() {
        _status.value = try {
            when {
                !Shizuku.pingBinder() || Shizuku.isPreV11() -> ShizukuStatus.NOT_RUNNING
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuStatus.READY
                else -> ShizukuStatus.PERMISSION_NEEDED
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Shizuku died", e)
            ShizukuStatus.NOT_RUNNING
        }
    }

    private fun bindService(): Flow<IPrivilegedService?> {
        var failures = 0
        return connectToService(onConnected = { failures = 0 }).retryWhen { cause, _ ->
            failures++
            Log.w(TAG, "privileged service failed $failures times", cause)
            emit(null)
            delay((5.seconds * failures).coerceAtMost(60.seconds))
            true
        }.catch { Log.e(TAG, "giving up on the privileged service", it) }
    }

    private fun connectToService(onConnected: () -> Unit): Flow<IPrivilegedService?> = callbackFlow {
        val args = Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, PrivilegedUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("privileged")
            .debuggable(false)
            .version(BuildConfig.VERSION_CODE)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val service = IPrivilegedService.Stub.asInterface(binder)
                try {
                    service.linkToClient(client)
                    trySend(service)
                    onConnected()
                } catch (e: Exception) {
                    close(e)
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                close(IOException("the privileged service died"))
            }
        }

        Shizuku.bindUserService(args, connection)
        awaitClose {
            try {
                Shizuku.unbindUserService(args, connection, true)
            } catch (e: Exception) {
                Log.w(TAG, "couldn't unbind the privileged service", e)
            }
        }
    }
}
