package me.kavishdevar.librepods.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.NavBackStack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device
import me.kavishdevar.librepods.data.updates.updates
import me.kavishdevar.librepods.presentation.screens.DeviceListScreen
import me.kavishdevar.librepods.presentation.screens.OpenSourceLicensesScreen
import me.kavishdevar.librepods.presentation.screens.ReleaseNotesScreen
import me.kavishdevar.librepods.presentation.screens.apple.AboutScreen
import me.kavishdevar.librepods.presentation.screens.apple.ConnectionSettingsScreen
import me.kavishdevar.librepods.presentation.screens.apple.ControlsMoreScreen
import me.kavishdevar.librepods.presentation.screens.apple.ControlsSettingsScreen
import me.kavishdevar.librepods.presentation.screens.apple.DeviceMoreScreen
import me.kavishdevar.librepods.presentation.screens.apple.FindScreen
import me.kavishdevar.librepods.presentation.screens.apple.GestureSpeedScreen
import me.kavishdevar.librepods.presentation.screens.apple.HeadMouseRoute
import me.kavishdevar.librepods.presentation.screens.apple.IntercomRoute
import me.kavishdevar.librepods.presentation.screens.apple.ParametricEqRoute
import me.kavishdevar.librepods.presentation.screens.apple.PopupSettingsRoute
import me.kavishdevar.librepods.presentation.screens.apple.PopupsMoreScreen
import me.kavishdevar.librepods.presentation.screens.apple.SoundGuideRoute
import me.kavishdevar.librepods.presentation.screens.apple.ConversationScreen
import me.kavishdevar.librepods.presentation.screens.apple.SoundMoreScreen
import me.kavishdevar.librepods.presentation.screens.apple.SceneScreen
import me.kavishdevar.librepods.presentation.screens.apple.ScenesScreen
import me.kavishdevar.librepods.presentation.screens.apple.SoundSettingsScreen
import me.kavishdevar.librepods.presentation.screens.apple.SpatialSetupRoute
import me.kavishdevar.librepods.presentation.screens.apple.SpatialViewRoute
import me.kavishdevar.librepods.presentation.screens.apple.ToolsScreen
import me.kavishdevar.librepods.presentation.screens.settings.AdvancedSettingsScreen
import me.kavishdevar.librepods.presentation.screens.settings.ExternalControlRoute
import me.kavishdevar.librepods.presentation.screens.settings.HelpScreen
import me.kavishdevar.librepods.presentation.screens.intro.IntroScreen
import me.kavishdevar.librepods.presentation.screens.settings.appearance.AppAppearanceScreen
import me.kavishdevar.librepods.presentation.screens.settings.appearance.BarAndPlayerScreen
import me.kavishdevar.librepods.presentation.screens.apple.AppleSettingsRoute
import me.kavishdevar.librepods.presentation.screens.apple.DebugRoute
import me.kavishdevar.librepods.presentation.screens.apple.EqualizerRoute
import me.kavishdevar.librepods.presentation.screens.apple.HeadTrackingScreen
import me.kavishdevar.librepods.presentation.screens.apple.HearingAidAdjustmentsScreen
import me.kavishdevar.librepods.presentation.screens.apple.HearingAidScreen
import me.kavishdevar.librepods.presentation.screens.apple.HearingProtectionScreen
import me.kavishdevar.librepods.presentation.screens.apple.CameraControlRoute
import me.kavishdevar.librepods.presentation.screens.apple.HeartRateRoute
import me.kavishdevar.librepods.presentation.screens.apple.LongPress
import me.kavishdevar.librepods.presentation.screens.apple.MicrophoneSettingsRoute
import me.kavishdevar.librepods.presentation.screens.apple.ProxConnectSettingsRoute
import me.kavishdevar.librepods.presentation.screens.apple.RecordingScreenRoute
import me.kavishdevar.librepods.presentation.screens.apple.RenameScreen
import me.kavishdevar.librepods.presentation.screens.apple.TransparencySettingsScreen
import me.kavishdevar.librepods.presentation.screens.apple.UpdateHearingTestRoute
import me.kavishdevar.librepods.presentation.screens.music.MusicCollectionScreen
import me.kavishdevar.librepods.presentation.screens.music.MusicHomeScreen
import me.kavishdevar.librepods.presentation.screens.music.MusicSearchScreen
import me.kavishdevar.librepods.presentation.screens.onboarding.OnboardingScreen
import me.kavishdevar.librepods.presentation.screens.settings.AppSettingsScreen
import me.kavishdevar.librepods.presentation.screens.settings.BLESettingsScreenRoute
import me.kavishdevar.librepods.presentation.screens.settings.appearance.AppColorSettingsRoute
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.repository.AppDataRepository
import me.kavishdevar.librepods.repository.HeartRateRepository
import me.kavishdevar.librepods.repository.RecordingRepository
import me.kavishdevar.librepods.tools.ToolService


