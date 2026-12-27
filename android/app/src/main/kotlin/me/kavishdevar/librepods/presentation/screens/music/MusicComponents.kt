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

import androidx.compose.material3.contentColorFor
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

/** What all the pages about music share. */
@Stable
internal class Music(
    val connection: PlayerConnection,
    val library: State<Library>,
    val data: State<MusicData>,
    val store: MusicStore,
    val player: State<PlayerState?>,
    val navigate: (Screen) -> Unit,
    val showMenu: (Track) -> Unit
)

internal val LocalMusic = staticCompositionLocalOf<Music> { error("only inside of MusicHost") }

/** The corners of an item in a group: round on the outside of the group, small between the items. */
internal fun segment(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 28.dp else 6.dp
    val bottom = if (index == count - 1) 28.dp else 6.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TrackRow(
    track: Track,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The number in the album, instead of the cover. */
    number: Int? = null
) {
    val music = LocalMusic.current
    val haptics = LocalHapticFeedback.current
    val isCurrent by remember(track.id) { derivedStateOf { music.player.value?.trackId == track.id } }
    val container by animateColorAsState(
        if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "track"
    )
    val content = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
            .clip(segment(index, count))
            .background(container)
            .combinedClickable(
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    music.showMenu(track)
                },
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                }
            )
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (number == null) Cover(track.id, Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)))
        else Text(
            text = if (number > 0) "$number" else "",
            style = MaterialTheme.typography.titleMedium,
            color = content.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.width(36.dp)
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.title, style = MaterialTheme.typography.bodyLargeEmphasized, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = listOf(track.artist, DateUtils.formatElapsedTime(track.duration / 1000)).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = content.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val isFavorite by remember(track.id) { derivedStateOf { track.id in music.data.value.favorites } }
        IconToggleButton(
            checked = isFavorite,
            onCheckedChange = {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                music.store.toggleFavorite(track.id)
            },
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                if (isFavorite) MusicIcons.Heart else MusicIcons.HeartOutline,
                stringResource(if (isFavorite) R.string.music_remove_favorite else R.string.music_add_favorite),
                tint = if (isFavorite) MaterialTheme.colorScheme.primary else content.copy(alpha = 0.7f)
            )
        }
        IconButton(onClick = { music.showMenu(track) }, modifier = Modifier.size(44.dp)) {
            Icon(MusicIcons.More, stringResource(R.string.music_more), tint = content.copy(alpha = 0.7f))
        }
    }
}

@Composable
internal fun SurroundBadge(channels: Int) = Text(
    text = if (channels >= 8) "7.1" else if (channels >= 6) "5.1" else "$channels.0",
    style = MaterialTheme.typography.labelSmallEmphasized,
    color = MaterialTheme.colorScheme.onTertiaryContainer,
    modifier = Modifier
        .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
        .padding(horizontal = 6.dp, vertical = 1.dp)
)

/** Plays everything, in order or not. */
@Composable
internal fun PlayButtons(tracks: List<Track>, modifier: Modifier = Modifier) {
    val music = LocalMusic.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExpressiveButton(
            text = stringResource(R.string.play), icon = MusicIcons.Play, modifier = Modifier.weight(1f), enabled = tracks.isNotEmpty(),
            onClick = { music.connection.play(tracks) }
        )
        ExpressiveButton(
            text = stringResource(R.string.music_shuffle), icon = MusicIcons.Shuffle, modifier = Modifier.weight(1f), enabled = tracks.isNotEmpty(),
            onClick = { music.connection.play(tracks, isShuffled = true) },
            colors = ButtonDefaults.filledTonalButtonColors()
        )
    }
}

/** A cover with a name under it, for grids and rows. */
@Composable
internal fun CoverCard(track: Long?, title: String, subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier, isRound: Boolean = false, icon: ImageVector? = null,
    container: Color = MaterialTheme.colorScheme.tertiaryContainer
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .clickable {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            }
            .padding(6.dp),
        horizontalAlignment = if (isRound) Alignment.CenterHorizontally else Alignment.Start
    ) {
        val shape = if (isRound) CircleShape else RoundedCornerShape(24.dp)
        if (icon != null) Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(container),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.fillMaxSize(0.4f), tint = contentColorFor(container)) }
        else Cover(track, Modifier.fillMaxWidth().aspectRatio(1f).clip(shape))
        Text(
            title, style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp)
        )
        Text(
            subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 4.dp)
        )
    }
}

@Composable
internal fun songs(count: Int) = pluralStringResource(R.plurals.music_songs, count, count)

/** When there's nothing to show, and why. */
@Composable
internal fun EmptyMusic(library: Library, modifier: Modifier = Modifier) {
    val music = LocalMusic.current
    val context = LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { isGranted ->
        val application = context.applicationContext as me.kavishdevar.librepods.LibrePodsApplication
        application.musicLibrary.onPermissionChanged()
        // Android doesn't ask again after two refusals
        if (!isGranted) context.startActivity(
            android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
        )
    }
    if (library.isLoading) return
    Column(
        modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        me.kavishdevar.librepods.presentation.design.MorphingShape(
            MaterialShapes.Cookie9Sided, MaterialTheme.colorScheme.primaryContainer, Modifier.size(120.dp)
        ) { Icon(MusicIcons.Note, null, Modifier.size(52.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        Text(
            stringResource(if (library.isAllowed) R.string.music_empty else R.string.music_permission),
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center
        )
        if (!library.isAllowed) ExpressiveButton(
            text = stringResource(R.string.allow), onClick = { launcher.launch(android.Manifest.permission.READ_MEDIA_AUDIO) }
        )
    }
}

/** With the button to search at the top. */
@Composable
internal fun MusicPage(title: String, content: @Composable BoxScope.(top: Dp, bottom: Dp) -> Unit) {
    val music = LocalMusic.current
    StyledScaffold(
        title = title,
        navigateBack = null,
        actionButtons = listOf {
            IconButton(onClick = { music.navigate(Screen.MusicSearch) }, shapes = IconButtonDefaults.shapes()) {
                Icon(MusicIcons.Search, stringResource(R.string.search_app))
            }
        },
        content = content
    )
}
