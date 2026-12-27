package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import me.kavishdevar.librepods.core.data.audio.MicrophoneState
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.presentation.viewmodel.AppleUiState

/**
 * Collects only what [transform] keeps. The state of a device changes with every packet that it sends, this
 * recomposes only when what's displayed changes. [transform] can't capture anything that changes, except [key].
 */
@Composable
internal fun <T, R> StateFlow<T>.collectMappedAsState(key: Any? = null, transform: (T) -> R): State<R> {
    val initial = remember(this, key) { transform(value) }
    val flow = remember(this, key) { map { transform(it) }.distinctUntilChanged() }
    return flow.collectAsState(initial)
}

/** The timestamps change with every report, even if nothing that's displayed does. */
internal fun Set<Battery>.withoutTimestamps(): Set<Battery> = mapTo(mutableSetOf()) { it.copy(timestamp = 0L) }

private val NoMicrophone = MicrophoneState()

/** Without what changes with every packet, every heartbeat or every frame of the microphone. */
internal fun AppleUiState.withoutLiveData(): AppleUiState = copy(
    state = state.copy(
        battery = state.battery.withoutTimestamps(),
        microphoneState = NoMicrophone,
        currentHeartRate = null,
        aacpPackets = emptyList()
    )
)
