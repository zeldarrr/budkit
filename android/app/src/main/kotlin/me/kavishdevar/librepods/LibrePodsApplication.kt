package me.kavishdevar.librepods

import android.app.Application
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.room3.Room
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import me.kavishdevar.librepods.appfunctions.ExternalControlRepository
import me.kavishdevar.librepods.core.utils.GestureFeedback
import me.kavishdevar.librepods.database.LibrePodsDatabase
import me.kavishdevar.librepods.findmy.LastPlaces
import me.kavishdevar.librepods.guide.GuideStore
import me.kavishdevar.librepods.presentation.overlays.IslandWindow
import me.kavishdevar.librepods.presentation.overlays.ProximityCardWindow
import me.kavishdevar.librepods.presentation.overlays.SleepCardWindow
import me.kavishdevar.librepods.repository.AppDataRepository
import me.kavishdevar.librepods.repository.AppleRepository
import me.kavishdevar.librepods.repository.HeartRateRepository
import me.kavishdevar.librepods.repository.RecordingRepository
import me.kavishdevar.librepods.repository.WidgetConfigRepository
import me.kavishdevar.librepods.services.LibrePodsAccessibilityService
import me.kavishdevar.librepods.link.LinkAccess
import me.kavishdevar.librepods.music.MusicLibrary
import me.kavishdevar.librepods.music.MusicStore
import me.kavishdevar.librepods.utils.XposedServiceHolder
import me.kavishdevar.librepods.utils.XposedState

class LibrePodsApplication: Application(), XposedServiceHelper.OnServiceListener, DefaultLifecycleObserver {
    lateinit var database: LibrePodsDatabase
        private set

    val appleRepository by lazy { AppleRepository(database.appleDao()) }
    val appDataRepository by lazy { AppDataRepository(database.appSettingsDao(), database.appStateDao()) }
    val widgetConfigRepository by lazy { WidgetConfigRepository(database.widgetConfigDao()) }

    val recordingRepository by lazy { RecordingRepository(applicationContext) }
    val heartRateRepository by lazy { HeartRateRepository(database.heartRateDao()) }

    val externalControlRepository by lazy { ExternalControlRepository(applicationContext) }
    val linkAccess by lazy { LinkAccess(applicationContext) }
    val lastPlaces by lazy { LastPlaces(applicationContext) }
    val musicLibrary by lazy { MusicLibrary(applicationContext) }
    val musicStore by lazy { MusicStore(applicationContext) }
    val guideStore by lazy { GuideStore(applicationContext) }

    val healthConnectClient: HealthConnectClient? by lazy {
        val status = HealthConnectClient.getSdkStatus(this)
        if (status == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(this)
        } else {
            null
        }
    }

    lateinit var islandWindow: IslandWindow
        private set

    lateinit var proximityCardWindow: ProximityCardWindow
        private set

    lateinit var sleepCardWindow: SleepCardWindow
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super<Application>.onCreate()

        System.loadLibrary("hiddenapi")

        database = Room.databaseBuilder(
            applicationContext,
            LibrePodsDatabase::class.java,
            "librepods.db"
        ).build()

        XposedServiceHelper.registerListener(this)

        runBlocking(Dispatchers.IO) {
            appDataRepository.awaitInitialized()
        }

        islandWindow = IslandWindow(applicationContext, appDataRepository.settings.value)
        proximityCardWindow = ProximityCardWindow(applicationContext, appDataRepository.settings.value)
        sleepCardWindow = SleepCardWindow(applicationContext, appDataRepository.settings.value)

        scope.launch {
            LibrePodsAccessibilityService.instance.collect {
                Log.d("LibrePodsApplication", "LibrePodsAccessibilityService instance: $it")
                islandWindow.updateContext(it?: applicationContext)
                proximityCardWindow.updateContext(it?: applicationContext)
                sleepCardWindow.updateContext(it ?: applicationContext)
            }
        }

        scope.launch {
            appDataRepository.settings.collect {
                islandWindow.updateSettings(it)
                proximityCardWindow.updateSettings(it)
                sleepCardWindow.updateSettings(it)
            }
        }

        ProcessLifecycleOwner.get().lifecycle.addObserver(this)

        GestureFeedback.init(this)

        externalControlRepository.publishStates()
    }

    override fun onResume(owner: LifecycleOwner) {
        XposedState.isAvailable = XposedServiceHolder.service != null
        XposedState.bluetoothScopeEnabled = XposedServiceHolder.service?.scope?.contains("com.google.android.bluetooth") == true || XposedServiceHolder.service?.scope?.contains("com.android.bluetooth") == true
    }

    override fun onServiceBind(service: XposedService) {
        XposedServiceHolder.service = service
        XposedState.isAvailable = true
        XposedState.bluetoothScopeEnabled = XposedServiceHolder.service?.scope?.contains("com.google.android.bluetooth") == true || XposedServiceHolder.service?.scope?.contains("com.android.bluetooth") == true
    }

    override fun onServiceDied(p0: XposedService) {
        XposedServiceHolder.service = null
        XposedState.isAvailable = false
    }
}
