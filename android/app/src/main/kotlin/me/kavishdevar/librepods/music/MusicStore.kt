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

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.cbor.Cbor
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

@Serializable
data class Playlist(val id: Long, val name: String, val tracks: List<Long> = emptyList())

@Serializable
data class Plays(val count: Int, val lastAt: Long)

/** What was being played, to go on later. */
@Serializable
data class SavedQueue(
    val tracks: List<Long> = emptyList(),
    val index: Int = 0,
    val position: Long = 0,
    val isShuffled: Boolean = false,
    val repeatMode: Int = 0
)

@Serializable
data class MusicData(
    /** The last one first. */
    val favorites: List<Long> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val plays: Map<Long, Plays> = emptyMap(),
    val queue: SavedQueue = SavedQueue(),
    val order: TrackOrder = TrackOrder.TITLE
)

/** What the user makes of their music. Songs are known by the number that Android gave them. */
class MusicStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "music.cbor"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cbor = Cbor { ignoreUnknownKeys = true }

    private val _data = MutableStateFlow(read())
    val data: StateFlow<MusicData> = _data.asStateFlow()

    init {
        @OptIn(FlowPreview::class)
        scope.launch { _data.drop(1).debounce(1.seconds).collect(::write) }
    }

    fun setOrder(order: TrackOrder) = _data.update { it.copy(order = order) }

    fun toggleFavorite(track: Long) = _data.update {
        it.copy(favorites = if (track in it.favorites) it.favorites - track else listOf(track) + it.favorites)
    }

    fun createPlaylist(name: String, tracks: List<Long> = emptyList()): Long {
        val id = System.currentTimeMillis()
        _data.update { it.copy(playlists = it.playlists + Playlist(id, name.trim(), tracks)) }
        return id
    }

    fun updatePlaylist(id: Long, transform: (Playlist) -> Playlist) = _data.update { data ->
        data.copy(playlists = data.playlists.map { if (it.id == id) transform(it) else it })
    }

    fun deletePlaylist(id: Long) = _data.update { data -> data.copy(playlists = data.playlists.filter { it.id != id }) }

    fun countPlay(track: Long) = _data.update {
        it.copy(plays = it.plays + (track to Plays((it.plays[track]?.count ?: 0) + 1, System.currentTimeMillis())))
    }

    fun saveQueue(queue: SavedQueue) = _data.update { it.copy(queue = queue) }

    private fun read(): MusicData = try {
        cbor.decodeFromByteArray(MusicData.serializer(), file.readFully())
    } catch (_: java.io.FileNotFoundException) {
        MusicData()
    } catch (e: IOException) {
        Log.e("MusicStore", "couldn't read", e)
        MusicData()
    } catch (e: SerializationException) {
        Log.e("MusicStore", "couldn't understand", e)
        MusicData()
    }

    private fun write(data: MusicData) {
        try {
            val stream = file.startWrite()
            try {
                stream.write(cbor.encodeToByteArray(MusicData.serializer(), data))
                file.finishWrite(stream)
            } catch (e: IOException) {
                file.failWrite(stream)
                throw e
            }
        } catch (e: IOException) {
            Log.e("MusicStore", "couldn't write", e)
        }
    }
}
