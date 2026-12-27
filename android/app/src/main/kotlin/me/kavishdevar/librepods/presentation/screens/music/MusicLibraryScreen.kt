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

import me.kavishdevar.librepods.music.TrackOrder
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private enum class LibraryTab(val label: Int) {
    TRACKS(R.string.music_tracks), PLAYLISTS(R.string.music_playlists), ALBUMS(R.string.music_albums), ARTISTS(R.string.music_artists)
}

/** Everything there is to listen to. */
@Composable
internal fun MusicHomeScreen() {
    val music = LocalMusic.current
    val library by music.library
    val data by music.data
    val haptics = LocalHapticFeedback.current
    var tab by rememberSaveable { mutableStateOf(LibraryTab.TRACKS) }
    var isCreating by remember { mutableStateOf(false) }
    val order = data.order
    val tracks = remember(library, order) { order.sort(library.tracks) }

    MusicPage(stringResource(R.string.music)) { top, bottom ->
        if (library.tracks.isEmpty()) return@MusicPage EmptyMusic(library, Modifier.align(Alignment.Center))

        Column(Modifier.fillMaxSize().padding(top = top)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                LibraryTab.entries.forEachIndexed { index, entry ->
                    ToggleButton(
                        checked = entry == tab,
                        onCheckedChange = {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            tab = entry
                        },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            LibraryTab.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        // all four at once, whatever the size of the text
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton }
                    ) {
                        Text(
                            stringResource(entry.label), maxLines = 1, softWrap = false,
                            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize, stepSize = 0.5.sp)
                        )
                    }
                }
            }

            val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 16.dp)
            when (tab) {
                LibraryTab.TRACKS -> LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                    item(key = "play") {
                        PlayButtons(tracks)
                        OrderButton(order, Modifier.padding(vertical = 4.dp)) { chosen -> music.store.setOrder(chosen) }
                    }
                    itemsIndexed(tracks, key = { _, it -> it.id }, contentType = { _, _ -> "track" }) { index, track ->
                        TrackRow(track, index, tracks.size, onClick = { music.connection.play(tracks, index) })
                    }
                }

                LibraryTab.ALBUMS -> LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = padding) {
                    items(library.albums, key = { it.id }, contentType = { 0 }) { album ->
                        CoverCard(album.tracks.first().id, album.title, album.artist, {
                            music.navigate(Screen.MusicCollection(CollectionKind.ALBUM, "${album.id}"))
                        })
                    }
                }

                LibraryTab.ARTISTS -> LazyVerticalGrid(GridCells.Adaptive(110.dp), Modifier.fillMaxSize(), contentPadding = padding) {
                    items(library.artists, key = { it.name }, contentType = { 0 }) { artist ->
                        CoverCard(artist.tracks.first().id, artist.name, songs(artist.tracks.size), {
                            music.navigate(Screen.MusicCollection(CollectionKind.ARTIST, artist.name))
                        }, isRound = true)
                    }
                }

                LibraryTab.PLAYLISTS -> LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = padding) {
                    item(key = "favorites") {
                        CoverCard(null, stringResource(R.string.music_favorites), songs(data.favorites.size), {
                            music.navigate(Screen.MusicCollection(CollectionKind.FAVORITES))
                        }, icon = MusicIcons.Heart, container = MaterialTheme.colorScheme.primaryContainer)
                    }
                    item(key = "most_played") {
                        CoverCard(null, stringResource(R.string.music_most_played), songs(minOf(data.plays.size, 50)), {
                            music.navigate(Screen.MusicCollection(CollectionKind.MOST_PLAYED))
                        }, icon = MusicIcons.Repeat, container = MaterialTheme.colorScheme.secondaryContainer)
                    }
                    items(data.playlists, key = { it.id }) { playlist ->
                        CoverCard(playlist.tracks.firstOrNull(), playlist.name, songs(playlist.tracks.size), {
                            music.navigate(Screen.MusicCollection(CollectionKind.PLAYLIST, "${playlist.id}"))
                        })
                    }
                    item(key = "new") {
                        CoverCard(null, stringResource(R.string.music_new_playlist), "", { isCreating = true }, icon = MusicIcons.PlaylistAdd)
                    }
                }
            }
        }
    }
    if (isCreating) PlaylistNameDialog(onDismiss = { isCreating = false }) { music.store.createPlaylist(it) }
}

