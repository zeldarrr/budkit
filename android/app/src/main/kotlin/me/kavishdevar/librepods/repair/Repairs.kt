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

package me.kavishdevar.librepods.repair

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.services.LibrePodsAccessibilityService
import me.kavishdevar.librepods.services.keepRunning
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import me.kavishdevar.librepods.utils.XposedState
import me.kavishdevar.librepods.utils.isInCall
import kotlin.time.Duration.Companion.seconds

private const val TAG = "Repairs"

/** What only the user can give, in a window that BudKit opens for them. */
enum class Need(@param:StringRes val title: Int, @param:StringRes val text: Int) {
    SHIZUKU(R.string.repair_shizuku, R.string.repair_shizuku_text),
    OPEN_APPS(R.string.repair_open_apps, R.string.repair_open_apps_text),
    ASSISTANT(R.string.repair_assistant, R.string.repair_assistant_text)
}

/** The names of what is turned on and does nothing without Shizuku. */
fun AppleSettings.featuresOfShizuku(isRooted: Boolean = XposedState.isAvailable): List<Int> = listOfNotNull(
    R.string.media_spatializer.takeIf { mediaSpatializerEnabled },
    R.string.equalizer.takeIf { parametricEq.isExact && parametricEq.activeBands.isNotEmpty() },
    R.string.virtual_microphone.takeIf { virtualMicrophoneEnabled },
    R.string.camera_remote.takeIf { cameraAction != null && !isRooted },
    R.string.scenes.takeIf { _ -> scenes.any { it.apps.isNotEmpty() } }
)

/**
 * Opens the window that is needed when something can't work, instead of only saying it. In the app it's done by
 * [me.kavishdevar.librepods.presentation.components.AutoRepair], and by [RepairActivity] from outside of it.
 */
object Repairs {
    const val CHANNEL_ID = "repair"

    /** From a window of BudKit. */
    fun open(context: Context, need: Need) {
        cancel(context, need)
        val intent = when (need) {
            Need.SHIZUKU -> return ShizukuManager.fix(context)
            Need.OPEN_APPS -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
            Need.ASSISTANT -> Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        }
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "this phone doesn't have the settings for $need", e)
        }
    }

    /** From the background, after a gesture: right away when the phone is being used, with a notification otherwise. */
    fun ask(context: Context, need: Need, @StringRes features: List<Int> = emptyList()) {
        // Android silently ignores it without one of these
        val opener = LibrePodsAccessibilityService.instance.value ?: context.takeIf { Settings.canDrawOverlays(it) }
        if (context.isUnlocked() && opener != null) opener.startActivity(RepairActivity.intent(context, need))
        else notify(context, need, features)
    }

    /** Without disturbing what is on the screen. It does nothing when notifications aren't allowed. */
    fun notify(context: Context, need: Need, @StringRes features: List<Int> = emptyList()) {
        val text = context.getString(need.text, features.joinToString { context.getString(it) })
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airpods)
            .setContentTitle(context.getString(need.title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(
                PendingIntent.getActivity(
                    context, need.ordinal, RepairActivity.intent(context, need),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(CHANNEL_ID, need.ordinal, notification)
    }

    fun canNotify(context: Context) = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun cancel(context: Context, need: Need) =
        context.getSystemService(NotificationManager::class.java).cancel(CHANNEL_ID, need.ordinal)
}

private fun Context.isUnlocked() = getSystemService(PowerManager::class.java).isInteractive &&
    !getSystemService(KeyguardManager::class.java).isKeyguardLocked

/** Not if it already is: whatever is on the screen then would be hidden. */
private suspend fun Context.awaitUnlock() = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    registerReceiver(receiver, IntentFilter(Intent.ACTION_USER_PRESENT))
    awaitClose { unregisterReceiver(receiver) }
}.first()

/**
 * Says once that Shizuku stopped, when something that is on needs it. After a restart of the phone, for example. Without
 * notifications there's no way to say it, so it opens Shizuku the next time that the phone is used.
 */
class ShizukuWatcher(private val context: Context, private val scope: CoroutineScope) {
    private val preferences = context.getSharedPreferences("shizuku_watcher", Context.MODE_PRIVATE)
    private val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    /** Once for each start of the phone, no matter how often the app starts. */
    private var wasSaid: Boolean
        get() = preferences.getInt(PREF_SAID_AT_BOOT, -1) == boot
        set(value) = preferences.edit { if (value) putInt(PREF_SAID_AT_BOOT, boot) else remove(PREF_SAID_AT_BOOT) }

    fun observe(device: AppleDevice) = scope.keepRunning {
        combine(device.aacpReady, device.settings, ShizukuManager.status) { isReady, settings, status ->
            Triple(isReady, settings.featuresOfShizuku(), status == ShizukuStatus.READY)
        }.distinctUntilChanged().collectLatest { (isReady, features, isRepaired) ->
            if (isRepaired && wasSaid) wasSaid = false
            // it stays there while the AirPods are away, there is still something to do
            if (isRepaired || (isReady && features.isEmpty())) return@collectLatest Repairs.cancel(context, Need.SHIZUKU)
            if (!isReady || wasSaid) return@collectLatest
            // it may be starting, like BudKit
            delay(GRACE)
            if (ShizukuManager.wasOpened) return@collectLatest
            if (!Repairs.canNotify(context)) {
                val isInCall = context.getSystemService(AudioManager::class.java).isInCall
                do context.awaitUnlock() while (isInCall.first())
                // the app may have done it in the meantime
                if (ShizukuManager.wasOpened) return@collectLatest
            }
            wasSaid = true
            if (Repairs.canNotify(context)) Repairs.notify(context, Need.SHIZUKU, features)
            else Repairs.ask(context, Need.SHIZUKU, features)
        }
    }

    private companion object {
        val GRACE = 20.seconds
        const val PREF_SAID_AT_BOOT = "said_at_boot"
    }
}
