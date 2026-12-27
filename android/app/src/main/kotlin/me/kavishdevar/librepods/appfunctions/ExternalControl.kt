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

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.appfunctions.AppFunctionManager
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.BuildConfig
import kotlin.time.Duration.Companion.seconds

private const val TAG = "ExternalControl"

/** What other apps can do with app functions. */
data class ExternalControlSettings(
    val isEnabled: Boolean = true,
    /** The heart rate, and the recordings made with the microphone. */
    val isSensitiveEnabled: Boolean = false
) {
    internal fun allows(isSensitive: Boolean) = isEnabled && (isSensitiveEnabled || !isSensitive)
}

class ExternalControlRepository(private val context: Context) {
    private val preferences = context.getSharedPreferences("external_control", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _settings = MutableStateFlow(
        ExternalControlSettings().let { defaults ->
            ExternalControlSettings(
                isEnabled = preferences.getBoolean(ENABLED, defaults.isEnabled),
                isSensitiveEnabled = preferences.getBoolean(SENSITIVE, defaults.isSensitiveEnabled)
            )
        }
    )
    val settings = _settings.asStateFlow()

    fun update(settings: ExternalControlSettings) {
        _settings.value = settings
        preferences.edit {
            putBoolean(ENABLED, settings.isEnabled)
            putBoolean(SENSITIVE, settings.isSensitiveEnabled)
        }
    }

    /** The app is killed right after. */
    fun reset() {
        _settings.value = ExternalControlSettings()
        preferences.edit(commit = true) {
            remove(ENABLED)
            remove(SENSITIVE)
        }
    }

    /**
     * Also tells Android which functions are turned off, so that assistants don't offer them. It isn't what protects
     * them, [BaseLibrePodsAppFunctionService] checks the settings each time.
     */
    fun publishStates() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        scope.launch {
            settings.collectLatest { settings ->
                val state = "${settings.isEnabled}/${settings.isSensitiveEnabled}/${BuildConfig.VERSION_CODE}"
                val published = preferences.getString(PUBLISHED, null)
                // it's what the functions are declared with
                if (published == state || published == null && settings == ExternalControlSettings()) return@collectLatest

                // Android only knows the functions a bit after the app was installed or updated
                repeat(MAX_ATTEMPTS) { attempt ->
                    delay(RETRY_DELAY * attempt)
                    if (publish(settings)) {
                        preferences.edit { putString(PUBLISHED, state) }
                        return@collectLatest
                    }
                }
                Log.w(TAG, "couldn't update the state of the app functions, it will be tried again the next time")
            }
        }
    }

    private suspend fun publish(settings: ExternalControlSettings): Boolean {
        // null when this device doesn't have app functions
        val manager = AppFunctionManager.getInstance(context) ?: return true
        return try {
            LibrePodsFunctions.ids.forEach { (id, isSensitive) ->
                manager.setAppFunctionEnabled(
                    id,
                    if (settings.allows(isSensitive)) AppFunctionManager.APP_FUNCTION_STATE_ENABLED
                    else AppFunctionManager.APP_FUNCTION_STATE_DISABLED
                )
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "the state of the app functions can't be updated yet", e)
            false
        }
    }

    private companion object {
        const val ENABLED = "enabled"
        const val SENSITIVE = "sensitive"
        const val PUBLISHED = "published"
        const val MAX_ATTEMPTS = 6
        val RETRY_DELAY = 5.seconds
    }
}
