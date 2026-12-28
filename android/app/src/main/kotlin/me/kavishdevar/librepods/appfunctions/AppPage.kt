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

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.presentation.activities.MainActivity
import me.kavishdevar.librepods.presentation.navigation.Screen

/** The activity alias in the manifest, which other apps can't start by themselves. */
private const val OPEN_PAGE_ACTIVITY = "me.kavishdevar.librepods.appfunctions.OpenPageActivity"

private const val EXTRA_PAGE = "me.kavishdevar.librepods.extra.PAGE"
private const val EXTRA_MAC_ADDRESS = "me.kavishdevar.librepods.extra.MAC_ADDRESS"

/** Shows the app as it was left. Without the flag, each notification or widget would add another copy of it. */
fun openAppIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)

/** The pages of the app that other apps can offer to open. Going back from them leads to the ones they are in. */
enum class AppPage(val isAboutDevice: Boolean, val path: (MacAddress) -> List<Screen>) {
    AIRPODS(true, { emptyList() }),
    SOUND(true, { listOf(Screen.Sound(it)) }),
    EQUALIZER(true, { listOf(Screen.Sound(it), Screen.ParametricEqualizer(it), Screen.Equalizer(it)) }),
    PARAMETRIC_EQUALIZER(true, { listOf(Screen.Sound(it), Screen.ParametricEqualizer(it)) }),
    SPATIAL_VIEW(true, { listOf(Screen.Sound(it), Screen.SpatialView(it)) }),
    CONTROLS(true, { listOf(Screen.Controls(it)) }),
    HEAD_GESTURES(true, { listOf(Screen.Controls(it), Screen.HeadTracking(it)) }),
    CAMERA_REMOTE(true, { listOf(Screen.Controls(it), Screen.CameraControl(it)) }),
    CONNECTION_AND_BATTERY(true, { listOf(Screen.DeviceMore(it), Screen.Connection(it)) }),
    FIND(true, { listOf(Screen.Tools(it), Screen.Find(it)) }),
    HEART_RATE(true, { listOf(Screen.HeartRate(it)) }),
    RECORDER(true, { listOf(Screen.Recording(it)) }),
    INTERCOM(true, { listOf(Screen.Tools(it), Screen.Intercom(it)) }),
    HEAD_MOUSE(true, { listOf(Screen.Tools(it), Screen.HeadMouse(it)) }),
    ABOUT(true, { listOf(Screen.DeviceMore(it), Screen.About(it)) }),
    APP_SETTINGS(false, { listOf(Screen.AppSettings) }),
    APPEARANCE(false, { listOf(Screen.AppSettings, Screen.AppAppearance) }),
    SOUND_GUIDE(false, { listOf(Screen.SoundGuide()) }),
    CONTROL_BY_OTHER_APPS(false, { listOf(Screen.AppSettings, Screen.ExternalControl) });

    fun pendingIntent(context: Context, macAddress: MacAddress?): PendingIntent {
        val intent = Intent()
            .setComponent(ComponentName(context.packageName, OPEN_PAGE_ACTIVITY))
            // extras don't make a pending intent different from another one
            .setIdentifier("$name/${macAddress?.value}")
            .putExtra(EXTRA_PAGE, name)
            .putExtra(EXTRA_MAC_ADDRESS, macAddress?.value)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        /** The pages to open instead of the usual one, from the first to the last. Empty if [intent] isn't from [pendingIntent]. */
        fun screensOf(intent: Intent): List<Screen> {
            if (intent.component?.className == SHARE_PLACE_ACTIVITY) {
                val place = intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: return emptyList()
                return listOf(Screen.DeviceList, Screen.SoundGuide(place))
            }
            // the activity itself is open to all apps
            if (intent.component?.className != OPEN_PAGE_ACTIVITY) return emptyList()
            return screensOf(intent.getStringExtra(EXTRA_PAGE), intent.getStringExtra(EXTRA_MAC_ADDRESS))
        }

        internal fun screensOf(page: String?, macAddress: String?): List<Screen> {
            val appPage = entries.find { it.name == page } ?: return emptyList()
            if (!appPage.isAboutDevice) return listOf(Screen.DeviceList) + appPage.path(NO_DEVICE)

            val device = macAddress?.let(::MacAddress) ?: return emptyList()
            return listOf(Screen.DeviceList, Screen.AppleScreen(device)) + appPage.path(device)
        }

        /** Shown by other apps for a place, see the manifest. */
        private const val SHARE_PLACE_ACTIVITY = "me.kavishdevar.librepods.guide.SharePlaceActivity"

        private val NO_DEVICE = MacAddress("00:00:00:00:00:00")
    }
}
