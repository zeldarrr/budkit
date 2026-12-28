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

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.MediaStore
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.presentation.activities.MainActivity
import me.kavishdevar.librepods.utils.delayEvenAsleep
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Plays the music. It only runs while there's some, and Android stops it a while after a pause. */
class MusicService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store get() = (application as LibrePodsApplication).musicStore
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class, ExperimentalApi::class)
    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        val trackSelector = DefaultTrackSelector(this).apply {
            // Android isn't the one that places these channels
            setParameters(buildUponParameters().setConstrainAudioChannelCountToDeviceCapabilities(false))
        }
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioOutputProvider(SurroundOutputProvider(context)).build()
        }
        player = ExoPlayer.Builder(this, renderers)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true
            )
            // never on the speaker because AirPods were put away
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setMaxSeekToPreviousPositionMs(3_000)
            // the processor of the phone can sleep between two batches
            .experimentalSetDynamicSchedulingEnabled(true)
            .build()
        allowOffload(!PlayerSound.isSurround.value)
        player.addListener(PlaybackListener())

        session = MediaSession.Builder(this, player)
            .setId("music")
            .setCallback(SessionCallback())
            .setSessionActivity(
                PendingIntent.getActivity(
                    this, 1, Intent(this, MainActivity::class.java).setAction(ACTION_SHOW_PLAYER), PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

        scope.launch {
            PlayerSound.isSurround.drop(1).collect { isSurround ->
                allowOffload(!isSurround)
                // The one for more than two channels follows the switch by itself. For stereo, what plays the sound is only
                // chosen again after a jump, and the player ignores those to where it already is.
                if (player.playbackState == Player.STATE_READY && (player.audioFormat?.channelCount ?: 2) <= 2) {
                    player.seekTo(player.currentPosition + 1)
                }
            }
        }
        scope.launch { SleepTimer.state.collectLatest { it?.let { timer -> sleepAfter(timer) } } }
    }

    /** Android decodes by itself, with the processor of the phone asleep. Then nothing can be done with the sound. */
    @OptIn(UnstableApi::class)
    private fun allowOffload(isAllowed: Boolean) {
        val mode = if (isAllowed) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(AudioOffloadPreferences.Builder().setAudioOffloadMode(mode).build())
            .build()
    }

    private suspend fun sleepAfter(timer: SleepTimer.State) {
        val until = timer.at ?: return // the listener takes care of the end of the song
        // the processor sleeps while Android decodes by itself
        delayEvenAsleep(((until - System.currentTimeMillis()).milliseconds - FADE).coerceAtLeast(0.seconds))
        val wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:sleep")
        wakeLock.acquire((FADE * 2).inWholeMilliseconds)
        val volume = player.volume
        try {
            if (player.isPlaying) for (step in 20 downTo 0) {
                player.volume = volume * step / 20
                delay(FADE / 20)
            }
            player.pause()
        } finally {
            // also when the timer is stopped in the meantime
            player.volume = volume
            if (wakeLock.isHeld) wakeLock.release()
        }
        SleepTimer.state.value = null
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        saveQueue()
        scope.cancel()
        // it was for what was playing, not for tomorrow
        SleepTimer.stop()
        _isRunning.value = false
        _nowPlaying.value = null
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private fun saveQueue() {
        val tracks = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        // a file opened from another app isn't in the library
        if (tracks.isEmpty() || tracks.size != player.mediaItemCount) return
        store.saveQueue(
            SavedQueue(tracks, player.currentMediaItemIndex, player.currentPosition, player.shuffleModeEnabled, player.repeatMode)
        )
    }

    private inner class PlaybackListener : Player.Listener {
        private var counted: String? = null

        /** How many songs in a row couldn't be played. */
        private var failures = 0

        private fun tell(player: Player) {
            val song = player.mediaMetadata
            _nowPlaying.value = if (player.mediaItemCount == 0) null else NowPlayingInfo(
                title = song.title?.toString().orEmpty(), artist = song.artist?.toString().orEmpty(), album = song.albumTitle?.toString().orEmpty(),
                isPlaying = player.isPlaying, duration = player.duration.takeIf { it != C.TIME_UNSET },
                channels = PlayerSound.channels, isSurround = PlayerSound.isSurround.value
            )
        }

        override fun onEvents(player: Player, events: Player.Events) {
            tell(player)
            // The user closed it. Stopping saved the queue once more, after the page had forgotten it.
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) && player.mediaItemCount == 0) return store.saveQueue(SavedQueue())
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED
                )
            ) saveQueue()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) counted = null
            val id = mediaItem?.mediaId ?: return
            // the same song again is also the end of it
            val isOver = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (SleepTimer.state.value?.isEndOfTrack == true && isOver) {
                player.pause()
                SleepTimer.stop()
            }
            scope.launch {
                // skipping through songs isn't listening
                delay(20.seconds)
                if (player.currentMediaItem?.mediaId != id || !player.isPlaying || counted == id) return@launch
                counted = id
                id.toLongOrNull()?.let(store::countPlay)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // the last song has nothing after it, the timer would wait for the end of what is played tomorrow
            if (playbackState == Player.STATE_ENDED && SleepTimer.state.value?.isEndOfTrack == true) SleepTimer.stop()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) failures = 0
        }

        /** A song that was deleted, or that is damaged: the others can still be played. */
        override fun onPlayerError(error: PlaybackException) {
            Log.w("MusicService", "couldn't play ${player.currentMediaItemIndex}: ${error.errorCodeName}", error)
            if (!isAboutTheFile(error.errorCode) || ++failures > MAX_FAILURES || !player.hasNextMediaItem()) return
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    @OptIn(UnstableApi::class)
    private inner class SessionCallback : MediaSession.Callback {
        /** Other apps, and the parts of Android that control the player, only send what a song is called here. */
        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> = future {
            mediaItems.mapNotNull { item ->
                val song = item.mediaId.toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) }
                // others only get the songs of the library: they must not open files, or addresses, with the permissions of this app
                val uri = if (controller.packageName != packageName) song else item.localConfiguration?.uri ?: item.requestMetadata.mediaUri ?: song
                uri?.let { item.buildUpon().setUri(it).build() }
            }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
            savedQueue() ?: throw UnsupportedOperationException("nothing was played yet")
        }
    }

    private fun <T> future(block: suspend () -> T): ListenableFuture<T> = SettableFuture.create<T>().also { result ->
        scope.launch {
            try {
                result.set(block())
            } catch (e: Exception) {
                // whoever asked would wait forever, and the app would be closed
                result.setException(e)
                if (e is CancellationException) throw e
            }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun savedQueue(): MediaSession.MediaItemsWithStartPosition? {
        val queue = store.data.value.queue
        val library = (application as LibrePodsApplication).musicLibrary.library.first { !it.isLoading }
        val (items, index) = queue.itemsIn(library) ?: return null
        return MediaSession.MediaItemsWithStartPosition(items, index, queue.position)
    }

    companion object {
        const val ACTION_SHOW_PLAYER = "me.kavishdevar.librepods.action.SHOW_PLAYER"
        private val FADE = 5.seconds

        // all the songs were on a memory card that was removed, for example
        private const val MAX_FAILURES = 10

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _nowPlaying = MutableStateFlow<NowPlayingInfo?>(null)
        val nowPlaying = _nowPlaying.asStateFlow()
    }
}

/** Reading, understanding or decoding it. The rest, like the output of the sound, would fail again with the next one. */
internal fun isAboutTheFile(errorCode: Int) =
    errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED

/** What other apps are told, if the user lets them. */
data class NowPlayingInfo(
    val title: String, val artist: String, val album: String, val isPlaying: Boolean, val duration: Long?, val channels: Int, val isSurround: Boolean
)

/** Without the songs that were deleted since. Null when there's nothing left. */
internal fun SavedQueue.itemsIn(library: Library): Pair<List<MediaItem>, Int>? {
    val present = tracks.withIndex().filter { it.value in library.byId }
    if (present.isEmpty()) return null
    val current = present.indexOfFirst { it.index >= index }.coerceAtLeast(0)
    return present.map { library.byId.getValue(it.value).toMediaItem() } to current
}

fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(Uri.parse("content://media/external/audio/albumart/$albumId"))
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
    )
    .build()