private fun createAppleViewModelFactory(
    device: AppleDevice,
    appDataRepository: AppDataRepository,
    recordingRepository: RecordingRepository,
    heartRateRepository: HeartRateRepository
): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        AppleViewModel(
            device = device,
            appDataRepository = appDataRepository,
            recordingRepository = recordingRepository,
            heartRateRepository = heartRateRepository
        )
    }
}

@Composable
fun RenderScreenContent(
    screen: Screen,
    backStack: NavBackStack<Screen>,
    backRequests: Channel<CompletableDeferred<Unit>>,
    devices: Map<MacAddress, Device<*, *, *>>,
    appDataRepository: AppDataRepository,
    recordingRepository: RecordingRepository,
    heartRateRepository: HeartRateRepository,
    showReleaseNotes: Boolean,
    updatesShown: () -> Unit,
    onboardingComplete: () -> Unit
) {
    val navigate: (Screen) -> Unit = { target -> if (target !in backStack) backStack.add(target) } // prevents multiple clicks while transitioning

    /** Null once the device is gone. */
    @Composable
    fun appleViewModel(screen: DeviceScreen): AppleViewModel? {
        val device = devices[screen.macAddress] as? AppleDevice ?: return null
        return viewModel(
            key = "${screen.macAddress.value}:${device.connectionNumber}",
            factory = createAppleViewModelFactory(device, appDataRepository, recordingRepository, heartRateRepository)
        )
    }

    @Composable
    fun DevicePage(screen: Screen.AppleScreen, navigateBack: (() -> Unit)?) {
        AppleSettingsRoute(
            viewModel = appleViewModel(screen) ?: return,
            navigateBack = navigateBack,
            navigateToFind = { navigate(Screen.Find(screen.macAddress)) },
            navigateToHeartRateScreen = { navigate(Screen.HeartRate(screen.macAddress)) },
            navigateToDebugScreen = { navigate(Screen.Debug(screen.macAddress)) }
        )
    }

    @Composable
    fun appSettingsViewModel(): AppSettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer { AppSettingsViewModel(appDataRepository = appDataRepository) }
        }
    )

    val navigateBack: (() -> Unit)? = if (backStack.size > 1) {
        {
            val completed = CompletableDeferred<Unit>()
            backRequests.trySend(completed)
        }
    } else null

    when (screen) {
        Screen.Onboarding -> {
            OnboardingScreen {
                onboardingComplete()
//                if (showReleaseNotes) navigate(Screen.ReleaseNotes) else
                navigate(Screen.DeviceList)
                backStack.remove(screen)
            }
        }

        // no list for a single device: everything about it is already there
        Screen.DeviceList -> devices.keys.singleOrNull()?.let { DevicePage(Screen.AppleScreen(it), null) } ?: run {
            DeviceListScreen(
                devices = devices,
                navigateToDevice = { macAddress ->
                    when (devices[macAddress]) {
                        is AppleDevice -> navigate(Screen.AppleScreen(macAddress))
                        else -> {}
                    }
                },
                navigateToHeartRateScreen = { macAddress ->
                    when (devices[macAddress]) {
                        is AppleDevice -> navigate(Screen.HeartRate(macAddress))
                        else -> {}
                    }
                }
            )
        }

        is Screen.AppleScreen -> {
            DevicePage(screen, navigateBack)
        }

        is Screen.Rename -> {
            val appleViewModel = appleViewModel(screen) ?: return
            RenameScreen(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
            )
        }

        Screen.AppSettings -> {
            AppSettingsScreen(
                viewModel = appSettingsViewModel(),
                navigateBack = null,
                devices = devices.values.filterIsInstance<AppleDevice>(),
                navigate = navigate,
                navigateToAppearance = { navigate(Screen.AppAppearance) },
                navigateToHelp = { navigate(Screen.Help) },
                navigateToExternalControl = { navigate(Screen.ExternalControl) },
                navigateToAdvanced = { navigate(Screen.AdvancedSettings) },
                navigateToOpenSourceLicenses = { navigate(Screen.OpenSourceLicenses) }
            )
        }

        Screen.Help -> HelpScreen(navigateBack = navigateBack)

        Screen.Music -> MusicHomeScreen()

        Screen.MusicSearch -> MusicSearchScreen(navigateBack = navigateBack)

        is Screen.MusicCollection -> MusicCollectionScreen(screen = screen, navigateBack = navigateBack)

        Screen.ExternalControl -> ExternalControlRoute(navigateBack = navigateBack)

        Screen.AdvancedSettings -> {
            AdvancedSettingsScreen(
                viewModel = appSettingsViewModel(),
                navigateBack = navigateBack,
                navigateToBleSettings = { navigate(Screen.BLESettings) }
            )
        }

        is Screen.HeadTracking -> {
            val appleViewModel = appleViewModel(screen) ?: return
            HeadTrackingScreen(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        is Screen.Sound -> {
            SoundSettingsScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToSurround = { navigate(Screen.SpatialView(screen.macAddress)) },
                navigateToEqualizer = { navigate(Screen.ParametricEqualizer(screen.macAddress)) },
                navigateToScenes = { navigate(Screen.Scenes(screen.macAddress)) },
                navigateToConversation = { navigate(Screen.Conversation(screen.macAddress)) },
                navigateToMoreOptions = { navigate(Screen.SoundMore(screen.macAddress)) }
            )
        }

        is Screen.Scenes -> {
            ScenesScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToScene = { navigate(Screen.SceneSettings(screen.macAddress, it)) }
            )
        }

        is Screen.SceneSettings -> {
            SceneScreen(
                viewModel = appleViewModel(screen) ?: return,
                kind = screen.kind,
                navigateBack = navigateBack
            )
        }

        is Screen.Conversation -> {
            ConversationScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack
            )
        }

        is Screen.SoundMore -> {
            SoundMoreScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToTransparency = { navigate(Screen.TransparencyCustomization(screen.macAddress)) }
            )
        }

        is Screen.Controls -> {
            val left = stringResource(R.string.left)
            val right = stringResource(R.string.right)

            ControlsSettingsScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToLeftLongPress = { navigate(Screen.LongPress(screen.macAddress, left)) },
                navigateToRightLongPress = { navigate(Screen.LongPress(screen.macAddress, right)) },
                navigateToHeadTracking = { navigate(Screen.HeadTracking(screen.macAddress)) },
                navigateToCameraControl = { navigate(Screen.CameraControl(screen.macAddress)) },
                navigateToMoreOptions = { navigate(Screen.ControlsMore(screen.macAddress)) }
            )
        }

        is Screen.ControlsMore -> {
            ControlsMoreScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToMicrophoneSettings = { navigate(Screen.MicrophoneSettings(screen.macAddress)) },
                navigateToGestureSpeed = { navigate(Screen.GestureSpeed(screen.macAddress)) }
            )
        }

        is Screen.GestureSpeed -> {
            GestureSpeedScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack
            )
        }

        is Screen.DeviceMore -> {
            DeviceMoreScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToRename = { navigate(Screen.Rename(screen.macAddress)) },
                navigateToConnection = { navigate(Screen.Connection(screen.macAddress)) },
                navigateToPopups = { navigate(Screen.Popups(screen.macAddress)) },
                navigateToAbout = { navigate(Screen.About(screen.macAddress)) }
            )
        }

        is Screen.Connection -> {
            ConnectionSettingsScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToProxConnectSettings = { navigate(Screen.ProxConnectSettings(screen.macAddress)) }
            )
        }

        is Screen.Popups -> {
            PopupSettingsRoute(
                viewModel = appleViewModel(screen) ?: return,
                appViewModel = appSettingsViewModel(),
                navigateBack = navigateBack,
                navigateToMoreOptions = { navigate(Screen.PopupsMore(screen.macAddress)) }
            )
        }

        is Screen.PopupsMore -> {
            PopupsMoreScreen(
                viewModel = appSettingsViewModel(),
                navigateBack = navigateBack
            )
        }

        is Screen.Find -> {
            FindScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack
            )
        }

        is Screen.Tools -> {
            val device = devices[screen.macAddress] as? AppleDevice ?: return
            val metadata by device.metadata.collectAsState()
            val capabilities = AirPodsSpecs.getSpec(metadata.model).baseCapabilities
            ToolsScreen(
                running = ToolService.current.collectAsState().value,
                hasHeadTracking = BaseCapability.HEAD_GESTURES in capabilities,
                hasHeartRate = BaseCapability.HRM in capabilities,
                // the software of the AirPods has to be recent enough
                hasRecorder = (metadata.version3.firstOrNull()?.digitToIntOrNull() ?: 0) >= 8,
                isConnected = device.connectionState.collectAsState().value == ConnectionState.CONNECTED,
                navigateToHeartRate = { navigate(Screen.HeartRate(screen.macAddress)) },
                navigateToRecorder = { navigate(Screen.Recording(screen.macAddress)) },
                navigateToFind = { navigate(Screen.Find(screen.macAddress)) },
                navigateToIntercom = { navigate(Screen.Intercom(screen.macAddress)) },
                navigateToHeadMouse = { navigate(Screen.HeadMouse(screen.macAddress)) },
                navigateToSoundGuide = { navigate(Screen.SoundGuide()) },
                navigateBack = navigateBack
            )
        }

        is Screen.Intercom -> {
            IntercomRoute(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack
            )
        }

        is Screen.HeadMouse -> {
            HeadMouseRoute(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack
            )
        }

        is Screen.SoundGuide -> {
            SoundGuideRoute(
                device = devices.values.filterIsInstance<AppleDevice>()
                    .find { it.connectionState.collectAsState().value == ConnectionState.CONNECTED },
                shared = screen.destination,
                navigateBack = navigateBack
            )
        }

        is Screen.About -> {
            AboutScreen(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack
            )
        }

        is Screen.TransparencyCustomization -> {
            val appleViewModel = appleViewModel(screen) ?: return
            TransparencySettingsScreen(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
            )
        }

        is Screen.HearingAid -> {
            val appleViewModel = appleViewModel(screen) ?: return

            HearingAidScreen(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
                navigateToHearingAidAdjustments = { navigate(Screen.HearingAidAdjustments(screen.macAddress)) },
                navigateToHearingTest = { navigate(Screen.UpdateHearingTest(screen.macAddress)) }
            )
        }

        is Screen.HearingAidAdjustments -> {
            val appleViewModel = appleViewModel(screen) ?: return
            HearingAidAdjustmentsScreen(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
            )
        }

        Screen.OpenSourceLicenses -> OpenSourceLicensesScreen(navigateBack)

        is Screen.UpdateHearingTest -> {
            val appleViewModel = appleViewModel(screen) ?: return
            UpdateHearingTestRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
            )
        }

        is Screen.HearingProtection -> {
            val appleViewModel = appleViewModel(screen) ?: return
            HearingProtectionScreen(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
                navigateToHearingAid = { navigate(Screen.HearingAid(screen.macAddress)) }
            )
        }

        is Screen.Equalizer -> {
            val appleViewModel = appleViewModel(screen) ?: return
            EqualizerRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        is Screen.ParametricEqualizer -> {
            val appleViewModel = appleViewModel(screen) ?: return
            ParametricEqRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
                navigateToAirPodsEq = { navigate(Screen.Equalizer(screen.macAddress)) }
            )
        }

        is Screen.SpatialSetup -> {
            val appleViewModel = appleViewModel(screen) ?: return
            SpatialSetupRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        is Screen.SpatialView -> {
            SpatialViewRoute(
                viewModel = appleViewModel(screen) ?: return,
                navigateBack = navigateBack,
                navigateToSetup = { navigate(Screen.SpatialSetup(screen.macAddress)) }
            )
        }

        is Screen.LongPress -> {
            val appleViewModel = appleViewModel(screen) ?: return
            LongPress(
                viewModel = appleViewModel,
                name = screen.bud,
                navigateBack = navigateBack
            )
        }

        is Screen.CameraControl -> {
            val appleViewModel = appleViewModel(screen) ?: return
            CameraControlRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        is Screen.MicrophoneSettings -> {
            val appleViewModel = appleViewModel(screen) ?: return
            MicrophoneSettingsRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        is Screen.ReleaseNotes -> {
            ReleaseNotesScreen(
                updates = updates,
                releaseNotesShown = {
                    if (showReleaseNotes) {
                        navigate(Screen.DeviceList)
                        backStack.remove(screen)
                        updatesShown()
                    } else {
                        backStack.removeAt(backStack.lastIndex)
                    }
                }
            )
        }

        is Screen.Recording -> {
            val appleViewModel = appleViewModel(screen) ?: return
            RecordingScreenRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        is Screen.Debug -> {
            val appleViewModel = appleViewModel(screen) ?: return
            DebugRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        is Screen.BLESettings -> {
            BLESettingsScreenRoute(
                viewModel = appSettingsViewModel(),
                navigateBack = navigateBack
            )
        }

        is Screen.HeartRate -> {
            val appleViewModel = appleViewModel(screen) ?: return
            HeartRateRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack
            )
        }

        Screen.AppAppearance -> {
            AppAppearanceScreen(
                viewModel = appSettingsViewModel(),
                navigateBack = navigateBack,
                navigateToColors = { navigate(Screen.AppColorSettings) },
                navigateToBarAndPlayer = { navigate(Screen.AppBarAndPlayer) },
                navigateToIntro = { navigate(Screen.Intro) }
            )
        }

        Screen.Intro -> IntroScreen(navigateBack = { navigateBack?.invoke() })

        Screen.AppBarAndPlayer -> {
            BarAndPlayerScreen(
                viewModel = appSettingsViewModel(),
                navigateBack = navigateBack
            )
        }

        Screen.AppColorSettings -> {
            AppColorSettingsRoute(
                viewModel = appSettingsViewModel(),
                navigateBack = navigateBack
            )
        }

        is Screen.ProxConnectSettings -> {
            val appleViewModel = appleViewModel(screen) ?: return
            ProxConnectSettingsRoute(
                viewModel = appleViewModel,
                navigateBack = navigateBack,
            )
        }
    }
}
