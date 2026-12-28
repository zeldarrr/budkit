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
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.database.app.AppSettingsEntity
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.apple.ShapedIcon
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.roundedShape
import me.kavishdevar.librepods.presentation.screens.music.MusicIcons

/** Says that what plays is about to stop, at the bottom of the screen. Touching anything means that the user is awake. */
class SleepCardWindow(context: Context, appSettings: AppSettingsEntity) : OverlayWindow(context, appSettings) {
    private var isShown by mutableStateOf(false)
    private var endsAt by mutableLongStateOf(0L)
    private var onAwake: () -> Unit = {}

    fun show(duration: Duration, onAwake: () -> Unit) = onMainThread {
        this.onAwake = onAwake
        endsAt = SystemClock.elapsedRealtime() + duration.inWholeMilliseconds
        isShown = true
        addView()
    }

    fun close() = onMainThread { isShown = false }

    override fun onViewCreated(view: View) = view.setOnTouchListener { _, event ->
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE && isShown) onAwake()
        false
    }

    override fun createLayoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "BudKit sleep"
    }

    @Composable
    override fun Content() {
        val configuration = LocalConfiguration.current
        val density = LocalDensity.current
        val navigationBar = remember(configuration, density) {
            val insets = windowManager.maximumWindowMetrics.windowInsets
            with(density) { insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom.toDp() }
        }

        var secondsLeft by remember { mutableIntStateOf(0) }
        LaunchedEffect(endsAt) {
            while (true) {
                secondsLeft = ((endsAt - SystemClock.elapsedRealtime() + 500) / 1000).toInt().coerceAtLeast(0)
                delay(1.seconds)
            }
        }

        val visibility = remember { MutableTransitionState(false) }
        visibility.targetState = isShown
        LaunchedEffect(visibility.isIdle, visibility.currentState) {
            // it may have been shown again in the meantime
            if (visibility.isIdle && !visibility.currentState && !isShown) removeView()
        }

        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(
            visibleState = visibility,
            enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
            exit = slideOutVertically(motion.defaultSpatialSpec()) { it } + fadeOut(motion.defaultEffectsSpec())
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                SleepCard(
                    secondsLeft = secondsLeft,
                    onAwake = { onAwake() },
                    modifier = Modifier
                        .padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = navigationBar.coerceAtLeast(12.dp))
                        .widthIn(max = 480.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SleepCard(secondsLeft: Int, onAwake: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onAwake,
        modifier = modifier,
        shape = roundedShape(40.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        shadowElevation = 6.dp
    ) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShapedIcon(MusicIcons.Sleep, shape = MaterialShapes.Cookie7Sided, size = 56.dp, iconSize = 30.dp)
            Text(stringResource(R.string.sleep_card_title), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.sleep_card_text, secondsLeft),
                style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center
            )
            ExpressiveButton(stringResource(R.string.sleep_card_continue), onClick = onAwake, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Preview
@Composable
private fun SleepCardPreview() {
    LibrePodsTheme(AppSettingsEntity()) { SleepCard(secondsLeft = 42, onAwake = {}) }
}