@Composable
private fun OrderButton(order: TrackOrder, modifier: Modifier = Modifier, onChosen: (TrackOrder) -> Unit) = Box(modifier) {
    var isOpen by remember { mutableStateOf(false) }
    TextButton(onClick = { isOpen = true }, shapes = ButtonDefaults.shapes()) {
        Icon(MusicIcons.Queue, null, Modifier.size(18.dp))
        Text(stringResource(R.string.music_sorted_by, stringResource(order.label)), Modifier.padding(start = 8.dp))
    }
    DropdownMenu(isOpen, onDismissRequest = { isOpen = false }) {
        TrackOrder.entries.forEach { entry ->
            DropdownMenuItem(
                text = { Text(stringResource(entry.label).replaceFirstChar(Char::titlecase), color = if (entry == order) MaterialTheme.colorScheme.primary else Color.Unspecified) },
                onClick = {
                    isOpen = false
                    onChosen(entry)
                }
            )
        }
    }
}

private val TrackOrder.label get() = when (this) {
    TrackOrder.TITLE -> R.string.music_order_title
    TrackOrder.ARTIST -> R.string.music_order_artist
    TrackOrder.RECENT -> R.string.music_order_recent
    TrackOrder.LONGEST -> R.string.music_order_longest
}

@Composable
internal fun PlaylistNameDialog(onDismiss: () -> Unit, initial: String = "", onConfirm: (String) -> Unit) {
    val name = rememberTextFieldState(initial)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial.isEmpty()) R.string.music_new_playlist else R.string.rename)) },
        text = { OutlinedTextField(name, Modifier.focusRequester(focus), shape = RoundedCornerShape(20.dp), lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine) },
        confirmButton = {
            TextButton(enabled = name.text.isNotBlank(), shapes = ButtonDefaults.shapes(), onClick = {
                onConfirm(name.text.toString())
                onDismiss()
            }) { Text(stringResource(R.string.done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
internal fun MusicSearchScreen(navigateBack: (() -> Unit)?) {
    val music = LocalMusic.current
    val query = rememberTextFieldState()
    val focus = remember { FocusRequester() }
    var results by remember { mutableStateOf(emptyList<Track>()) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        snapshotFlow { query.text.toString() to music.library.value }.collectLatest { (text, library) ->
            results = withContext(Dispatchers.Default) { library.search(text) }
        }
    }

    StyledScaffold(title = stringResource(R.string.search_app), navigateBack = navigateBack) { top, bottom ->
        Column(Modifier.fillMaxSize().padding(top = top).imePadding()) {
            TextField(
                state = query,
                placeholder = { Text(stringResource(R.string.music_search_hint)) },
                leadingIcon = { Icon(MusicIcons.Search, null) },
                lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus)
            )
            if (results.isEmpty() && query.text.isNotBlank()) Text(
                stringResource(R.string.music_no_results), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(32.dp)
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 16.dp)) {
                itemsIndexed(results, key = { _, it -> it.id }) { index, track ->
                    TrackRow(track, index, results.size, onClick = { music.connection.play(results, index) })
                }
            }
        }
    }
}

/** The songs of an album, an artist or a playlist. */
@Composable
internal fun MusicCollectionScreen(screen: Screen.MusicCollection, navigateBack: (() -> Unit)?) {
    val music = LocalMusic.current
    val library by music.library
    val data by music.data
    val playlist = if (screen.kind == CollectionKind.PLAYLIST) data.playlists.find { "${it.id}" == screen.id } else null
    val album = if (screen.kind == CollectionKind.ALBUM) library.albums.find { "${it.id}" == screen.id } else null

    val tracks = when (screen.kind) {
        CollectionKind.ALBUM -> album?.tracks.orEmpty()
        CollectionKind.ARTIST -> remember(library) { library.artists.find { it.name == screen.id }?.tracks.orEmpty() }
        CollectionKind.PLAYLIST -> remember(library, playlist) { playlist?.tracks.orEmpty().mapNotNull(library.byId::get) }
        CollectionKind.FAVORITES -> remember(library, data.favorites) { data.favorites.mapNotNull(library.byId::get) }
        // not while it's shown: the one that plays would move
        CollectionKind.MOST_PLAYED -> remember(library) { data.plays.entries.sortedByDescending { it.value.count }.take(50).mapNotNull { library.byId[it.key] } }
    }
    val title = when (screen.kind) {
        CollectionKind.ALBUM -> album?.title.orEmpty()
        CollectionKind.ARTIST -> screen.id
        CollectionKind.PLAYLIST -> playlist?.name.orEmpty()
        CollectionKind.FAVORITES -> stringResource(R.string.music_favorites)
        CollectionKind.MOST_PLAYED -> stringResource(R.string.music_most_played)
    }
    var isMenuOpen by remember { mutableStateOf(false) }
    var isRenaming by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val isHeaderVisible by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    StyledScaffold(
        title = if (isHeaderVisible) "" else title,
        navigateBack = navigateBack,
        actionButtons = if (playlist == null) emptyList() else listOf {
            Box {
                IconButton(onClick = { isMenuOpen = true }) { Icon(MusicIcons.More, stringResource(R.string.music_more)) }
                DropdownMenu(isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.rename)) }, onClick = {
                        isMenuOpen = false
                        isRenaming = true
                    })
                    DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = {
                        isMenuOpen = false
                        navigateBack?.invoke()
                        music.store.deletePlaylist(playlist.id)
                    })
                }
            }
        }
    ) { top, bottom ->
        LazyColumn(
            Modifier.fillMaxSize(), state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top, bottom = bottom + 16.dp)
        ) {
            item(key = "header") {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val shape = if (screen.kind == CollectionKind.ARTIST) MaterialShapes.Cookie12Sided.toShape() else RoundedCornerShape(36.dp)
                    Cover(tracks.firstOrNull()?.id, Modifier.size(200.dp).clip(shape), Covers.LARGE)
                    Text(
                        title, style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center, maxLines = 3,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp).semantics { heading() }
                    )
                    Text(
                        listOfNotNull(album?.artist, album?.year?.takeIf { it > 0 }?.toString(), songs(tracks.size)).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
                    )
                    if (tracks.isNotEmpty()) PlayButtons(tracks, Modifier.padding(top = 8.dp))
                    else if (screen.kind == CollectionKind.PLAYLIST || screen.kind == CollectionKind.FAVORITES) Text(
                        stringResource(R.string.music_empty_playlist), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }
            itemsIndexed(tracks, key = { index, it -> if (playlist != null) "$index/${it.id}" else it.id }) { index, track ->
                TrackRow(
                    track, index, tracks.size, onClick = { music.connection.play(tracks, index) },
                    number = if (album != null) track.number % 1000 else null
                )
            }
        }
    }
    if (isRenaming && playlist != null) PlaylistNameDialog(onDismiss = { isRenaming = false }, initial = playlist.name) { name ->
        music.store.updatePlaylist(playlist.id) { it.copy(name = name.trim()) }
    }
}

