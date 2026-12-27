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
import android.graphics.Region
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.database.app.AppSettingsEntity
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.seconds

enum class IslandType {
    CONNECTED,
    TAKING_OVER,
    MOVED_TO_REMOTE,
    MOVED_TO_OTHER_DEVICE,
}

enum class IslandState {
    COMPACT,
    EXPANDED,
    CLOSE
}

/** Shows [IslandContent] at the top of the screen for a few seconds. */
class IslandWindow(
    context: Context,
    appSettings: AppSettingsEntity
) : OverlayWindow(context, appSettings) {
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var closeJob: Job? = null

    private var info by mutableStateOf(SampleIslandInfo)
    private var state by mutableStateOf(IslandState.CLOSE)
    private var isOpen = false
    private var pillBounds: Rect? = null

    // its touchable area is set instead. Android doesn't let touches through the other kind of window, even there
    private val keepsSize: Boolean
        get() = usesAccessibilityService

    private var onListeningModeChanged: (Int) -> Unit = {}
    private var onAdaptiveStrengthChanged: (Int) -> Unit = {}
    private var openApp: () -> Unit = {}

    private val staysVisible: Boolean
        get() = usesAccessibilityService && appSettings.islandSettings.keepCompactVisible

    fun show(
        info: IslandInfo,
        openApp: () -> Unit,
        onListeningModeChanged: (Int) -> Unit = {},
        onAdaptiveStrengthChanged: (Int) -> Unit = {}
    ) = onMainThread {
        this.info = info
        this.openApp = openApp
        this.onListeningModeChanged = onListeningModeChanged
        this.onAdaptiveStrengthChanged = onAdaptiveStrengthChanged

        changeState(if (appSettings.islandSettings.enableExpanded) IslandState.EXPANDED else IslandState.COMPACT)
        addView()
        closeLater()
    }

    fun updateBatteries(batteries: Set<Battery>) = onMainThread { info = info.copy(batteries = batteries) }

    fun updateListeningMode(mode: Int, adaptiveStrength: Int, showOff: Boolean) = onMainThread {
        info = info.copy(listeningMode = mode, adaptiveStrength = adaptiveStrength, showOffListeningMode = showOff)
    }

    fun close() = onMainThread {
        closeJob?.cancel()
        changeState(IslandState.CLOSE)
    }

    private fun dismiss() {
        if (staysVisible && state == IslandState.EXPANDED) changeState(IslandState.COMPACT) else close()
    }

    private fun closeLater() {
        closeJob?.cancel()
        closeJob = scope.launch {
            delay(DURATION)
            changeState(if (staysVisible) IslandState.COMPACT else IslandState.CLOSE)
        }
    }

    private fun changeState(state: IslandState) {
        this.state = state
        // the window has to be large enough before the content opens
        if (state == IslandState.EXPANDED) onOpenChanged(true)
    }

    private fun onOpenChanged(isOpen: Boolean) {
        if (this.isOpen == isOpen) return
        this.isOpen = isOpen
        if (keepsSize) updateTouchableArea() else updateLayoutParams()
    }

    /** Only the pill gets the touches when it's closed, what's around it belongs to the app below. */
    private fun updateTouchableArea() {
        val pill = pillBounds?.takeIf { !isOpen }
        setTouchableRegion(pill?.let { Region(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt()) })
    }

    override fun createLayoutParams() = WindowManager.LayoutParams(
        // wrapping the content is limited to the width of a dialog
        if (isOpen || keepsSize) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "LibrePods island"
    }

    @Composable
    override fun isDark(settings: AppSettingsEntity): Boolean =
        // the one of Apple is always black
        settings.designSystem == DesignSystem.Apple || super.isDark(settings)

    @Composable
    override fun Content() {
        Box(contentAlignment = Alignment.TopCenter) {
            IslandContent(
                state = state,
                info = info,
                placement = rememberPlacement(),
                showListeningModes = appSettings.islandSettings.showListeningModeControl,
                onListeningModeChanged = {
                    info = info.copy(listeningMode = it)
                    onListeningModeChanged(it)
                },
                onAdaptiveStrengthChanged = {
                    info = info.copy(adaptiveStrength = it)
                    onAdaptiveStrengthChanged(it)
                },
                onExpand = {
                    changeState(IslandState.EXPANDED)
                    closeLater()
                },
                onDismiss = ::dismiss,
                openApp = {
                    openApp()
                    dismiss()
                },
                onTouch = { if (state != IslandState.CLOSE) closeLater() },
                onOpenChanged = ::onOpenChanged,
                keepsSize = keepsSize,
                onPillPlaced = {
                    pillBounds = it
                    if (keepsSize) updateTouchableArea()
                },
                onClosed = {
                    // it may have been shown again in the meantime
                    if (state == IslandState.CLOSE) removeView()
                }
            )
        }
    }

    /** The status bar gets the touches in its area: only the accessibility service can put the pill around the camera. */
    @Composable
    private fun rememberPlacement(): IslandPlacement {
        val configuration = LocalConfiguration.current
        val density = LocalDensity.current

        return remember(configuration, density, usesAccessibilityService) {
            with(density) {
                val metrics = windowManager.maximumWindowMetrics
                val insets = metrics.windowInsets
                val statusBar = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
                ).top.toDp()

                val camera = insets.displayCutout?.boundingRectTop?.takeIf {
                    !it.isEmpty && (it.centerX() - metrics.bounds.centerX()).absoluteValue.toDp() < 24.dp
                }
                val cameraCenter = camera?.centerY()?.toDp() ?: (statusBar / 2)

                val belowStatusBar = statusBar + 4.dp
                val aroundCamera = (cameraCenter - COMPACT_HEIGHT / 2).coerceAtLeast(0.dp)

                IslandPlacement(
                    compactTop = if (usesAccessibilityService && statusBar > 0.dp) aroundCamera else belowStatusBar,
                    expandedTop = belowStatusBar,
                    expandedWidth = minOf(metrics.bounds.width().toDp() - 24.dp, MAX_WIDTH),
                    cameraCenter = cameraCenter,
                    cameraWidth = camera?.width()?.toDp()?.takeIf { usesAccessibilityService }
                )
            }
        }
    }

    private companion object {
        val DURATION = 5.seconds
        val MAX_WIDTH = 420.dp
    }
}
