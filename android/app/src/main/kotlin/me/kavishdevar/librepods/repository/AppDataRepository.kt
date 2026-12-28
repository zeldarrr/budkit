package me.kavishdevar.librepods.repository

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.database.app.AppSettingsDao
import me.kavishdevar.librepods.database.app.AppSettingsEntity
import me.kavishdevar.librepods.database.app.AppStateDao
import me.kavishdevar.librepods.database.app.AppStateEntity

class AppDataRepository(
    private val settingsDao: AppSettingsDao,
    private val stateDao: AppStateDao,
) {
    private val initialized = CompletableDeferred<Unit>()

    suspend fun awaitInitialized() {
        initialized.await()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _settings = MutableStateFlow(AppSettingsEntity())
    val settings: StateFlow<AppSettingsEntity> = _settings.asStateFlow()

    private val _state = MutableStateFlow(AppStateEntity())
    val state: StateFlow<AppStateEntity> = _state.asStateFlow()

    init {
        scope.launch {
            _settings.value = read { settingsDao.get() } ?: AppSettingsEntity()
            _state.value = read { stateDao.get() } ?: AppStateEntity()
            // before anyone can change them
            launch(start = CoroutineStart.UNDISPATCHED) { _settings.saveChanges(settingsDao::upsert) }
            launch(start = CoroutineStart.UNDISPATCHED) { _state.saveChanges(stateDao::upsert) }
            initialized.complete(Unit)
        }
    }

    /** The app has to open even if what it saved can't be read anymore, for example by an older version. */
    private suspend fun <T> read(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("AppDataRepository", "couldn't read what was saved, starting again from the default settings", e)
        null
    }

    fun updateSettings(
        transform: (AppSettingsEntity) -> AppSettingsEntity
    ) = _settings.update(transform)

    fun updateState(
        transform: (AppStateEntity) -> AppStateEntity
    ) = _state.update(transform)

    /** Returns once it's saved: the app is closed right after. */
    suspend fun resetAppSettings() {
        val settings = AppSettingsEntity()
        _settings.value = settings
        try {
            withContext(Dispatchers.IO) { settingsDao.upsert(settings) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("AppDataRepository", "couldn't save the default settings", e)
        }
    }
}