/** What can be done with a song. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackMenu(track: Track, onDismiss: () -> Unit, onNavigate: () -> Unit) {
    val music = LocalMusic.current
    val haptics = LocalHapticFeedback.current
    val data by music.data
    val library by music.library
    var isChoosingPlaylist by remember { mutableStateOf(false) }
    var isCreating by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(Modifier.padding(start = 4.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track.id, Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)))
                Column(Modifier.padding(start = 16.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            val actions: List<Triple<ImageVector, String, () -> Unit>> = if (isChoosingPlaylist) buildList {
                add(Triple(MusicIcons.PlaylistAdd, stringResource(R.string.music_new_playlist)) { isCreating = true })
                data.playlists.forEach { playlist ->
                    add(Triple(MusicIcons.Queue, playlist.name) {
                        music.store.updatePlaylist(playlist.id) { if (track.id in it.tracks) it else it.copy(tracks = it.tracks + track.id) }
                        onDismiss()
                    })
                }
            } else buildList {
                val isFavorite = track.id in data.favorites
                add(Triple(if (isFavorite) MusicIcons.Heart else MusicIcons.HeartOutline, stringResource(if (isFavorite) R.string.music_remove_favorite else R.string.music_add_favorite)) {
                    music.store.toggleFavorite(track.id)
                    onDismiss()
                })
                add(Triple(MusicIcons.PlayNext, stringResource(R.string.music_play_next)) { music.connection.playNext(track); onDismiss() })
                add(Triple(MusicIcons.Queue, stringResource(R.string.music_add_to_queue)) { music.connection.addToQueue(track); onDismiss() })
                add(Triple(MusicIcons.PlaylistAdd, stringResource(R.string.music_add_to_playlist)) { isChoosingPlaylist = true })
                val others = library.otherVersions(track)
                others.forEach { other ->
                    add(Triple(MusicIcons.Play, stringResource(R.string.music_other_version, other.fileName.substringBeforeLast('.'))) {
                        music.connection.play(listOf(other))
                        onDismiss()
                    })
                }
                if (track.album.isNotEmpty()) add(Triple(MusicIcons.Album, stringResource(R.string.music_go_to_album)) {
                    onDismiss()
                    onNavigate()
                    music.navigate(Screen.MusicCollection(CollectionKind.ALBUM, "${track.albumId}"))
                })
                artistsOf(track.artist).firstOrNull()?.let { artist ->
                    add(Triple(MusicIcons.Person, stringResource(R.string.music_go_to_artist)) {
                        onDismiss()
                        onNavigate()
                        music.navigate(Screen.MusicCollection(CollectionKind.ARTIST, artist))
                    })
                }
            }
            actions.forEachIndexed { index, (icon, label, onClick) ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(segment(index, actions.size))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onClick()
                        }
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                    Text(label, style = MaterialTheme.typography.bodyLargeEmphasized, modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }
    if (isCreating) PlaylistNameDialog(onDismiss = { isCreating = false }) {
        music.store.createPlaylist(it, listOf(track.id))
        onDismiss()
    }
}
