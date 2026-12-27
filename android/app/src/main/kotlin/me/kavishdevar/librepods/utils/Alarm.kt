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

package me.kavishdevar.librepods.utils

import android.app.AlarmManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Unlike `delay`, which stops counting while the phone sleeps, this wakes it up. What follows has to be short. */
suspend fun Context.delayEvenAsleep(duration: Duration) = suspendCancellableCoroutine { continuation ->
    val alarms = getSystemService(AlarmManager::class.java)
    val listener = AlarmManager.OnAlarmListener {
        // the system only keeps the phone awake until this returns
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:alarm")
            .acquire(3.seconds.inWholeMilliseconds)
        if (continuation.isActive) continuation.resume(Unit)
    }
    continuation.invokeOnCancellation { alarms.cancel(listener) }
    // no permission is needed for an exact one with a listener, which only lasts as long as the app
    alarms.setExact(
        AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + duration.inWholeMilliseconds, "BudKit", listener, null
    )
}
