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

package me.kavishdevar.librepods.presentation.components

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.findmy.LocationAccess
import me.kavishdevar.librepods.repair.featuresOfShizuku
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "Repair"

/** Shizuku tells that it's there a moment after the app starts. */
private val SHIZUKU_ANSWER = 1500.milliseconds

/** Nobody can read a question and refuse it that fast, in milliseconds. */
private const val SILENT_REFUSAL = 350L

/** Asked once each time that it's off, not each time that the app opens. */
private var wasBluetoothAsked = false

/**
 * Opens by itself what the app can't do without: the question to turn Bluetooth on, and Shizuku when something that is on
 * waits for it. Only once each time, closing them is an answer too.
 */
@Composable
fun AutoRepair(devices: List<AppleDevice>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val turnBluetoothOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    LifecycleResumeEffect(devices) {
        val job = scope.launch {
            if (context.isBluetoothOn()) wasBluetoothAsked = false
            else if (!wasBluetoothAsked && context.isAllowed(Manifest.permission.BLUETOOTH_CONNECT)) {
                wasBluetoothAsked = true
                turnBluetoothOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                return@launch
            }

            delay(SHIZUKU_ANSWER)
            devices.forEach { device ->
                launch {
                    combine(device.aacpReady, device.settings, ShizukuManager.status) { isReady, settings, status ->
                        isReady && status != ShizukuStatus.READY && settings.featuresOfShizuku().isNotEmpty()
                    }.distinctUntilChanged().collect { isNeeded -> if (isNeeded && !ShizukuManager.wasOpened) ShizukuManager.fix(context) }
                }
            }
        }
        onPauseOrDispose { job.cancel() }
    }
}

/** Something that is turned on and doesn't work. */
class Breakdown(val text: String, val action: String, val repair: () -> Unit, val ignore: () -> Unit)

/** The first thing to repair, null when all is well. */
@Composable
fun rememberBreakdown(settings: AppleSettings): Breakdown? {
    val context = LocalContext.current
    val lastPlaces = remember(context) { (context.applicationContext as? LibrePodsApplication)?.lastPlaces }
    val status by ShizukuManager.status.collectAsState()
    var hasShizukuAnswered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SHIZUKU_ANSWER)
        hasShizukuAnswered = true
    }

    var location by remember { mutableStateOf(lastPlaces?.access()) }
    var canNotify by remember { mutableStateOf(context.isAllowed(Manifest.permission.POST_NOTIFICATIONS)) }
    LifecycleResumeEffect(Unit) {
        // they're changed in the settings of the phone
        location = lastPlaces?.access()
        canNotify = context.isAllowed(Manifest.permission.POST_NOTIFICATIONS)
        onPauseOrDispose {}
    }
    val allowNotifications = rememberPermissionRequest(Manifest.permission.POST_NOTIFICATIONS) { canNotify = it }
    val allowLocation = rememberLocationRequest { location = it }

    val waiting = settings.featuresOfShizuku()
    val hasAlerts = settings.leftBehindAlertEnabled || settings.lostBudAlertEnabled || settings.hrmAlertEnabled
    val isShizukuMissing = hasShizukuAnswered && status != ShizukuStatus.READY && waiting.isNotEmpty()
    val isLocationMissing = settings.lostBudAlertEnabled && location?.problem != null

    // what was ignored is told again the next time that it breaks
    val ignored = remember(context) { context.getSharedPreferences("ignored_breakdowns", Context.MODE_PRIVATE) }
    @Composable
    fun rememberIgnored(key: String, isBroken: Boolean): MutableState<Boolean> {
        val state = remember { mutableStateOf(ignored.getBoolean(key, false)) }
        LaunchedEffect(isBroken, state.value, hasShizukuAnswered) {
            // Shizuku isn't back only because its answer didn't come yet
            if (!isBroken && hasShizukuAnswered) state.value = false
            ignored.edit { putBoolean(key, state.value) }
        }
        return state
    }
    var isShizukuIgnored by rememberIgnored("shizuku", isShizukuMissing)
    var areNotificationsIgnored by rememberIgnored("notifications", hasAlerts && !canNotify)
    var isLocationIgnored by rememberIgnored("location", isLocationMissing)

    return when {
        isShizukuMissing && !isShizukuIgnored -> Breakdown(
            text = stringResource(
                if (status == ShizukuStatus.PERMISSION_NEEDED) R.string.repair_shizuku_permission else R.string.repair_shizuku_waiting,
                waiting.map { stringResource(it) }.joinToString()
            ),
            action = shizukuAction(status),
            repair = { ShizukuManager.fix(context) },
            ignore = { isShizukuIgnored = true }
        )

        hasAlerts && !canNotify && !areNotificationsIgnored -> Breakdown(
            text = stringResource(R.string.repair_notifications),
            action = stringResource(R.string.allow),
            repair = allowNotifications,
            ignore = { areNotificationsIgnored = true }
        )

        isLocationMissing && !isLocationIgnored -> location?.problem?.let { problem ->
            Breakdown(
                text = stringResource(problem),
                action = stringResource(if (location == LocationAccess.TURNED_OFF) R.string.open_settings else R.string.allow),
                repair = allowLocation,
                ignore = { isLocationIgnored = true }
            )
        }

        else -> null
    }
}

