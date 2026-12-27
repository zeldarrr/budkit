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

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Region
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import me.kavishdevar.librepods.data.app.Design
import me.kavishdevar.librepods.data.app.NightTheme
import me.kavishdevar.librepods.database.app.AppSettingsEntity
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme

/**
 * A window above the other apps. It needs either the accessibility service or the permission to draw over other apps:
 * without them, showing it does nothing.
 */
abstract class OverlayWindow(
    private var context: Context,
    appSettings: AppSettingsEntity
) {
    protected var appSettings by mutableStateOf(appSettings)
        private set

    protected var windowManager: WindowManager = context.getSystemService(WindowManager::class.java)
        private set

    protected val usesAccessibilityService: Boolean
        get() = context is AccessibilityService

    /** The type of window that the current context can add. */
    protected val windowType: Int
        get() = if (usesAccessibilityService) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

    private val handler = Handler(Looper.getMainLooper())

    private var view: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null

    val isVisible: Boolean
        get() = view?.parent != null

    protected abstract fun createLayoutParams(): WindowManager.LayoutParams

    @Composable
    protected abstract fun Content()

    fun updateContext(context: Context) = onMainThread {
        if (context !== this.context) {
            // the view belongs to the previous context
            val wasVisible = isVisible
            removeView()
            this.context = context
            windowManager = context.getSystemService(WindowManager::class.java)
            if (wasVisible) addView()
        }
    }

    fun updateSettings(appSettings: AppSettingsEntity) = onMainThread {
        this.appSettings = appSettings
    }

    protected fun onMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else handler.post(block)
    }

    protected fun addView() {
        if (isVisible) return

        if (!usesAccessibilityService && !Settings.canDrawOverlays(context)) {
            Log.w(TAG, "not allowed to draw over other apps")
            return
        }

        val owner = OverlayLifecycleOwner()
        val view = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            onViewCreated(this)
            setContent { ThemedContent() }
        }

        lifecycleOwner = owner
        this.view = view

        try {
            owner.start()
            windowManager.addView(view, createLayoutParams())
        } catch (e: Exception) {
            Log.e(TAG, "couldn't add the window", e)
            removeView()
        }
    }

    protected open fun onViewCreated(view: View) {}

    protected fun updateLayoutParams() {
        val view = view ?: return
        if (view.parent != null) windowManager.updateViewLayout(view, createLayoutParams())
    }

    /** @param region where the window can be touched, null for everywhere. The rest goes to what's below */
    protected fun setTouchableRegion(region: Region?) {
        view?.rootSurfaceControl?.setTouchableRegion(region)
    }

    protected fun removeView() {
        try {
            view?.let { if (it.parent != null) windowManager.removeView(it) }
            lifecycleOwner?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "couldn't remove the window", e)
        } finally {
            view = null
            lifecycleOwner = null
        }
    }

    @Composable
    private fun ThemedContent() {
        val settings = appSettings

        LibrePodsTheme(
            design = Design(
                system = settings.designSystem,
                iconStyle = settings.iconStyle,
                colorStyle = settings.colorStyle,
                paletteStyle = settings.paletteStyle,
                overrideMaterialColor = settings.overrideMaterialColor,
                contrastLevel = settings.contrastLevel,
                amoledMode = settings.amoledMode
            ),
            accessibilitySettings = settings.accessibilitySettings,
            fontSettings = settings.fontSettings,
            darkTheme = isDark(settings)
        ) {
            Content()
        }
    }

    @Composable
    protected open fun isDark(settings: AppSettingsEntity): Boolean = when (settings.nightMode) {
        NightTheme.Dark -> true
        NightTheme.Light -> false
        NightTheme.System -> isSystemInDarkTheme()
    }

    private companion object {
        const val TAG = "OverlayWindow"
    }
}

private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle
        field = LifecycleRegistry(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    fun start() {
        savedStateRegistryController.performRestore(null)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun stop() {
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}
