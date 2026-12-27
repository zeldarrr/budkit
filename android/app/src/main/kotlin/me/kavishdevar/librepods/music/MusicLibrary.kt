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

package me.kavishdevar.librepods.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.text.Normalizer
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "MusicLibrary"

@Immutable
data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val duration: Long,
    /** The disc is in the thousands. */
    val number: Int,
    val year: Int,
    val addedAt: Long,
    /** More than two: each speaker has its own. */
    val channels: Int = 2,
    val fileName: String = ""
) {
    val uri: Uri get() = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, id)
    val isSurround get() = channels > 2
}

@Immutable
data class Album(val id: Long, val title: String, val artist: String, val tracks: List<Track>) {
    val year get() = tracks.maxOf { it.year }
    val addedAt = tracks.maxOf { it.addedAt }
}

@Immutable
data class Artist(val name: String, val tracks: List<Track>)

/** How the list of all the songs is sorted. */
enum class TrackOrder {
    TITLE, ARTIST, RECENT, LONGEST;

    /** @param tracks by title, which is also the order of those that are equal */
    fun sort(tracks: List<Track>): List<Track> = when (this) {
        TITLE -> tracks
        ARTIST -> tracks.sortedWith(compareBy(TitleOrder) { it.artist })
        RECENT -> tracks.sortedByDescending { it.addedAt }
        LONGEST -> tracks.sortedByDescending { it.duration }
    }
}

/** The music on the phone. Null lists don't exist here: [isLoading] tells whether there may be more later. */
@Immutable
data class Library(val files: List<Track> = emptyList(), val isAllowed: Boolean = true, val isLoading: Boolean = true) {
    /** Also those that are only another version of a song. */
    val byId: Map<Long, Track> by lazy { files.associateBy { it.id } }

    /** The same song, also converted to 5.1 for example. The one with the most channels comes first. */
    private val songs: List<List<Track>> = files.groupBy { listOf(simplify(it.title), simplify(it.artist), simplify(it.album)) }.values.flatMap { same ->
        if (same.size == 1) return@flatMap listOf(same)
        // a live one isn't as long
        val groups = mutableListOf<MutableList<Track>>()
        for (track in same.sortedBy { it.duration }) {
            val last = groups.lastOrNull()
            if (last != null && track.duration - last.last().duration < 2_000) last += track else groups += mutableListOf(track)
        }
        groups.map { group -> group.sortedWith(compareBy({ -it.channels }, { it.addedAt }, { it.id })) }
    }

    /** Each song once. */
    val tracks: List<Track> = songs.map { it.first() }.sortedWith(compareBy(TitleOrder) { it.title })

    private val versions: Map<Long, List<Track>> by lazy { songs.filter { it.size > 1 }.flatMap { song -> song.map { it.id to song } }.toMap() }

    fun otherVersions(track: Track): List<Track> = versions[track.id].orEmpty().filter { it.id != track.id }

    val albums: List<Album> by lazy {
        tracks.groupBy { it.albumId }.map { (id, tracks) ->
            val artists = tracks.map { it.artist }.distinct()
            // the one that all songs share, without who is only featured on some
            val artist = artists.singleOrNull()
                ?: tracks.flatMap { artistsOf(it.artist) }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
            Album(id, tracks.first().album, artist, tracks.sortedWith(compareBy({ it.number }, { it.title })))
        }.sortedWith(compareBy(TitleOrder) { it.title })
    }

    val artists: List<Artist> by lazy {
        tracks.flatMap { track -> artistsOf(track.artist).map { it to track } }
            .groupBy({ it.first }, { it.second })
            .map { (name, tracks) -> Artist(name, tracks) }
            .sortedWith(compareBy(TitleOrder) { it.name })
    }

    fun search(query: String): List<Track> {
        val words = simplify(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return tracks.mapNotNull { track ->
            val title = simplify(track.title)
            val all = "$title ${simplify(track.artist)} ${simplify(track.album)}"
            if (!words.all { it in all }) return@mapNotNull null
            // what starts with it is most likely what is looked for
            track to if (title.startsWith(words[0])) 0 else if (words.all { it in title }) 1 else 2
        }.sortedBy { it.second }.map { it.first }
    }
}

/** Reads what Android knows about the music on the phone, again whenever it changes, but only while someone looks. */
class MusicLibrary(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permissionChanges = MutableStateFlow(0)
    private val channelCounts = HashMap<Pair<Long, Long>, Int>()

    @OptIn(FlowPreview::class)
    val library: StateFlow<Library> = combine(mediaChanges().debounce { if (it) 1.seconds else 0.milliseconds }, permissionChanges) { _, _ -> }
        .conflate()
        .map { load() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), Library())

    fun onPermissionChanged() {
        permissionChanges.value++
    }

    private fun mediaChanges() = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(true)
            }
        }
        trySend(false)
        context.contentResolver.registerContentObserver(Media.EXTERNAL_CONTENT_URI, true, observer)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    private fun load(): Library {
        if (context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return Library(isAllowed = false, isLoading = false)
        }
        val columns = arrayOf(
            Media._ID, Media.TITLE, Media.ARTIST, Media.ALBUM, Media.ALBUM_ID, Media.DURATION, Media.TRACK, Media.YEAR,
            Media.DATE_ADDED, Media.MIME_TYPE, Media.DATE_MODIFIED, Media.DISPLAY_NAME
        )
        // without the sounds of messaging apps and the like
        val selection = "${Media.IS_MUSIC} != 0 AND ${Media.DURATION} >= 15000"
        val tracks = context.contentResolver.query(Media.EXTERNAL_CONTENT_URI, columns, selection, null, null)?.use { cursor ->
            buildList(cursor.count) {
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val mimeType = cursor.getString(9).orEmpty()
                    add(
                        Track(
                            id = id,
                            title = cursor.getString(1).orEmpty(),
                            artist = cursor.getString(2).orEmpty().takeIf { it != MediaStore.UNKNOWN_STRING }.orEmpty(),
                            album = cursor.getString(3).orEmpty(),
                            albumId = cursor.getLong(4),
                            duration = cursor.getLong(5),
                            number = cursor.getInt(6),
                            year = cursor.getInt(7),
                            addedAt = cursor.getLong(8),
                            channels = if ("flac" in mimeType) channelsOf(id, cursor.getLong(10)) else 2,
                            fileName = cursor.getString(11).orEmpty()
                        )
                    )
                }
            }
        }.orEmpty()
        return Library(tracks, isLoading = false)
    }

    /** Android doesn't know it, but it's right at the start of these files. */
    private fun channelsOf(id: Long, modifiedAt: Long): Int = channelCounts.getOrPut(id to modifiedAt) {
        try {
            val header = ByteArray(22)
            val length = context.contentResolver.openInputStream(ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, id))
                ?.use { it.readNBytes(header, 0, header.size) }
            if (length == header.size) FlacTags.channels(header) ?: 2 else 2
        } catch (e: java.io.IOException) {
            Log.d(TAG, "couldn't read $id", e)
            2
        }
    }
}

/** "Accents" and case don't matter when looking for something. */
internal fun simplify(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase().replace('’', '\'')

private val MARKS = Regex("\\p{Mn}+")

private val TitleOrder = Comparator<String> { a, b -> simplify(a).compareTo(simplify(b)) }

private val ARTIST_SEPARATORS = Regex("""\s*(?:;|,\s|/\s|\bfeat\.?\s|\bft\.\s)\s*""", RegexOption.IGNORE_CASE)

/** Files have them all in one text. Names with "&" or a slash are often those of a group, so these stay together. */
internal fun artistsOf(text: String): List<String> = text.split(ARTIST_SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