/** What to tell the user, null when there's nothing to do. */
internal val LocationAccess.problem: Int?
    get() = when (this) {
        LocationAccess.DENIED -> R.string.lost_bud_location_description
        LocationAccess.ONLY_WHILE_USED -> R.string.lost_bud_location_always
        LocationAccess.TURNED_OFF -> R.string.lost_bud_location_off
        LocationAccess.GRANTED, LocationAccess.UNSUPPORTED -> null
    }

/** All that it takes to know where the buds were lost, one window after the other. */
@Composable
fun rememberLocationRequest(onChanged: (LocationAccess) -> Unit): () -> Unit {
    val context = LocalContext.current
    val lastPlaces by remember(context) { lazy { (context.applicationContext as LibrePodsApplication).lastPlaces } }

    fun turnOnIfNeeded(access: LocationAccess) {
        if (access == LocationAccess.TURNED_OFF) context.open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
    }

    // Android only gives them one after the other
    val always = rememberPermissionRequest(Manifest.permission.ACCESS_BACKGROUND_LOCATION) {
        lastPlaces.access().let {
            onChanged(it)
            turnOnIfNeeded(it)
        }
    }

    fun askForAlways() {
        // the page of the phone doesn't say which one to choose
        Toast.makeText(context, R.string.lost_bud_location_always, Toast.LENGTH_LONG).show()
        always()
    }

    val whileUsed = rememberPermissionRequest(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) {
        lastPlaces.access().let {
            onChanged(it)
            if (it == LocationAccess.ONLY_WHILE_USED) askForAlways() else turnOnIfNeeded(it)
        }
    }

    return {
        when (val access = lastPlaces.access()) {
            LocationAccess.DENIED -> whileUsed()
            LocationAccess.ONLY_WHILE_USED -> askForAlways()
            LocationAccess.TURNED_OFF -> turnOnIfNeeded(access)
            LocationAccess.GRANTED, LocationAccess.UNSUPPORTED -> {}
        }
    }
}

/**
 * Asks for permissions that come together. Android refuses without a word after two refusals, and only the settings of the app
 * can change that: they open by themselves then.
 */
@Composable
fun rememberPermissionRequest(vararg permissions: String, onAnswer: (isGranted: Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    var askedAt by remember { mutableLongStateOf(0L) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val isGranted = answers.values.any { it }
        if (!isGranted && SystemClock.elapsedRealtime() - askedAt < SILENT_REFUSAL) context.openAppSettings()
        onAnswer(isGranted)
    }

    return {
        askedAt = SystemClock.elapsedRealtime()
        launcher.launch(arrayOf(*permissions))
    }
}

internal fun Context.openAppSettings() =
    open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

private fun Context.open(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "this phone doesn't have ${intent.action}", e)
    }
}

internal fun Context.isAllowed(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

internal fun Context.isBluetoothOn() = getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
