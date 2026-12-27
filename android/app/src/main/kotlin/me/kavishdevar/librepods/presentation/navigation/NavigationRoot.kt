package me.kavishdevar.librepods.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.navigation3.runtime.NavBackStack
import kotlinx.serialization.serializer
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device

@Composable
fun rememberScreenNavBackStack(vararg elements: Screen): NavBackStack<Screen> {
    return rememberSerializable(serializer = serializer()) {
        NavBackStack(*elements)
    }
}

@Composable
fun NavigationRoot(
    showReleaseNotes: Boolean = false,
    updatesShown: () -> Unit = {},
    showOnboarding: Boolean = false,
    onboardingComplete: () -> Unit = {},
    devicesState: State<Map<MacAddress, Device<*, *, *>>>,
    initialScreens: List<Screen> = emptyList(),
    isPlayerWanted: Boolean = false,
    onPlayerShown: () -> Unit = {}
) {
    val devices by devicesState

    val backStack = rememberScreenNavBackStack(
        *when {
            showOnboarding -> arrayOf(Screen.Onboarding)
//            showReleaseNotes -> Screen.ReleaseNotes // disabled until I figure out better way to present updates WITH NEW CONFIGS so users don't have to go to settings and find out what's new
            initialScreens.isNotEmpty() -> initialScreens.toTypedArray()
            else -> arrayOf(Screen.DeviceList)
        }
    )

    // also when what was open is restored, and Bluetooth isn't allowed anymore
    LaunchedEffect(showOnboarding) {
        if (!showOnboarding || Screen.Onboarding in backStack) return@LaunchedEffect
        backStack.add(Screen.Onboarding)
        backStack.removeAll { it != Screen.Onboarding }
    }

    val connectedDevice = devices.values.firstOrNull { it.connectionState.collectAsState().value == ConnectionState.CONNECTED }

    LaunchedEffect(connectedDevice) {
        // another app asked for a page, which must not be covered by this one
        if (initialScreens.isNotEmpty()) return@LaunchedEffect

        // the first page is already about it when there's only one
        if (connectedDevice != null && devices.size > 1 && !showReleaseNotes && Screen.Onboarding !in backStack) {
            val targetScreen = when (connectedDevice) {
                is AppleDevice -> Screen.AppleScreen(connectedDevice.macAddress)
            }

            if (targetScreen !in backStack) {
                // under the music and the settings, which must not be covered while they're looked at
                backStack.add(backStack.indexOfFirst { it.isSection }.takeIf { it >= 0 } ?: backStack.size, targetScreen)
            }
        }
    }

    // opened by another app before it was known how many there are
    LaunchedEffect(devices.size) {
        if (devices.size == 1 && Screen.DeviceList in backStack) backStack.removeAll { it is Screen.AppleScreen }
    }

    AppNavGraph(
        backStack = backStack,
        devicesState = devicesState,
        showReleaseNotes = showReleaseNotes,
        updatesShown = updatesShown,
        onboardingComplete = onboardingComplete,
        isPlayerWanted = isPlayerWanted,
        onPlayerShown = onPlayerShown
    )
}
