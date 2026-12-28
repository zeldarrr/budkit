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

import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the player is doing, except for the position, which changes all the time. */
@Immutable
data class PlayerState(
    /** Null for a file opened from another app. */
    val trackId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val duration: Long = 0,
    val isShuffled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val index: Int = 0,
    val hasFailed: Boolean = false,
    /** Changes along with the queue. */
    val queueVersion: Int = 0
)

/**
 * The player, for the pages of the app. The service isn't even started until there's something to play: until then, this
 * shows where the user left off.
 */
class PlayerConnection(private val context: Context, private val scope: CoroutineScope, private val store: MusicStore, private val library: StateFlow<Library>) {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val waiting = mutableListOf<(MediaController) -> Unit>()
    private val current = MutableStateFlow<PlayerState?>(null)
    private var queueVersion = 0
    private var starting: Job? = null

    /** Null when nothing was ever played. */
    val state: StateFlow<PlayerState?> = combine(current, store.data, library) { current, data, library ->
        current ?: data.queue.run {
            val track = library.byId[tracks.getOrNull(index)] ?: return@combine null
            PlayerState(track.id, track.title, track.artist, duration = track.duration, isShuffled = isShuffled, repeatMode = repeatMode, index = index)
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    val position: Long get() = controller?.takeIf { it.mediaItemCount > 0 }?.currentPosition ?: store.data.value.queue.position

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queueVersion++
            update(player)
        }
    }

    private fun update(player: Player) {
        current.value = if (player.mediaItemCount == 0) null else PlayerState(
            trackId = player.currentMediaItem?.mediaId?.toLongOrNull(),
            title = player.mediaMetadata.title?.toString() ?: player.currentMediaItem?.mediaId.orEmpty(),
            artist = player.mediaMetadata.artist?.toString().orEmpty(),
            isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null,
            duration = player.duration.takeIf { it != C.TIME_UNSET }
                ?: library.value.byId[player.currentMediaItem?.mediaId?.toLongOrNull()]?.duration ?: 0,
            isShuffled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            index = player.currentMediaItemIndex,
            hasFailed = player.playerError != null,
            queueVersion = queueVersion
        )
    }

    /** While the app is on the screen. */
    fun start() {
        // it may start later, for a song that is opened from another app
        starting = scope.launch { MusicService.isRunning.collect { if (it) withPlayer {} } }
    }

    fun stop() {
        starting?.cancel()
        waiting.clear()
        controller?.removeListener(listener)
        controller = null
        future?.let(MediaController::releaseFuture)
        future = null
        current.value = null
    }

    private fun withPlayer(action: (MediaController) -> Unit) {
        controller?.let { return action(it) }
        waiting += action
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        this.future = future
        future.addListener({
            if (this.future !== future) return@addListener
            val player = try {
                future.get()
            } catch (_: CancellationException) {
                return@addListener
            } catch (_: ExecutionException) {
                this.future = null
                waiting.clear()
                return@addListener
            }
            controller = player
            player.addListener(listener)
            update(player)
            waiting.toList().also { waiting.clear() }.forEach { it(player) }
        }, context.mainExecutor)
    }

    /** The same with what was played before, if there's nothing else. */
    private fun withQueue(action: (MediaController) -> Unit) = withPlayer { player ->
        if (player.mediaItemCount == 0) {
            val queue = store.data.value.queue
            val (items, index) = queue.itemsIn(library.value) ?: return@withPlayer
            player.shuffleModeEnabled = queue.isShuffled
            player.repeatMode = queue.repeatMode
            player.setMediaItems(items, index, queue.position)
        }
        action(player)
    }

    fun play(tracks: List<Track>, index: Int = 0, isShuffled: Boolean = false) {
        if (tracks.isEmpty()) return
        withPlayer { player ->
            player.shuffleModeEnabled = isShuffled
            player.setMediaItems(tracks.map { it.toMediaItem() }, if (isShuffled) tracks.indices.random() else index, C.TIME_UNSET)
            player.prepare()
            player.play()
        }
    }

    fun toggle() = withQueue { player ->
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE) return@withQueue player.pause()
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    /** Stops, and forgets what was played, for the player to go away until something else is. */
    fun close() {
        controller?.run {
            stop()
            clearMediaItems()
        }
        store.saveQueue(SavedQueue())
    }

    fun next() = withQueue { player ->
        player.seekToNextMediaItem()
        player.recover()
    }

    fun previous() = withQueue { player ->
        player.seekToPrevious()
        player.recover()
    }

    /** It stops for good at a song that can't be played, until it's told to prepare another one. */
    private fun Player.recover() {
        if (playerError != null) prepare()
    }

    fun seekTo(position: Long) = withQueue { it.seekTo(position) }
    fun toggleShuffle() = withQueue { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun nextRepeatMode() = withQueue {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun playNext(track: Track) = withQueue { player ->
        if (player.mediaItemCount == 0) return@withQueue play(listOf(track))
        player.addMediaItem(player.currentMediaItemIndex + 1, track.toMediaItem())
    }

    fun addToQueue(track: Track) = withQueue { player ->
        if (player.mediaItemCount == 0) return@withQueue play(listOf(track))
        player.addMediaItem(track.toMediaItem())
    }

    fun jumpTo(index: Int) = withQueue { player ->
        player.seekToDefaultPosition(index)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    fun removeFromQueue(index: Int) = withQueue { it.removeMediaItem(index) }

    /** In the order they were added, with their position. */
    fun queue(): List<IndexedValue<Long?>> {
        val player = controller?.takeIf { it.mediaItemCount > 0 } ?: return store.data.value.queue.tracks.withIndex().toList()
        // the order in which they're played, which isn't the one of the list when shuffled
        val timeline = player.currentTimeline
        return buildList {
            var index = timeline.getFirstWindowIndex(player.shuffleModeEnabled)
            while (index != C.INDEX_UNSET) {
                add(IndexedValue(index, player.getMediaItemAt(index).mediaId.toLongOrNull()))
                index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            }
        }
    }

    companion object {
        /** The other app may answer slowly, wrongly, or not let this one read it anymore. */
        private fun nameOf(context: Context, uri: Uri): String? = try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
            }
        } catch (e: RuntimeException) {
            Log.w("PlayerConnection", "couldn't read the name of the file", e)
            null
        }

        /** Plays a file of another app. The service gets the permission to read it from this app. */
        suspend fun play(context: Context, uri: Uri) {
            val name = withContext(Dispatchers.IO) { nameOf(context, uri) } ?: uri.lastPathSegment.orEmpty()
            val item = MediaItem.Builder().setUri(uri).setMediaId(name)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
                .setMediaMetadata(MediaMetadata.Builder().setTitle(name).build())
                .build()
            val future = MediaController.Builder(context.applicationContext, SessionToken(context, ComponentName(context, MusicService::class.java))).buildAsync()
            future.addListener({
                try {
                    future.get().run {
                        setMediaItem(item)
                        prepare()
                        play()
                    }
                } catch (_: ExecutionException) {
                    // it stays silent, and the player closed
                }
                // the service goes on by itself once it's playing
                Handler(Looper.getMainLooper()).postDelayed({ MediaController.releaseFuture(future) }, 5_000)
            }, context.mainExecutor)
        }

        fun uriOf(track: Long): Uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, track)
    }
}
