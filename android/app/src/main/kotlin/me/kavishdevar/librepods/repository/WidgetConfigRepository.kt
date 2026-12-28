package me.kavishdevar.librepods.repository

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.database.widget.WidgetConfigDao
import me.kavishdevar.librepods.database.widget.WidgetConfigEntity

class WidgetConfigRepository(
    private val widgetConfigDao: WidgetConfigDao
) {
    private val _widgetConfigs = MutableStateFlow<List<WidgetConfigEntity>>(emptyList())
    val widgetConfigs: StateFlow<List<WidgetConfigEntity>> = _widgetConfigs.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            _widgetConfigs.value = try {
                widgetConfigDao.getAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("WidgetConfigRepository", "couldn't read", e)
                return@launch
            }
        }
    }

    fun setWidgetConfig(widgetConfig: WidgetConfigEntity) {
        val existingConfig = _widgetConfigs.value.find { it.appWidgetId == widgetConfig.appWidgetId }
        if (existingConfig != null) {
            val updatedConfigs = _widgetConfigs.value.map {
                if (it.appWidgetId == widgetConfig.appWidgetId) widgetConfig else it
            }
            _widgetConfigs.value = updatedConfigs
        } else {
            _widgetConfigs.value += widgetConfig
        }

        scope.launch {
            try {
                widgetConfigDao.upsert(widgetConfig)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // the storage may be full, the widget works until the app restarts
                Log.e("WidgetConfigRepository", "couldn't save", e)
            }
        }
    }
}
