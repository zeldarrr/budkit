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
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.activities.MainActivity

data class BatteryWidgetLevel(val level: Int, val isCharging: Boolean)

/** Each level is null when unknown. The phone is only shown when its level is set. */
data class BatteryWidgetContent(
    val left: BatteryWidgetLevel? = null,
    val right: BatteryWidgetLevel? = null,
    val case: BatteryWidgetLevel? = null,
    val phone: BatteryWidgetLevel? = null
)

class BatteryWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        // called for new widgets and after a restart, the service only updates them when the battery changes
        appWidgetManager.updateAppWidget(appWidgetIds, createViews(context, content))
    }

    companion object {
        @Volatile
        private var content = BatteryWidgetContent()

        // the content and the ids of the widgets that show it
        @Volatile
        private var lastUpdate: Pair<BatteryWidgetContent, Set<Int>>? = null

        /** Does nothing when there are no widgets, or when they already show this. */
        fun update(context: Context, content: BatteryWidgetContent) {
            this.content = content

            val appWidgetManager = AppWidgetManager.getInstance(context)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(ComponentName(context, BatteryWidget::class.java))
            if (appWidgetIds.isEmpty()) return

            val update = content to appWidgetIds.toSet()
            if (update == lastUpdate) return

            appWidgetManager.updateAppWidget(appWidgetIds, createViews(context, content))
            lastUpdate = update
        }

        private fun createViews(context: Context, content: BatteryWidgetContent): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.battery_widget)

            views.setOnClickPendingIntent(
                R.id.battery_widget,
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            fun show(battery: BatteryWidgetLevel?, name: Int, textId: Int, progressId: Int, chargingIconId: Int) {
                val text = battery?.let { "${it.level}%" } ?: ""
                views.setTextViewText(textId, text)
                views.setContentDescription(textId, "${context.getString(name)} $text".trim())
                views.setProgressBar(progressId, 100, battery?.level ?: 0, false)
                views.setViewVisibility(chargingIconId, if (battery?.isCharging == true) View.VISIBLE else View.GONE)
            }

            show(content.left, R.string.left, R.id.left_battery_widget, R.id.left_battery_progress, R.id.left_charging_icon)
            show(content.right, R.string.right, R.id.right_battery_widget, R.id.right_battery_progress, R.id.right_charging_icon)
            show(content.case, R.string.case_alt, R.id.case_battery_widget, R.id.case_battery_progress, R.id.case_charging_icon)

            views.setViewVisibility(
                R.id.phone_battery_widget_container,
                if (content.phone != null) View.VISIBLE else View.GONE
            )
            if (content.phone != null) {
                show(content.phone, R.string.phone, R.id.phone_battery_widget, R.id.phone_battery_progress, R.id.phone_charging_icon)
            }

            return views
        }
    }
}
