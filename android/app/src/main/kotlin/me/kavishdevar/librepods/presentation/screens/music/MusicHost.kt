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

package me.kavishdevar.librepods.presentation.screens.music

import android.text.format.DateUtils
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.music.*
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.navigation.CollectionKind
import me.kavishdevar.librepods.presentation.navigation.Screen
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import me.kavishdevar.librepods.data.app.BarStyle
import me.kavishdevar.librepods.presentation.components.Section
import me.kavishdevar.librepods.presentation.components.SectionBar
import me.kavishdevar.librepods.presentation.components.height
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.navigation.hasBar
import me.kavishdevar.librepods.presentation.navigation.isMusic
import me.kavishdevar.librepods.presentation.navigation.isSection
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

/** How far the player is open: 0 is the small one, 1 covers the screen. */
@Stable
internal class PlayerSheet(private val scope: CoroutineScope, private val spec: AnimationSpec<Float>) {
    val progress = Animatable(0f)
    var height by mutableIntStateOf(1)
    val isVisible by derivedStateOf { progress.value > 0f }

    /** Where it's going, which matters more than where it is. */
    var isOpen by mutableStateOf(false)
        private set

    fun open() = settle(true, 0f)
    fun close() = settle(false, 0f)

    fun drag(pixels: Float) {
        // right away: later, it would stop the animation that follows the gesture
        scope.launch(start = CoroutineStart.UNDISPATCHED) { progress.snapTo((progress.value - pixels / height).coerceIn(0f, 1f)) }
    }

    /** @param velocity in pixels per second, down */
    fun release(velocity: Float) = settle(if (velocity < -800) true else if (velocity > 800) false else progress.value > 0.5f, velocity)

    private fun settle(open: Boolean, velocity: Float) {
        isOpen = open
        scope.launch { progress.animateTo(if (open) 1f else 0f, spec, -velocity / height) }
    }
}

/** How much of the bottom of a page they cover. */
internal val LocalMusicBar = compositionLocalOf<(Screen) -> Dp> { { 0.dp } }

private val MINI_PLAYER_SPACE = 72.dp

/** The bar at the bottom and the player, around the pages of the app. */
@Composable
fun MusicHost(
    backStack: MutableList<Screen>,
    devices: Map<*, Device<*, *, *>>,
    isPlayerWanted: Boolean,
    onPlayerShown: () -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val application = remember(context) { context.applicationContext as LibrePodsApplication }
    val scope = rememberCoroutineScope()
    val connection = remember { PlayerConnection(application, scope, application.musicStore, application.musicLibrary.library) }
    LifecycleStartEffect(connection) {
        connection.start()
        onStopOrDispose { connection.stop() }
    }

    val library = application.musicLibrary.library.collectAsState()
    val data = application.musicStore.data.collectAsState()
    val player = connection.state.collectAsState()
    var menu by remember { mutableStateOf<Track?>(null) }
    val music = remember(connection, backStack) {
        Music(connection, library, data, application.musicStore, player, navigate = { if (it != backStack.lastOrNull()) backStack.add(it) }, showMenu = { menu = it })
    }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val sheet = remember(scope) { PlayerSheet(scope, spec) }

    LaunchedEffect(isPlayerWanted, player.value != null) {
        if (!isPlayerWanted || player.value == null) return@LaunchedEffect
        sheet.open()
        onPlayerShown()
    }

    // the head that is shown is the one of the AirPods that are worn
    val apple = devices.values.filterIsInstance<AppleDevice>()
    val seen = apple.firstOrNull { device -> key(device.macAddress) { device.connectionState.collectAsState().value == ConnectionState.CONNECTED } } ?: apple.firstOrNull()

    val look = LocalLook.current.bar
    val top = backStack.lastOrNull()
    val hasTrack = player.value != null
    val hasBar = top?.hasBar == true
    val hasPlayer = top != null && (top.hasBar || top.isMusic) && hasTrack
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // away while going down a page, back as soon as the finger goes up
    var isAway by remember { mutableStateOf(false) }
    LaunchedEffect(top) { isAway = false }
    val scroll = remember(look.hidesOnScroll) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y < -8) isAway = look.hidesOnScroll else if (consumed.y > 8 || available.y > 0) isAway = false
                return Offset.Zero
            }
        }
    }
    val space = remember(look, hasTrack) {
        { screen: Screen ->
            (if (screen.hasBar) look.height() else 0.dp) + (if (hasTrack && (screen.hasBar || screen.isMusic)) MINI_PLAYER_SPACE else 0.dp)
        }
    }

    CompositionLocalProvider(LocalMusic provides music, LocalMusicBar provides space) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).onSizeChanged { sheet.height = it.height.coerceAtLeast(1) }) {
            Box(Modifier.fillMaxSize().nestedScroll(scroll)) { content() }

            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                val enter = slideInVertically { it } + fadeIn()
                val exit = slideOutVertically { it } + fadeOut()
                AnimatedVisibility(hasPlayer, enter = enter, exit = exit) {
                    val isAlone = !hasBar || isAway
                    val bottom by animateDpAsState(if (isAlone) inset + 8.dp else if (look.style == BarStyle.Segments) 3.dp else 8.dp, label = "bottom")
                    MiniPlayer(sheet, isJoined = look.style == BarStyle.Segments && !isAlone, Modifier.padding(bottom = bottom.coerceAtLeast(0.dp)))
                }
                AnimatedVisibility(hasBar && !isAway, enter = enter + expandVertically(), exit = exit + shrinkVertically()) {
                    SectionBar(
                        look,
                        listOf(
                            Section(stringResource(R.string.section_airpods), MaterialIcons.Headphones),
                            Section(stringResource(R.string.music), MusicIcons.Note),
                            Section(stringResource(R.string.settings), MaterialIcons.Settings)
                        ),
                        selected = if (top is Screen.Music) 1 else if (top is Screen.AppSettings) 2 else 0,
                        onSelected = { index ->
                            // the others go on top of the AirPods, so that going back leads to them
                            backStack.removeAll { it.isSection }
                            if (index > 0) backStack.add(if (index == 1) Screen.Music else Screen.AppSettings)
                        },
                        bottomInset = inset
                    )
                }
            }

            if (sheet.isVisible) {
                PredictiveBackHandler { events ->
                    try {
                        events.collect { sheet.progress.snapTo(1 - it.progress * 0.15f) }
                        sheet.close()
                    } catch (e: CancellationException) {
                        sheet.open()
                        throw e
                    }
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .offset { IntOffset(0, ((1 - sheet.progress.value) * sheet.height).roundToInt()) }
                        .graphicsLayer {
                            clip = sheet.progress.value < 1f
                            shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)
                        }
                ) {
                    NowPlaying(sheet, onSurroundChanged = { isOn ->
                        PlayerSound.isSurround.value = isOn
                        // the same switch as for the rest of the phone
                        devices.values.filterIsInstance<AppleDevice>().forEach { device -> device.updateSettings { it.copy(mediaSpatializerEnabled = isOn) } }
                    }, onSeeSound = seen?.let { device ->
                        {
                            sheet.close()
                            music.navigate(Screen.SpatialView(device.macAddress))
                        }
                    })
                }
            }
            menu?.let { TrackMenu(it, onDismiss = { menu = null }, onNavigate = { sheet.close() }) }
        }
    }
}

