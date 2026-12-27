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

package me.kavishdevar.librepods.guide

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.get
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.kavishdevar.librepods.LibrePodsApplication

private const val TAG = "NavigationListener"

/**
 * Reads the directions that map apps show in their notification. Other notifications are ignored, and nothing is read
 * unless the user turned that on, see [GuideSettings.followsMapApps].
 */
class NavigationListener : NotificationListenerService() {
    /** @param id of the notification, it stays the same for the whole way */
    data class Navigation(val id: String, val packageName: String, val step: MapStep)

    override fun onListenerConnected() {
        if (!(applicationContext as LibrePodsApplication).guideStore.settings.value.followsMapApps) {
            requestUnbind()
            return
        }
        activeNotifications?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(notification: StatusBarNotification) {
        val isKnown = notification.key == _navigation.value?.id // the last one isn't ongoing anymore
        if (!isKnown && !isNavigation(notification)) return
        val content = notification.notification
        val step = MapStep.of(linesOf(notification), arrowOf(content)) ?: return
        if (!isKnown) Log.i(TAG, "following ${notification.packageName}, side known: ${step.side != null}, distance known: ${step.distance != null}")
        _navigation.value = Navigation(notification.key, notification.packageName, step)
    }

    override fun onNotificationRemoved(notification: StatusBarNotification) {
        if (notification.key == _navigation.value?.id) _navigation.value = null
    }

    override fun onListenerDisconnected() {
        _navigation.value = null
    }

    private fun isNavigation(notification: StatusBarNotification) = notification.isOngoing && notification.packageName != packageName &&
        // only these, any other app could lead the user wherever it wants
        notification.packageName in MAP_APPS

    private fun linesOf(notification: StatusBarNotification): List<String> {
        val content = notification.notification
        val extras: Bundle = content.extras
        val lines = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT)
            .mapNotNull { extras.getCharSequence(it)?.toString() }
        if (!extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrBlank()) return lines

        // older versions of Google Maps draw their own
        @Suppress("DEPRECATION")
        val views = content.bigContentView ?: content.contentView ?: return lines
        return try {
            texts(views.apply(this, FrameLayout(this))) + lines
        } catch (e: RuntimeException) { // made by another app
            Log.w(TAG, "couldn't read the notification", e)
            lines
        }
    }

    private fun texts(view: View): List<String> = when {
        view.visibility != View.VISIBLE -> emptyList()
        view is TextView -> listOf(view.text.toString())
        view is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun arrowOf(content: Notification): Float? {
        val bitmap = try {
            content.getLargeIcon()?.loadDrawable(this)?.toBitmap(ARROW_SIZE, ARROW_SIZE) ?: return null
        } catch (e: RuntimeException) {
            Log.w(TAG, "couldn't read the arrow", e)
            return null
        }
        val pixels = IntArray(ARROW_SIZE * ARROW_SIZE) { bitmap[it % ARROW_SIZE, it / ARROW_SIZE] }
        // on a transparent background, or in the middle of a colored one
        val background = pixels[ARROW_SIZE / 2 * ARROW_SIZE + 3]
        val opacity = FloatArray(pixels.size) { index ->
            val pixel = pixels[index]
            if (Color.alpha(background) < 128) Color.alpha(pixel) / 255f
            else if (Color.alpha(pixel) < 128) 0f
            else ((Color.luminance(pixel) - Color.luminance(background)).let { if (it < 0) -it else it } * 2.5f).coerceAtMost(1f)
        }
        return MapStep.sideOf(opacity, ARROW_SIZE)
    }

    companion object {
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
        const val VELA = "app.vela"
        private val MAP_APPS = setOf(VELA, GOOGLE_MAPS)
        private const val ARROW_SIZE = 64

        private val _navigation = MutableStateFlow<Navigation?>(null)

        /** null when no map app is guiding. */
        val navigation = _navigation.asStateFlow()

        private fun component(context: Context) = ComponentName(context, NavigationListener::class.java)

        fun isAllowed(context: Context) =
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty().split(':')
                .any { ComponentName.unflattenFromString(it) == component(context) }

        /** Has to be called when the setting changes: the system only connects it when it's asked to. */
        fun reconnect(context: Context) {
            if (isAllowed(context)) requestRebind(component(context))
        }

        fun settings(context: Context): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())

        /** The map apps that can be opened from the page. */
        fun installedApps(context: Context): List<Pair<String, Intent>> = listOf(VELA, GOOGLE_MAPS).mapNotNull { name ->
            val manager = context.packageManager
            val intent = manager.getLaunchIntentForPackage(name) ?: return@mapNotNull null
            try {
                manager.getApplicationLabel(manager.getApplicationInfo(name, 0)).toString() to intent
            } catch (e: PackageManager.NameNotFoundException) {
                Log.d(TAG, "just removed", e)
                null
            }
        }
    }
}
