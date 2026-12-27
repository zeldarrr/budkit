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

package me.kavishdevar.librepods.presentation.overlays

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.database.app.AppSettingsEntity

/** Shows [ProximityCardContent] at the bottom of the screen, until it's dismissed. */
class ProximityCardWindow(
    context: Context,
    appSettings: AppSettingsEntity
) : OverlayWindow(context, appSettings) {
    private var info by mutableStateOf(SampleCardInfo)
    private var isShown by mutableStateOf(false)
    private var onConnect: () -> Unit = {}

    fun show(
        name: String,
        batteries: Set<Battery>,
        spec: AirPodsSpec,
        connectionState: ConnectionState,
        onConnect: () -> Unit
    ) = onMainThread {
        info = CardInfo(name = name, spec = spec, batteries = batteries, connectionState = connectionState)
        this.onConnect = onConnect
        isShown = true
        addView()
    }

    fun updateBatteries(batteries: Set<Battery>) = onMainThread { info = info.copy(batteries = batteries) }

    fun updateConnectionState(state: ConnectionState) = onMainThread { info = info.copy(connectionState = state) }

    fun close() = onMainThread { isShown = false }

    // touching what's behind it closes it, like any sheet
    override fun onViewCreated(view: View) = view.setOnTouchListener { _, event ->
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) close()
        false
    }

    override fun createLayoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        dimAmount = 0.32f
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "LibrePods card"
    }

    @Composable
    override fun Content() {
        val configuration = LocalConfiguration.current
        val density = LocalDensity.current
        val navigationBar = remember(configuration, density) {
            val insets = windowManager.maximumWindowMetrics.windowInsets
            with(density) { insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom.toDp() }
        }

        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
            ProximityCardContent(
                info = info,
                isShown = isShown,
                onConnect = { onConnect() },
                onDismiss = ::close,
                onClosed = { if (!isShown) removeView() },
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = navigationBar.coerceAtLeast(12.dp))
                    .widthIn(max = 480.dp)
            )
        }
    }
}
