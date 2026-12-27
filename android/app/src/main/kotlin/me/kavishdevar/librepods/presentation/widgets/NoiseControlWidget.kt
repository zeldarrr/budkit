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

package me.kavishdevar.librepods.presentation.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.data.app.LibrePodsIntents
import me.kavishdevar.librepods.services.LibrePodsService
import java.util.concurrent.ConcurrentHashMap

class NoiseControlWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            // the system calls this after a restart too, so reuse what the service last showed instead of clearing it
            val (listeningMode, showOff) = lastShown[appWidgetId] ?: (null to true)
            appWidgetManager.updateAppWidget(
                appWidgetId,
                createViews(context, appWidgetId, listeningMode, showOff)
            )
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { lastShown.remove(it) }
    }

    companion object {
        private val lastShown = ConcurrentHashMap<Int, Pair<Int?, Boolean>>()

        /** Does nothing when the widget already shows this, see [createViews] for the parameters. */
        fun update(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            listeningMode: Int?,
            showOff: Boolean
        ) {
            if (lastShown[appWidgetId] == listeningMode to showOff) return
            appWidgetManager.updateAppWidget(appWidgetId, createViews(context, appWidgetId, listeningMode, showOff))
        }

        /**
         * @param listeningMode the current mode as sent by the AirPods (1 to 4), or null if unknown
         * @param showOff whether the "Off" button should be visible
         */
        private fun createViews(
            context: Context,
            appWidgetId: Int,
            listeningMode: Int?,
            showOff: Boolean
        ): RemoteViews {
            lastShown[appWidgetId] = listeningMode to showOff

            val views = RemoteViews(context.packageName, R.layout.listening_mode_widget)

            fun setupButton(buttonId: Int, iconId: Int, textId: Int, mode: NoiseControlMode, shape: Int) {
                val modeValue = mode.ordinal + 1
                val isChecked = listeningMode == modeValue
                val contentColor = if (isChecked) R.color.widget_on_checked else R.color.widget_on_container

                views.setInt(
                    buttonId,
                    "setBackgroundResource",
                    if (isChecked) R.drawable.shape_widget_button_checked else shape
                )
                // resources rather than values: the launcher picks the light or dark variant
                views.setColor(iconId, "setColorFilter", contentColor)
                views.setColor(textId, "setTextColor", contentColor)
                views.setOnClickPendingIntent(
                    buttonId,
                    createModePendingIntent(context, appWidgetId, modeValue)
                )
            }

            setupButton(
                buttonId = R.id.widget_off_button,
                iconId = R.id.widget_off_icon,
                textId = R.id.widget_off_text,
                mode = NoiseControlMode.OFF,
                shape = R.drawable.shape_widget_button_start
            )
            // becomes the first button when "Off" is hidden
            setupButton(
                buttonId = R.id.widget_transparency_button,
                iconId = R.id.widget_transparency_icon,
                textId = R.id.widget_transparency_text,
                mode = NoiseControlMode.TRANSPARENCY,
                shape = if (showOff) R.drawable.shape_widget_button_middle else R.drawable.shape_widget_button_start
            )
            setupButton(
                buttonId = R.id.widget_adaptive_button,
                iconId = R.id.widget_adaptive_icon,
                textId = R.id.widget_adaptive_text,
                mode = NoiseControlMode.ADAPTIVE,
                shape = R.drawable.shape_widget_button_middle
            )
            setupButton(
                buttonId = R.id.widget_anc_button,
                iconId = R.id.widget_anc_icon,
                textId = R.id.widget_anc_text,
                mode = NoiseControlMode.NOISE_CANCELLATION,
                shape = R.drawable.shape_widget_button_end
            )

            views.setViewVisibility(
                R.id.widget_off_button,
                if (showOff) View.VISIBLE else View.GONE
            )
            views.setViewLayoutMargin(
                R.id.widget_transparency_button,
                RemoteViews.MARGIN_START,
                if (showOff) 2f else 12f,
                TypedValue.COMPLEX_UNIT_DIP
            )

            return views
        }

        private fun createModePendingIntent(
            context: Context,
            appWidgetId: Int,
            mode: Int
        ): PendingIntent {
            val intent = Intent(context, LibrePodsService::class.java).apply {
                action = LibrePodsIntents.ACTION_SET_ANC_MODE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(LibrePodsIntents.Extras.ANC_MODE, mode)
            }

            // extras aren't compared when matching PendingIntents, so every button of every widget needs its own request code
            return PendingIntent.getForegroundService(
                context,
                appWidgetId * 10 + mode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
