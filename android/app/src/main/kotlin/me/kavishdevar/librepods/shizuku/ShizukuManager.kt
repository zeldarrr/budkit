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

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.net.toUri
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
import me.kavishdevar.librepods.R
import rikka.shizuku.Shizuku
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

private const val TAG = "ShizukuManager"

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

private const val DOWNLOAD_PAGE = "https://shizuku.rikka.app/download/"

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

    /** Whether it was already opened since it stopped. Opening it again without being asked would be a nuisance. */
    @Volatile
    var wasOpened = false
        private set

    fun isInstalled(context: Context) = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE) != null

    /**
     * Opens what is missing: its question, itself, or where to get it. There's nothing else to do after that: it asks its
     * question as soon as it runs, and then what is turned on starts.
     */
    fun fix(context: Context) {
        val status = status.value
        if (status == ShizukuStatus.READY) return
        wasOpened = true
        if (status == ShizukuStatus.PERMISSION_NEEDED && !isRefusedForGood()) return requestPermission()

        val app = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        if (app == null) Toast.makeText(context, R.string.shizuku_not_installed, Toast.LENGTH_LONG).show()
        try {
            context.startActivity((app ?: Intent(Intent.ACTION_VIEW, DOWNLOAD_PAGE.toUri())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "nothing can open the page of Shizuku", e)
        }
    }

    /** It doesn't ask anymore, only its list of apps can change that. */
    private fun isRefusedForGood() = try {
        Shizuku.shouldShowRequestPermissionRationale()
    } catch (e: IllegalStateException) {
        Log.w(TAG, "Shizuku died", e)
        false
    }

    private fun requestPermission() {
        if (status.value != ShizukuStatus.PERMISSION_NEEDED) return
        try {
            Shizuku.requestPermission(0)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "couldn't request the permission", e)
        }
    }

    private fun updateStatus() {
        val wasRunning = status.value != ShizukuStatus.NOT_RUNNING
        val status = try {
            when {
                !Shizuku.pingBinder() || Shizuku.isPreV11() -> ShizukuStatus.NOT_RUNNING
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuStatus.READY
                else -> ShizukuStatus.PERMISSION_NEEDED
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Shizuku died", e)
            ShizukuStatus.NOT_RUNNING
        }
        _status.value = status
        if (status == ShizukuStatus.READY) wasOpened = false
        else if (status == ShizukuStatus.PERMISSION_NEEDED && !wasRunning && wasOpened) requestPermission()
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
