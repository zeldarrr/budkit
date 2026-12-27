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

package me.kavishdevar.librepods.findmy

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.appfunctions.AppPage
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.services.keepRunning
import kotlin.time.Duration.Companion.seconds
import me.kavishdevar.librepods.core.devices.BatteryComponent

private const val TAG = "LostBud"
private const val NOTIFICATION_TAG = "lost_bud"

/** Warns when a bud seems to have fallen while the other one is worn, and remembers where. */
class LostBudMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val lastPlaces: LastPlaces
) {
    fun observe(device: AppleDevice) {
        scope.keepRunning {
            combine(device.aacpReady, device.settings) { isReady, settings -> isReady && settings.lostBudAlertEnabled }
                .distinctUntilChanged()
                .collectLatest { if (it) watch(device) }
        }
    }

    /** AirPods stay where they are when they disconnect because they are out of range, or put in their case. */
    fun onDisconnected(device: AppleDevice) {
        if (!device.settings.value.lostBudAlertEnabled) return
        scope.launch { lastPlaces.remember(device.macAddress) }
    }

    private suspend fun watch(device: AppleDevice) = coroutineScope {
        val detector = LostBudDetector()
        var place: LastPlace? = null
        var placeJob: Job? = null

        device.state.map { it.budPlaces() }.filterNotNull().distinctUntilChanged().collectLatest { places ->
            detector.update(places)
            Log.d(TAG, "$places")

            if (detector.found.isNotEmpty()) cancel(device)
            // now, because it can take a while to notice that one is missing
            if (detector.justRemoved.isNotEmpty()) {
                place = null
                placeJob?.cancel()
                placeJob = this@coroutineScope.launch { place = lastPlaces.remember(device.macAddress) }
            }

            val side = detector.missing ?: return@collectLatest
            delay(MISSING_DELAY)
            if (device.isBatteryEmpty(side)) return@collectLatest
            Log.i(TAG, "the $side bud of ${device.macAddress.toRedactedString()} seems to be lost")
            detector.report(side)
            notify(device, side, place)

            // the location can take longer
            if (place == null && lastPlaces.access() == LocationAccess.GRANTED) {
                if (placeJob == null) placeJob = this@coroutineScope.launch { place = lastPlaces.remember(device.macAddress) }
                withTimeoutOrNull(PLACE_TIMEOUT) { placeJob?.join() }
                if (place != null) notify(device, side, place)
            }
        }
    }

    private fun AppleDevice.isBatteryEmpty(side: BudSide): Boolean {
        val component = if (side == BudSide.LEFT) BatteryComponent.LEFT else BatteryComponent.RIGHT
        return state.value.battery.any { it.component == component && it.level in 1..EMPTY_BATTERY }
    }

    private fun notify(device: AppleDevice, side: BudSide, place: LastPlace?) {
        val title = context.getString(if (side == BudSide.LEFT) R.string.lost_left_bud_title else R.string.lost_right_bud_title)
        val radar = AppPage.FIND.pendingIntent(context, device.macAddress)

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airpods)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.lost_bud_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.lost_bud_text)))
            .setContentIntent(radar)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)

        if (place != null) {
            val map = PendingIntent.getActivity(
                context,
                0,
                place.mapIntent(title),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, context.getString(R.string.open_map), map)
        }
        builder.addAction(0, context.getString(R.string.find), radar)

        manager().notify(NOTIFICATION_TAG, device.macAddress.hashCode(), builder.build())
    }

    private fun cancel(device: AppleDevice) = manager().cancel(NOTIFICATION_TAG, device.macAddress.hashCode())

    private fun manager() = context.getSystemService(NotificationManager::class.java)

    companion object {
        const val CHANNEL_ID = "lost_bud_alert"

        // the head can be between them for a moment
        private val MISSING_DELAY = 8.seconds
        private val PLACE_TIMEOUT = 30.seconds
        private const val EMPTY_BATTERY = 3 // %
    }
}
