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

package me.kavishdevar.librepods.tools

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R

private const val TAG = "ToolService"

/** Keeps a [Tool] running, with a notification to stop it. */
class ToolService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    /** Changes each time a tool starts. */
    @Volatile
    private var generation = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            job?.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        val tool = next
        next = null
        if (tool == null) {
            // it was started twice in a row, the first time took the last tool
            if (job?.isActive != true) stopSelf()
            return START_NOT_STICKY
        }

        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(tool, null), tool.serviceType)
        } catch (e: Exception) { // one for each kind of missing permission
            Log.e(TAG, "couldn't start", e)
            stopSelf()
            return START_NOT_STICKY
        }

        val previous = job
        val ownGeneration = ++generation
        job = scope.launch {
            previous?.cancelAndJoin()
            _current.value = tool
            try {
                Log.i(TAG, "starting ${tool.javaClass.simpleName}")
                tool.run(this@ToolService) { text ->
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(tool, text))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "${tool.javaClass.simpleName} failed", e)
            } finally {
                Log.i(TAG, "stopped ${tool.javaClass.simpleName}")
                _current.compareAndSet(tool, null)
                // unless another one already took its place
                if (generation == ownGeneration) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(tool: Tool, text: String?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.tools), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stop = PendingIntent.getService(
            this, 0, Intent(this, ToolService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airpods)
            .setContentTitle(getString(tool.title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tool.page.pendingIntent(this, tool.macAddress))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.tool_stop), stop)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "tools"
        private const val NOTIFICATION_ID = 41
        private const val ACTION_STOP = "stop"

        // it's in the same process, and a tool can't be put in an intent
        private var next: Tool? = null

        private val _current = MutableStateFlow<Tool?>(null)
        val current = _current.asStateFlow()

        fun start(context: Context, tool: Tool) {
            next = tool
            context.startForegroundService(Intent(context, ToolService::class.java))
        }

        fun stop(context: Context) {
            if (current.value != null) context.startService(Intent(context, ToolService::class.java).setAction(ACTION_STOP))
        }
    }
}
