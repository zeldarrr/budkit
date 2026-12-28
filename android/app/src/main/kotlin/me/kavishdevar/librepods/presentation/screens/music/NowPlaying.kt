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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.media3.common.Player
import me.kavishdevar.librepods.data.app.CoverShape
import me.kavishdevar.librepods.data.app.PlayerBackground
import me.kavishdevar.librepods.data.app.ProgressStyle
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.design.rememberReducedMotion
import com.materialkolor.material3.rememberDynamicColorScheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.time.Duration.Companion.milliseconds

private enum class Panel { COVER, LYRICS, QUEUE }

/** The player that covers the screen, in the colors of the cover. */
@Composable
internal fun NowPlaying(sheet: PlayerSheet, onSurroundChanged: (Boolean) -> Unit, onSeeSound: (() -> Unit)?) {
    val music = LocalMusic.current
    val state = music.player.value ?: return
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val seed by produceState<Color?>(null, state.trackId) { value = state.trackId?.let { Covers.colorOf(context, it) } }
    val base = MaterialTheme.colorScheme
    val scheme = seed?.let { rememberDynamicColorScheme(seedColor = it, isDark = isDark, isAmoled = false) } ?: base

    MaterialTheme(colorScheme = scheme) {
        // follows the song without a jump
        val tint by animateColorAsState(scheme.primaryContainer, tween(600), label = "tint")
        val surface by animateColorAsState(scheme.surface, tween(600), label = "surface")
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        when (LocalLook.current.player.background) {
                            PlayerBackground.Gradient -> Brush.verticalGradient(listOf(tint, surface))
                            PlayerBackground.Vivid -> SolidColor(tint)
                            PlayerBackground.Plain -> SolidColor(surface)
                        }
                    )
                    .draggable(rememberDraggableState { sheet.drag(it) }, Orientation.Vertical, onDragStopped = { sheet.release(it) })
                    // nothing under it can be touched
                    .clickable(interactionSource = null, indication = null) {}
                    .safeDrawingPadding()
            ) { PlayerContent(state, sheet, onSurroundChanged, onSeeSound) }
        }
    }
}

