package me.kavishdevar.librepods.presentation.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device
import me.kavishdevar.librepods.presentation.components.primitives.LocalBarSpace
import me.kavishdevar.librepods.presentation.screens.music.LocalMusicBar
import me.kavishdevar.librepods.presentation.screens.music.MusicHost

@Composable
fun AppNavGraph(
    backStack: NavBackStack<Screen>,
    devicesState: State<Map<MacAddress, Device<*, *, *>>>,
    showReleaseNotes: Boolean = false,
    updatesShown: () -> Unit = {},
    onboardingComplete: () -> Unit = {},
    isPlayerWanted: Boolean = false,
    onPlayerShown: () -> Unit = {}
) {
    val backRequests = remember { Channel<CompletableDeferred<Unit>>(Channel.BUFFERED) }

    val devices by devicesState
    val context = LocalContext.current

    val application = remember(context) { context.applicationContext as LibrePodsApplication }
    val appDataRepository = remember(application) { application.appDataRepository }
    val recordingRepository = remember(application) { application.recordingRepository }
    val heartRateRepository = remember(application) { application.heartRateRepository }

    val currentShowReleaseNotes by rememberUpdatedState(showReleaseNotes)
    val currentUpdatesShown by rememberUpdatedState(updatesShown)
    val currentOnboardingComplete by rememberUpdatedState(onboardingComplete)

    val currentDevice: Device<*, *, *>? = devices[backStack.lastOrNull()?.let { (it as? DeviceScreen)?.macAddress }]

    // For example opened by an assistant while Bluetooth is off. There would be nothing to see.
    val isDeviceMissing = currentDevice == null && backStack.lastOrNull() is DeviceScreen
    LaunchedEffect(isDeviceMissing) {
        if (!isDeviceMissing) return@LaunchedEffect
        // they take a moment to load
        delay(2.seconds)
        while (backStack.size > 1 && backStack.lastOrNull() is DeviceScreen) backStack.removeAt(backStack.lastIndex)
    }

    LaunchedEffect(currentDevice) {
        val device = currentDevice as? AppleDevice ?: return@LaunchedEffect

        var wasConnected = false

        device.connectionState.collect { state ->
            when (state) {
                ConnectionState.CONNECTED -> {
                    wasConnected = true
                }

                ConnectionState.DISCONNECTED -> {
                    if (!wasConnected) return@collect

                    while (
                        backStack.size > 1 &&
                        (backStack.lastOrNull() as? DeviceScreen)?.worksWithoutConnection == false
                    ) {
                        val completed = CompletableDeferred<Unit>()
                        backRequests.send(completed)
                        completed.await()
                    }
                }

                else -> Unit
            }
        }
    }

    val appSettings by appDataRepository.settings.collectAsState()
    val swipeAnywhereForBack by rememberUpdatedState(appSettings.swipeAnywhereForBack)

    val goBack = remember(backStack) {
        {
            if (backStack.size > 1) {
                backStack.removeAt(backStack.lastIndex)
            }
        }
    }

    val sceneStrategies = remember(backStack, goBack) {
        listOf(
            SwipeBackSceneStrategy<Screen>(
                backStackSize = { backStack.size },
                swipeEnabled = { swipeAnywhereForBack },
                backRequests = backRequests,
                onDismiss = goBack,
                sections = setOf(Screen.Music.toString(), Screen.AppSettings.toString())
            )
        )
    }

    // The entries are compared by their content, so this has to stay the same instance. Everything
    // that changes over time is read inside of the entry.
    val entryProvider = remember(backStack, devicesState, application) {
        { screen: Screen ->
            NavEntry(screen, contentKey = screen.toString()) {
                CompositionLocalProvider(LocalBarSpace provides LocalMusicBar.current(screen)) {
                    RenderScreenContent(
                        screen = screen,
                        backStack = backStack,
                        backRequests = backRequests,
                        devices = devicesState.value,
                        appDataRepository = appDataRepository,
                        recordingRepository = recordingRepository,
                        heartRateRepository = heartRateRepository,
                        showReleaseNotes = currentShowReleaseNotes,
                        updatesShown = { currentUpdatesShown() },
                        onboardingComplete = { currentOnboardingComplete() }
                    )
                }
            }
        }
    }

    MusicHost(backStack, devices, isPlayerWanted, onPlayerShown) { SharedTransitionLayout {
        CompositionLocalProvider(
            LocalSharedTransitionScope provides this,
        ) {
            NavDisplay(
                sharedTransitionScope = this,
                backStack = backStack,
                sceneStrategies = sceneStrategies,
                onBack = goBack,
                entryProvider = entryProvider,
                // the scene animates the screens on its own
                transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                predictivePopTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None }
            )
        }
    } }
}