@Composable
private fun MiniPlayer(sheet: PlayerSheet, isJoined: Boolean, modifier: Modifier) {
    val music = LocalMusic.current
    val haptics = LocalHapticFeedback.current
    val state = music.player.value ?: return
    val lower by animateDpAsState(if (isJoined) 10.dp else 32.dp, label = "lower")
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp, bottomStart = lower.coerceAtLeast(0.dp), bottomEnd = lower.coerceAtLeast(0.dp))

    // up opens the player, any other way throws it away
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val away = remember { Animatable(0f) }
    val down = remember { Animatable(0f) }
    var width by remember { mutableIntStateOf(1) }
    fun close() {
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
        music.connection.close()
        // never left halfway, if something else plays at the same time
        scope.launch {
            delay(600.milliseconds)
            away.snapTo(0f)
            down.snapTo(0f)
        }
    }
    Row(
        modifier
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .graphicsLayer {
                translationX = away.value
                translationY = down.value
                alpha = 1 - (abs(away.value) / width + down.value / (2 * size.height)).coerceIn(0f, 0.9f)
            }
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .height(64.dp)
            .shadow(6.dp, shape)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .draggable(
                rememberDraggableState { scope.launch(start = CoroutineStart.UNDISPATCHED) { away.snapTo(away.value + it) } }, Orientation.Horizontal,
                onDragStopped = { velocity ->
                    if (abs(away.value) > width / 3 || abs(velocity) > 2500) {
                        away.animateTo(if (away.value + velocity / 10 > 0) width.toFloat() else -width.toFloat())
                        close()
                    } else away.animateTo(0f)
                }
            )
            .draggable(
                rememberDraggableState { delta ->
                    if (down.value > 0 || (delta > 0 && !sheet.isVisible)) scope.launch(start = CoroutineStart.UNDISPATCHED) { down.snapTo((down.value + delta).coerceAtLeast(0f)) }
                    else sheet.drag(delta)
                },
                Orientation.Vertical,
                onDragStopped = { velocity ->
                    if (down.value <= 0) sheet.release(velocity)
                    else if (velocity > 800 || (down.value > with(density) { 32.dp.toPx() } && velocity > -800)) {
                        down.animateTo(with(density) { 160.dp.toPx() })
                        close()
                    } else down.animateTo(0f)
                }
            )
            .semantics { dismiss { close(); true } }
            .clickable(onClickLabel = stringResource(R.string.music_open_player)) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                sheet.open()
            }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(state.trackId, Modifier.size(48.dp).clip(coverShape(LocalLook.current.player.cover, 18.dp)))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                state.title, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1, modifier = Modifier.basicMarquee()
            )
            if (state.artist.isNotEmpty()) Text(
                state.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        FilledIconButton(
            onClick = {
                haptics.performHapticFeedback(if (state.isPlaying) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                music.connection.toggle()
            },
            shapes = IconButtonDefaults.shapes()
        ) { Icon(if (state.isPlaying) MusicIcons.Pause else MusicIcons.Play, stringResource(if (state.isPlaying) R.string.pause else R.string.play)) }
        // nobody skips a song that is paused, but that's when this is in the way
        if (state.isPlaying) IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                music.connection.next()
            },
            shapes = IconButtonDefaults.shapes()
        ) { Icon(MusicIcons.Next, stringResource(R.string.next_track), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        else IconButton(onClick = { close() }, shapes = IconButtonDefaults.shapes()) {
            Icon(MusicIcons.Remove, stringResource(R.string.music_close_player), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}