@Composable
private fun PlayerContent(state: PlayerState, sheet: PlayerSheet, onSurroundChanged: (Boolean) -> Unit, onSeeSound: (() -> Unit)?) {
    val music = LocalMusic.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val library by music.library
    val data by music.data
    val track = library.byId[state.trackId]
    var panel by remember { mutableStateOf(Panel.COVER) }
    val isSurround by PlayerSound.isSurround.collectAsState()
    val timer by SleepTimer.state.collectAsState()
    var isTimerOpen by remember { mutableStateOf(false) }

    fun tick(type: HapticFeedbackType = HapticFeedbackType.ContextClick) = haptics.performHapticFeedback(type)

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { tick(); sheet.close() }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.offset(x = (-12).dp)) {
                Icon(MusicIcons.Down, stringResource(R.string.music_close_player))
            }
            Text(
                track?.album.orEmpty(), style = MaterialTheme.typography.labelLargeEmphasized, textAlign = TextAlign.Center, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            if (onSeeSound != null) IconButton(onClick = { tick(); onSeeSound() }, shapes = IconButtonDefaults.shapes()) {
                Icon(MusicIcons.Eye, stringResource(R.string.music_see_sound))
            }
            IconButton(onClick = { tick(); isTimerOpen = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(MusicIcons.Sleep, stringResource(R.string.music_sleep_timer), tint = if (timer != null) MaterialTheme.colorScheme.primary else LocalContentColor.current)
            }
            IconButton(
                onClick = { track?.let { tick(); music.showMenu(it) } }, enabled = track != null, shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.offset(x = 12.dp)
            ) { Icon(MusicIcons.More, stringResource(R.string.music_more)) }
        }

        AnimatedContent(
            panel, Modifier.weight(1f).fillMaxWidth(), label = "panel",
            transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith fadeOut() }
        ) { shown ->
            when (shown) {
                Panel.COVER -> CoverPanel(state)
                Panel.LYRICS -> LyricsPanel(state.trackId)
                Panel.QUEUE -> QueuePanel(state)
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(state.title, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1, modifier = Modifier.basicMarquee().semantics { heading() })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (track?.isSurround == true) SurroundBadge(track.channels)
                    Text(
                        if (state.hasFailed) stringResource(R.string.music_failed) else state.artist,
                        style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (state.hasFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (track != null) {
                val isFavorite = track.id in data.favorites
                IconToggleButton(checked = isFavorite, onCheckedChange = {
                    tick(if (it) HapticFeedbackType.Confirm else HapticFeedbackType.ToggleOff)
                    music.store.toggleFavorite(track.id)
                }) {
                    val scale by animateFloatAsState(if (isFavorite) 1.15f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "heart")
                    Icon(
                        if (isFavorite) MusicIcons.Heart else MusicIcons.HeartOutline,
                        stringResource(if (isFavorite) R.string.music_remove_favorite else R.string.music_add_favorite),
                        Modifier.graphicsLayer { scaleX = scale; scaleY = scale }, tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Progress(state)

        // the five of them don't fit when everything is enlarged
        val isNarrow = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } < 370.dp
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            val active = MaterialTheme.colorScheme.primary
            IconButton(onClick = { tick(HapticFeedbackType.SegmentTick); music.connection.toggleShuffle() }) {
                Icon(MusicIcons.Shuffle, stringResource(R.string.music_shuffle), tint = if (state.isShuffled) active else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalIconButton(onClick = { tick(); music.connection.previous() }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(if (isNarrow) 48.dp else 60.dp)) {
                Icon(MusicIcons.Previous, stringResource(R.string.previous_track), Modifier.size(28.dp))
            }
            // round when it plays, as if it relaxed when it doesn't
            val corner by animateDpAsState(if (state.isPlaying) 28.dp else if (isNarrow) 36.dp else 44.dp, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
            Box(
                Modifier
                    .size(width = if (isNarrow) 72.dp else 96.dp, height = if (isNarrow) 72.dp else 88.dp)
                    .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(role = Role.Button) {
                        tick(if (state.isPlaying) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
                        music.connection.toggle()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (state.isPlaying) MusicIcons.Pause else MusicIcons.Play, stringResource(if (state.isPlaying) R.string.pause else R.string.play),
                    Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimary
                )
            }
            FilledTonalIconButton(onClick = { tick(); music.connection.next() }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(if (isNarrow) 48.dp else 60.dp)) {
                Icon(MusicIcons.Next, stringResource(R.string.next_track), Modifier.size(28.dp))
            }
            IconButton(onClick = { tick(HapticFeedbackType.SegmentTick); music.connection.nextRepeatMode() }) {
                Icon(
                    if (state.repeatMode == Player.REPEAT_MODE_ONE) MusicIcons.RepeatOne else MusicIcons.Repeat, stringResource(R.string.music_repeat),
                    tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) active else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            ToggleButton(
                checked = isSurround, onCheckedChange = {
                    tick(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onSurroundChanged(it)
                },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(), modifier = Modifier.weight(1.2f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
            ) { PanelLabel(MusicIcons.Surround, stringResource(R.string.surround)) }
            ToggleButton(
                checked = panel == Panel.LYRICS, onCheckedChange = { tick(HapticFeedbackType.SegmentTick); panel = if (it) Panel.LYRICS else Panel.COVER },
                shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(), modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
            ) { PanelLabel(MusicIcons.Lyrics, stringResource(R.string.music_lyrics)) }
            ToggleButton(
                checked = panel == Panel.QUEUE, onCheckedChange = { tick(HapticFeedbackType.SegmentTick); panel = if (it) Panel.QUEUE else Panel.COVER },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(), modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp)
            ) { PanelLabel(MusicIcons.Queue, stringResource(R.string.music_queue)) }
        }
    }

    if (isTimerOpen) SleepTimerDialog(timer) { isTimerOpen = false }
}

@Composable
private fun PanelLabel(icon: ImageVector, text: String) {
    val style = MaterialTheme.typography.labelLargeEmphasized
    Icon(icon, null, Modifier.size(18.dp))
    Spacer(Modifier.width(4.dp))
    Text(
        text, maxLines = 1, softWrap = false, style = style,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
    )
}

@Composable
private fun CoverPanel(state: PlayerState) = Box(Modifier.fillMaxSize().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
    val scale by animateFloatAsState(if (state.isPlaying) 1f else 0.88f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "cover")
    val look = LocalLook.current.player.cover
    val angle = remember { Animatable(0f) }
    val turns = look == CoverShape.Disc && state.isPlaying && !rememberReducedMotion()
    LaunchedEffect(turns, look) {
        if (look != CoverShape.Disc) angle.snapTo(0f)
        // as slow as a record, from where it stopped
        while (turns) {
            angle.snapTo(angle.value % 360)
            angle.animateTo(angle.value + 360, tween(20_000, easing = LinearEasing))
        }
    }
    AnimatedContent(state.trackId, label = "track", transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(300)) }) { track ->
        Cover(
            track, Modifier.aspectRatio(1f).graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = angle.value
            }.clip(coverShape(look, 40.dp)), Covers.LARGE
        )
    }
}

@Composable
internal fun coverShape(shape: CoverShape, corner: Dp): Shape = when (shape) {
    CoverShape.Rounded -> RoundedCornerShape(corner)
    CoverShape.Disc -> CircleShape
    CoverShape.Cookie -> MaterialShapes.Cookie12Sided.toShape()
    CoverShape.Flower -> MaterialShapes.Clover8Leaf.toShape()
}

/** The position, only read as often as it can be seen to change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Progress(state: PlayerState) {
    val music = LocalMusic.current
    val haptics = LocalHapticFeedback.current
    var position by remember { mutableLongStateOf(music.connection.position) }
    var dragged by remember { mutableStateOf<Float?>(null) }
    val duration = state.duration.coerceAtLeast(1)

    PositionEffect(state) { position = it }
    // what was asked takes a moment to be true
    val shown = { dragged ?: (position.toFloat() / duration).coerceIn(0f, 1f) }

    val finish by rememberUpdatedState {
        dragged?.let {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            position = (it * duration).toLong()
            music.connection.seekTo(position)
        }
        dragged = null
    }
    val slider = remember { SliderState(shown()) }
    slider.value = shown()

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Slider(
            state = slider,
            onValueChange = { dragged = it },
            onValueChangeFinished = finish,
            thumb = { Box(Modifier.size(width = 6.dp, height = 32.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) },
            track = {
                when (LocalLook.current.player.progress) {
                    ProgressStyle.Wavy -> LinearWavyProgressIndicator(
                        progress = shown,
                        modifier = Modifier.fillMaxWidth(),
                        amplitude = { if (state.isPlaying && dragged == null) 1f else 0f },
                        trackColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                    ProgressStyle.Thick -> LinearProgressIndicator(
                        progress = shown, modifier = Modifier.fillMaxWidth().height(16.dp), trackColor = MaterialTheme.colorScheme.secondaryContainer, drawStopIndicator = {}
                    )
                    ProgressStyle.Thin -> LinearProgressIndicator(
                        progress = shown, modifier = Modifier.fillMaxWidth(), trackColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                }
            }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (time in longArrayOf((shown() * duration).toLong(), state.duration)) Text(
                DateUtils.formatElapsedTime(time / 1000), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Only while the page is on the screen and the music plays. */
@Composable
private fun PositionEffect(state: PlayerState, interval: Long = 250, onPosition: (Long) -> Unit) {
    val music = LocalMusic.current
    val current by rememberUpdatedState(onPosition)
    var isShown by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) {
        isShown = true
        onStopOrDispose { isShown = false }
    }
    LaunchedEffect(state, isShown) {
        current(music.connection.position)
        while (isActive && isShown && state.isPlaying) {
            delay(interval.milliseconds)
            current(music.connection.position)
        }
    }
}

@Composable
private fun LyricsPanel(trackId: Long?) {
    val music = LocalMusic.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val state = music.player.value ?: return
    val lyrics by produceState<List<LyricLine>?>(null, trackId) { value = trackId?.let { lyricsOf(context, PlayerConnection.uriOf(it)) } ?: emptyList() }
    val lines = lyrics ?: return
    if (lines.isEmpty()) return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(stringResource(R.string.music_no_lyrics), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }

    val isTimed = lines.first().at != null
    var current by remember(lines) { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()
    if (isTimed) {
        PositionEffect(state, interval = 100) { position -> current = lines.indexOfLast { it.at!! <= position + 150 } }
        LaunchedEffect(current) {
            if (current < 0 || listState.isScrollInProgress) return@LaunchedEffect
            listState.animateScrollToItem(current, -listState.layoutInfo.viewportSize.height / 3)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(vertical = 32.dp)) {
        itemsIndexed(lines) { index, line ->
            val isCurrent = !isTimed || index == current
            val alpha by animateFloatAsState(if (isCurrent) 1f else 0.4f, label = "line")
            Text(
                line.text.ifEmpty { "♪" },
                style = if (isTimed) MaterialTheme.typography.headlineSmallEmphasized else MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { this.alpha = alpha }
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = isTimed) {
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        music.connection.seekTo(line.at!!)
                    }
                    .padding(horizontal = 8.dp, vertical = if (isTimed) 10.dp else 2.dp)
            )
        }
    }
}

@Composable
private fun QueuePanel(state: PlayerState) {
    val music = LocalMusic.current
    val haptics = LocalHapticFeedback.current
    val library by music.library
    // without the files that were deleted since
    val queue = remember(state.queueVersion, state.isShuffled, state.index, library) {
        music.connection.queue().filter { it.index == state.index || it.value in library.byId }
    }
    val now = queue.indexOfFirst { it.index == state.index }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = now.coerceAtLeast(0))

    LazyColumn(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)), listState, contentPadding = PaddingValues(vertical = 8.dp)) {
        itemsIndexed(queue, key = { _, it -> "${it.index}/${it.value}" }) { index, item ->
            val track = library.byId[item.value]
            val isCurrent = index == now
            Row(
                Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .padding(bottom = 2.dp)
                    .clip(segment(index, queue.size))
                    .background(if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                        music.connection.jumpTo(item.index)
                    }
                    .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Cover(item.value, Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(track?.title ?: state.title, style = MaterialTheme.typography.bodyLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track?.artist.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!isCurrent) IconButton(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ToggleOff)
                    music.connection.removeFromQueue(item.index)
                }) { Icon(MusicIcons.Remove, stringResource(R.string.music_remove_from_queue), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun SleepTimerDialog(timer: SleepTimer.State?, onDismiss: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(MusicIcons.Sleep, null) },
        title = { Text(stringResource(R.string.music_sleep_timer)) },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                fun choose(action: () -> Unit) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    action()
                    onDismiss()
                }
                for (minutes in intArrayOf(15, 30, 45, 60, 90)) FilledTonalButton(onClick = { choose { SleepTimer.start(minutes) } }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.music_minutes, minutes))
                }
                FilledTonalButton(onClick = { choose { SleepTimer.startUntilEndOfTrack() } }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.music_end_of_song))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.cancel)) } },
        dismissButton = if (timer == null) null else ({
            TextButton(onClick = { SleepTimer.stop(); onDismiss() }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.music_stop_timer)) }
        })
    )
}
