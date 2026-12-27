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

package me.kavishdevar.librepods.presentation.screens.apple

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.presentation.components.apple.BlobShapes
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.MorphingBlob
import me.kavishdevar.librepods.presentation.components.apple.PageButton
import me.kavishdevar.librepods.presentation.components.apple.PageText
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.tools.Intercom
import me.kavishdevar.librepods.tools.ToolService

@Composable
fun IntercomRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val context = LocalContext.current
    val tool by Intercom.current.collectAsState(null)
    val state = tool?.state?.collectAsState()?.value
    val level = tool?.level?.collectAsState()
    // chosen before it starts, then it's the one of the tool, which the stems change too
    var chosen by rememberSaveable { mutableStateOf(Intercom.Direction.LISTEN) }
    val current = tool?.direction?.collectAsState()?.value
    LaunchedEffect(current) { if (current != null) chosen = current }
    val boost by viewModel.uiState.collectMappedAsState { it.settings.intercomBoost }
    val connectionState by viewModel.connectionState.collectAsState()

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) viewModel.startIntercom(context, chosen)
    }

    IntercomScreen(
        state = state,
        direction = current ?: chosen,
        onDirectionChanged = {
            chosen = it
            tool?.setDirection(it)
        },
        level = { level?.value ?: 0f },
        isConnected = connectionState == ConnectionState.CONNECTED,
        boost = boost,
        onBoostChanged = { value -> viewModel.updateSettings { it.copy(intercomBoost = value) } },
        start = {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                viewModel.startIntercom(context, chosen)
            } else permission.launch(Manifest.permission.RECORD_AUDIO)
        },
        stop = { ToolService.stop(context) },
        navigateBack = navigateBack
    )
}

/** @param state null when it isn't running */
@Composable
fun IntercomScreen(
    state: Intercom.State?,
    direction: Intercom.Direction,
    onDirectionChanged: (Intercom.Direction) -> Unit,
    level: () -> Float,
    isConnected: Boolean,
    boost: Float,
    onBoostChanged: (Float) -> Unit,
    start: () -> Unit,
    stop: () -> Unit,
    navigateBack: (() -> Unit)?
) {
    val isTalking = direction == Intercom.Direction.TALK
    val isRunning = state != null && state != Intercom.State.NO_HEADPHONES && state != Intercom.State.NO_MICROPHONE

    SettingsPage(
        title = stringResource(R.string.intercom),
        navigateBack = navigateBack
    ) {
        Listener(isActive = isRunning, isTalking = isTalking, level = level)

        PageText(
            title = stringResource(
                when (state) {
                    null -> if (isTalking) R.string.intercom_talk_title else R.string.intercom_listen_title
                    Intercom.State.ACTIVE -> if (isTalking) R.string.intercom_talking else R.string.intercom_listening
                    Intercom.State.NO_HEADPHONES -> R.string.intercom_no_headphones
                    Intercom.State.NO_MICROPHONE -> R.string.intercom_no_microphone
                    Intercom.State.NOT_WORN -> R.string.intercom_not_worn
                    Intercom.State.TOO_CLOSE -> R.string.intercom_too_close
                }
            ),
            text = stringResource(
                when {
                    state == Intercom.State.TOO_CLOSE -> R.string.intercom_too_close_description
                    isRunning -> R.string.intercom_running_description
                    isTalking -> R.string.intercom_talk_description
                    else -> R.string.intercom_listen_description
                }
            )
        )

        if (isRunning) PageButton(stringResource(R.string.tool_stop), stop)
        else PageButton(stringResource(R.string.intercom_start), start, enabled = isConnected)
        if (!isConnected && !isRunning) PageText(text = stringResource(R.string.tool_not_connected))

        StyledChoiceGroup(
            title = stringResource(R.string.intercom_direction),
            choices = listOf(
                StyledChoice(Intercom.Direction.LISTEN, stringResource(R.string.intercom_listen)),
                StyledChoice(Intercom.Direction.TALK, stringResource(R.string.intercom_talk))
            ),
            selected = direction,
            onSelected = onDirectionChanged
        )

        if (isTalking) return@SettingsPage
        StyledChoiceGroup(
            title = stringResource(R.string.intercom_boost),
            description = stringResource(R.string.intercom_boost_description),
            choices = listOf(
                StyledChoice(20f, stringResource(R.string.intercom_near)),
                StyledChoice(32f, stringResource(R.string.intercom_room)),
                StyledChoice(42f, stringResource(R.string.intercom_far))
            ),
            selected = boost,
            onSelected = onBoostChanged
        )
    }
}

/** Grows with what the phone hears. */
@Composable
private fun Listener(isActive: Boolean, isTalking: Boolean, level: () -> Float) {
    val colors = MaterialTheme.colorScheme
    val compact = isCompact()
    val currentLevel by rememberUpdatedState(level)
    val size = animateFloatAsState(
        if (isActive) 0.82f + 0.35f * currentLevel().coerceIn(0f, 1f) else 0.82f,
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "level"
    )

    Box(modifier = Modifier.fillMaxWidth().padding(vertical = if (compact) 0.dp else 8.dp), contentAlignment = Alignment.Center) {
        MorphingBlob(
            shapes = BlobShapes.Accent,
            color = if (isActive) colors.primaryContainer else colors.tertiaryContainer,
            modifier = Modifier.size(if (compact) 100.dp else 168.dp).graphicsLayer {
                scaleX = size.value
                scaleY = size.value
            }
        )
        Icon(
            imageVector = if (isTalking) ExpressiveIcons.Mic else ExpressiveIcons.Hearing,
            contentDescription = null,
            modifier = Modifier.size(if (compact) 40.dp else 64.dp),
            tint = if (isActive) colors.onPrimaryContainer else colors.onTertiaryContainer
        )
    }
}
