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

package me.kavishdevar.librepods.appfunctions

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Context.RECEIVER_NOT_EXPORTED
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.recording.Recording
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ConnectionState
import kotlin.time.Duration
import kotlin.time.toJavaInstant

private const val TAG = "RemoteRecording"
private const val CHANNEL_ID = "remote_recording"
private const val NOTIFICATION_TAG = "remote_recording"
private const val ACTION_STOP = "me.kavishdevar.librepods.action.STOP_REMOTE_RECORDING"

/**
 * Recordings started by other apps. Android doesn't show that the microphone of AirPods is used, since LibrePods talks to
 * it directly. So there is a notification for as long as it is, with a button to stop it.
 */
internal object RemoteRecording {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** @param isAllowed the recording ends when the user doesn't allow it anymore */
    fun start(context: Context, device: AppleDevice, recording: Recording, maxDuration: Duration, isAllowed: Flow<Boolean>) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        createChannel(context, notificationManager)
        if (!canNotify(notificationManager)) {
            throw RemoteControlException.SetupNeeded(
                "The user has to allow the notifications of LibrePods, which show that another app is recording."
            )
        }

        val appContext = context.applicationContext
        val stopReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                Log.i(TAG, "stopped from the notification")
                device.stopRecording()
            }
        }
        appContext.registerReceiver(stopReceiver, IntentFilter(ACTION_STOP), RECEIVER_NOT_EXPORTED)
        notificationManager.notify(NOTIFICATION_TAG, 0, createNotification(appContext, device, recording))

        device.startRecording(recording)

        scope.launch {
            try {
                withTimeoutOrNull(maxDuration) {
                    combine(device.state, device.connectionState, isAllowed) { state, connectionState, isAllowed ->
                        state.recordingState.recording == recording && connectionState == ConnectionState.CONNECTED && isAllowed
                    }.first { !it }
                }
                if (device.state.value.recordingState.recording == recording) device.stopRecording()
            } finally {
                notificationManager.cancel(NOTIFICATION_TAG, 0)
                appContext.unregisterReceiver(stopReceiver)
            }
        }
    }

    private fun canNotify(notificationManager: NotificationManager): Boolean =
        notificationManager.areNotificationsEnabled() &&
            notificationManager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun createChannel(context: Context, notificationManager: NotificationManager) {
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.remote_recording), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { setSound(null, null) }
        )
    }

    private fun createNotification(context: Context, device: AppleDevice, recording: Recording): Notification {
        val stop = PendingIntent.getBroadcast(
            context,
            0,
            Intent(ACTION_STOP).setPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airpods)
            .setContentTitle(context.getString(R.string.remote_recording_title, device.metadata.value.name))
            .setContentText(context.getString(R.string.remote_recording_text))
            .setContentIntent(AppPage.RECORDER.pendingIntent(context, device.macAddress))
            .addAction(0, context.getString(R.string.stop_recording), stop)
            .setWhen(recording.createdAt.toJavaInstant().toEpochMilli())
            .setUsesChronometer(true)
            .setOngoing(true)
            .build()
    }
}
