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

@file:OptIn(ExperimentalEncodingApi::class)

package me.kavishdevar.librepods.utils

import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.edit
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.flow.MutableStateFlow

// TODO: fragile play/pause, don't refactor unless needed. userPlayedMedia and iPaused etc. probably should not be here
object MediaController {
    private lateinit var audioManager: AudioManager
    var iPausedTheMedia = false
    var userPlayedTheMedia = false
    private val handler = Handler(Looper.getMainLooper())

    var pausedWhileTakingOver = false
    var pausedForOtherDevice = false

    private var lastSelfActionAt: Long = 0L
    private const val SELF_ACTION_IGNORE_MS = 800L
    private const val PLAYBACK_DEBOUNCE_MS = 300L
    private const val PAUSE_SETTLE_MS = 3000L
    private const val MAX_PAUSE_MS = 15 * 60_000L
    private val MEDIA_USAGES = setOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN)
    private var lastPlaybackCallbackAt: Long = 0L
    private var lastKnownIsMusicActive: Boolean? = null

    private const val PAUSED_FOR_OTHER_DEVICE_CLEAR_MS = 500L
    private val clearPausedForOtherDeviceRunnable = Runnable {
        pausedForOtherDevice = false
        Log.d("MediaController", "Cleared pausedForOtherDevice after timeout, resuming normal playback monitoring")
    }

    var recentlyLostOwnership: Boolean = false

    private var lastPlayWithReplay: Boolean = false
    private var lastPlayTime: Long = 0L
    private var lastPauseAt: Long = 0L
    private var iPausedTheMediaAt: Long = 0L // also counts while the phone sleeps

    /** Whether to play again once the AirPods are worn. Music that starts by itself hours later is only a bad surprise. */
    val isWaitingToResume: Boolean
        get() = iPausedTheMedia && SystemClock.elapsedRealtime() - iPausedTheMediaAt < MAX_PAUSE_MS

    /**
     * The user played something again since ear detection paused it. If they stop it then, putting a bud back in isn't a
     * reason to start it. Not right after the pause: the sound takes a while to stop.
     */
    @Synchronized
    private fun forgetPauseIfPlaying() {
        if (!iPausedTheMedia || SystemClock.uptimeMillis() - lastPauseAt < PAUSE_SETTLE_MS || !isMediaPlaying()) return
        Log.d("MediaController", "the media plays again, it's not up to ear detection anymore")
        iPausedTheMedia = false
    }

    /** Whether MediaSpatializer plays what the other apps play. */
    val isSpatializerOn = MutableStateFlow(false)

    private var musicPlayed: () -> Unit = {}
    private var playbackChanged: (isActive: Boolean) -> Unit = {}

    fun initialize(
        audioManager: AudioManager,
        preferences: SharedPreferences,
        musicPlayed: () -> Unit,
        playbackChanged: (isActive: Boolean) -> Unit
    ) {
        // the ones of the last service that was started
        this.musicPlayed = musicPlayed
        this.playbackChanged = playbackChanged
        if (this::audioManager.isInitialized) {
            return
        }
        this.audioManager = audioManager
        this.preferences = preferences
        Log.d("MediaController", "Initializing MediaController")

        audioManager.registerAudioPlaybackCallback(cb, null)
    }

    val cb = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            super.onPlaybackConfigChanged(configs)
            val now = SystemClock.uptimeMillis()
            val isActive = audioManager.isMusicActive
            Log.d("MediaController", "Playback config changed, iPausedTheMedia: $iPausedTheMedia, isActive: $isActive, pausedForOtherDevice: $pausedForOtherDevice, lastKnownIsMusicActive: $lastKnownIsMusicActive")

            if (!isActive && lastPlayWithReplay && now - lastPlayTime < 2500L) {
                Log.d("MediaController", "Music paused shortly after play with replay; retrying play")
                lastPlayWithReplay = false
                sendPlay()
                lastKnownIsMusicActive = true
                return
            }

            if (now - lastPlaybackCallbackAt < PLAYBACK_DEBOUNCE_MS) {
                Log.d("MediaController", "Ignoring playback callback due to debounce (${now - lastPlaybackCallbackAt}ms)")
                lastPlaybackCallbackAt = now
                return
            }
            lastPlaybackCallbackAt = now

            if (now - lastSelfActionAt < SELF_ACTION_IGNORE_MS) {
                Log.d("MediaController", "Ignoring playback callback because it's likely caused by our own action (${now - lastSelfActionAt}ms since last self-action)")
                lastKnownIsMusicActive = isActive
                return
            }

            forgetPauseIfPlaying()

            Log.d("MediaController", "Configs received: ${configs?.size ?: 0} configurations")
            val currentActiveContentTypes = configs?.flatMap { config ->
                Log.d("MediaController", "Processing config: ${config}, audioAttributes: ${config.audioAttributes}")
                config.audioAttributes?.let { attrs ->
                    val contentType = attrs.contentType
                    Log.d("MediaController", "Config content type: $contentType")
                    listOf(contentType)
                } ?: run {
                    Log.d("MediaController", "Config has no audioAttributes")
                    emptyList()
                }
            }?.toSet() ?: emptySet()

            Log.d("MediaController", "Current active content types: $currentActiveContentTypes")

            val hasNewMusicOrMovie = currentActiveContentTypes.any { contentType ->
                contentType == AudioAttributes.CONTENT_TYPE_MUSIC ||
                contentType == AudioAttributes.CONTENT_TYPE_MOVIE
            }

            Log.d("MediaController", "Has new music or movie: $hasNewMusicOrMovie")

            if (pausedForOtherDevice) {
                handler.removeCallbacks(clearPausedForOtherDeviceRunnable)
                handler.postDelayed(clearPausedForOtherDeviceRunnable, PAUSED_FOR_OTHER_DEVICE_CLEAR_MS)

                if (isActive) {
                    Log.d("MediaController", "Detected play while pausedForOtherDevice; attempting to take over")
                    if (!recentlyLostOwnership && hasNewMusicOrMovie) {
                        pausedForOtherDevice = false
                        userPlayedTheMedia = true
                        if (!pausedWhileTakingOver) {
                            musicPlayed()
                        }
                    } else {
                        Log.d("MediaController", "Skipping take-over due to recent ownership loss or no new music/movie")
                    }
                } else {
                    Log.d("MediaController", "Still not active while pausedForOtherDevice; will clear state after timeout")
                }

                lastKnownIsMusicActive = isActive
                return
            }

            if (configs != null && !iPausedTheMedia) {
                playbackChanged(isActive)
                Log.d("MediaController", "User changed media state themselves; will wait for ear detection pause before auto-play")
                handler.postDelayed({
                    userPlayedTheMedia = audioManager.isMusicActive
                    if (audioManager.isMusicActive) {
                        pausedForOtherDevice = false
                    }
                }, 7)
            }

            Log.d("MediaController", "pausedWhileTakingOver: $pausedWhileTakingOver")
            if (!pausedWhileTakingOver && isActive && hasNewMusicOrMovie) {
                if (lastKnownIsMusicActive != true) {
                    if (!recentlyLostOwnership) {
                        Log.d("MediaController", "Music/movie is active and not pausedWhileTakingOver; requesting takeOver")
                        musicPlayed()
                    } else {
                        Log.d("MediaController", "Skipping take-over due to recent ownership loss")
                    }
                }
            }

            lastKnownIsMusicActive = hasNewMusicOrMovie && isActive
        }
    }

    @Synchronized
    fun getMusicActive(): Boolean {
        return audioManager.isMusicActive
    }

    /**
     * Whether an app is playing media. Unlike [AudioManager.isMusicActive], this changes as soon as it pauses: some, like
     * Deezer, start again when they are asked to pause while they already are.
     */
    private fun isMediaPlaying() = audioManager.activePlaybackConfigurations.any { config ->
        val attributes = config.audioAttributes
        // What MediaSpatializer plays goes on for a while. This flag is one of the few things Android tells about it.
        val isSpatializer = isSpatializerOn.value && attributes.flags and AudioAttributes.FLAG_LOW_LATENCY != 0
        !isSpatializer && attributes.usage in MEDIA_USAGES
    }

    @Synchronized
    fun sendPlayPause() {
        if (audioManager.isMusicActive) {
            Log.d("MediaController", "Sending pause because music is active")
            sendPause()
        } else {
            Log.d("MediaController", "Sending play because music is not active")
            sendPlay()
        }
    }

    /** Like a press on the stem, this is a choice of the user and works no matter who started or paused the media. */
    @Synchronized
    fun togglePlayback() {
        Log.d("MediaController", "Toggling playback")
        lastPauseAt = 0L
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
    }

    /**
     * Pauses until the user plays something again. Ear detection won't resume it.
     *
     * @return whether something was playing
     */
    @Synchronized
    fun pauseForSleep(): Boolean {
        if (!isMediaPlaying()) return false
        sendPause(force = true)
        iPausedTheMedia = false
        return true
    }

    @Synchronized
    fun sendPreviousTrack() {
        Log.d("MediaController", "Sending previous track")
        audioManager.dispatchMediaKeyEvent(
            KeyEvent(
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS
            )
        )
        audioManager.dispatchMediaKeyEvent(
            KeyEvent(
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS
            )
        )
        lastSelfActionAt = SystemClock.uptimeMillis()
    }

    @Synchronized
    fun sendNextTrack() {
        Log.d("MediaController", "Sending next track")
        audioManager.dispatchMediaKeyEvent(
            KeyEvent(
                KeyEvent.ACTION_DOWN,
                KeyEvent.KEYCODE_MEDIA_NEXT
            )
        )
        audioManager.dispatchMediaKeyEvent(
            KeyEvent(
                KeyEvent.ACTION_UP,
                KeyEvent.KEYCODE_MEDIA_NEXT
            )
        )
        lastSelfActionAt = SystemClock.uptimeMillis()
    }

    @Synchronized
    fun sendPause(force: Boolean = false) {
        // Taking out the second bud right after the first one. The sound takes a while to stop, so it still looks active, but
        // some apps, like Deezer, start again when they are asked to pause twice.
        if (iPausedTheMedia && SystemClock.uptimeMillis() - lastPauseAt < PAUSE_SETTLE_MS) {
            Log.d("MediaController", "Already pausing")
            return
        }
        Log.d("MediaController", "Sending pause with iPausedTheMedia: $iPausedTheMedia, userPlayedTheMedia: $userPlayedTheMedia, isMediaPlaying: ${isMediaPlaying()}, force: $force")
        if (isMediaPlaying() && (!userPlayedTheMedia || force)) {
            iPausedTheMedia = true
            userPlayedTheMedia = false
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(
                    KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_MEDIA_PAUSE
                )
            )
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(
                    KeyEvent.ACTION_UP,
                    KeyEvent.KEYCODE_MEDIA_PAUSE
                )
            )
            lastSelfActionAt = SystemClock.uptimeMillis()
            lastPauseAt = lastSelfActionAt
            iPausedTheMediaAt = SystemClock.elapsedRealtime()
            // what was played in the meantime doesn't tell anything more
            handler.postDelayed(::forgetPauseIfPlaying, PAUSE_SETTLE_MS + 100)
        }
    }

    @Synchronized
    fun sendPlay(replayWhenPaused: Boolean = false, force: Boolean = false) {
        Log.d("MediaController", "Sending play with iPausedTheMedia: $iPausedTheMedia, replayWhenPaused: $replayWhenPaused, force: $force")
        if (replayWhenPaused) {
            lastPlayWithReplay = true
            lastPlayTime = SystemClock.uptimeMillis()
        }
        if (iPausedTheMedia || force) { // very creative, ik. thanks.
            lastPauseAt = 0L
            Log.d("MediaController", "Sending play and setting userPlayedTheMedia to false")
            userPlayedTheMedia = false
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(
                    KeyEvent.ACTION_DOWN,
                    KeyEvent.KEYCODE_MEDIA_PLAY
                )
            )
            audioManager.dispatchMediaKeyEvent(
                KeyEvent(
                    KeyEvent.ACTION_UP,
                    KeyEvent.KEYCODE_MEDIA_PLAY
                )
            )
            lastSelfActionAt = SystemClock.uptimeMillis()
        }
        if (!audioManager.isMusicActive) {
            Log.d("MediaController", "Setting iPausedTheMedia to false")
            iPausedTheMedia = false
        }
        if (pausedWhileTakingOver) {
            Log.d("MediaController", "Setting pausedWhileTakingOver to false")
            pausedWhileTakingOver = false
        }
    }

    /**
     * The media volume while it is lowered for a conversation. It never goes above [originalVolume], and is left alone as
     * soon as something else changes it, or if the sound now goes to another output.
     */
    private class Ducking(val originalVolume: Int, val output: Set<String>, var expectedVolume: Int = originalVolume)

    // Kept while the volume is lowered, to restore it even if the app gets killed or AirPods disconnect in the meantime
    private const val PREF_ORIGINAL_VOLUME = "ducking_original_volume"
    private const val PREF_EXPECTED_VOLUME = "ducking_expected_volume"
    private const val PREF_OUTPUT = "ducking_output"
    private lateinit var preferences: SharedPreferences

    private var isSpeaking = false
    private var ducking: Ducking? = null
    private var volumeRamp: Runnable? = null

    private val mediaAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
    private val navigationAttributes =
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).build()

    private fun mediaVolume() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    // Android remembers the volume of each output, and an output keeps its address when it reconnects
    fun isPlayingOn(address: String): Boolean =
        mediaOutput().any { it.substringAfter(':').equals(address, ignoreCase = true) }

    private fun mediaOutput(): Set<String> {
        var devices = audioManager.getAudioDevicesForAttributes(mediaAttributes)
        // MediaSpatializer, or another app, takes the sound before it is played. This isn't taken, and goes to the same
        // output with the same volume
        if (devices.any { it.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX }) {
            devices = audioManager.getAudioDevicesForAttributes(navigationAttributes)
        }
        return devices.map { "${it.type}:${it.address}" }.toSet()
    }

    /** Whether only the user hears the media: from the phone, from a wire, or from their [headphones]. Not from a speaker, or a car. */
    fun isHeardByUserOnly(headphones: Set<String>): Boolean {
        val outputs = mediaOutput()
        return outputs.isNotEmpty() && outputs.all { isPersonal(it.substringBefore(':').toInt(), it.substringAfter(':'), headphones) }
    }

    internal fun isPersonal(type: Int, address: String, headphones: Set<String>) = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET -> true
        else -> headphones.any { it.equals(address, ignoreCase = true) }
    }

    /** Whether the user picked another speaker or other headphones than the ones with this [address]. */
    fun isPlayingElsewhere(address: String): Boolean {
        val outputs = mediaOutput()
        return outputs.isNotEmpty() && outputs.none { output ->
            val type = output.substringBefore(':').toInt()
            output.substringAfter(':').equals(address, ignoreCase = true) ||
                // the sound comes back there as soon as they disconnect
                type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        }
    }

    @Synchronized
    fun startSpeaking(volumePercent: Int, relative: Boolean, pauseMusic: Boolean) {
        if (!isSpeaking) {
            isSpeaking = true
            // still set if the volume is being restored from the last time
            if (activeDucking() == null) ducking = interruptedDucking() ?: Ducking(mediaVolume(), mediaOutput())
            if (pauseMusic) sendPause(force = true)
        }
        setSpeakingVolume(volumePercent, relative)
    }

    @Synchronized
    fun setSpeakingVolume(volumePercent: Int, relative: Boolean) {
        if (!isSpeaking) return
        val original = activeDucking()?.originalVolume ?: return
        val reference = if (relative) original else audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        // a low volume isn't supposed to become silence
        rampVolume((reference * volumePercent / 100).coerceIn(original.coerceAtMost(1), original))
    }

    /** False when the user changed it since. */
    @Synchronized
    fun isVolumeLowered(): Boolean = isSpeaking && activeDucking() != null

    @Synchronized
    fun stopSpeaking(resumeMusic: Boolean) {
        if (!isSpeaking) return
        isSpeaking = false
        activeDucking()?.let { rampVolume(it.originalVolume) }
        if (resumeMusic) sendPlay()
    }

    /**
     * For when AirPods disconnect during a conversation. The volume can only be changed once they are the output again, see
     * [restoreInterruptedVolume].
     */
    @Synchronized
    fun resetSpeaking() {
        isSpeaking = false
        cancelRamp()
        ducking = null
    }

    /**
     * Restores the volume if a conversation was cut short by the app being killed or by AirPods disconnecting.
     *
     * @return false if it has to be tried again, because the sound doesn't go to the same output yet
     */
    @Synchronized
    fun restoreInterruptedVolume(): Boolean {
        if (ducking != null || !preferences.contains(PREF_ORIGINAL_VOLUME)) return true
        if (preferences.getStringSet(PREF_OUTPUT, null) != mediaOutput()) return false

        val interrupted = interruptedDucking()
        if (interrupted == null) {
            Log.d("MediaController", "The volume was changed since the interrupted conversation, leaving it alone")
            endDucking()
        } else {
            Log.i("MediaController", "Restoring the volume from before an interrupted conversation")
            ducking = interrupted
            rampVolume(interrupted.originalVolume)
        }
        return true
    }

    private fun interruptedDucking(): Ducking? {
        val original = preferences.getInt(PREF_ORIGINAL_VOLUME, -1)
        val expected = preferences.getInt(PREF_EXPECTED_VOLUME, -1)
        if (original == -1 || expected != mediaVolume()) return null
        return preferences.getStringSet(PREF_OUTPUT, null)?.takeIf { it == mediaOutput() }
            ?.let { Ducking(original, it, expected) }
    }

    private fun saveDucking(ducking: Ducking) = preferences.edit {
        putInt(PREF_ORIGINAL_VOLUME, ducking.originalVolume)
        putInt(PREF_EXPECTED_VOLUME, ducking.expectedVolume)
        putStringSet(PREF_OUTPUT, ducking.output)
    }

    private fun cancelRamp() {
        volumeRamp?.let { handler.removeCallbacks(it) }
        volumeRamp = null
    }

    private fun endDucking() {
        cancelRamp()
        ducking = null
        preferences.edit {
            remove(PREF_ORIGINAL_VOLUME)
            remove(PREF_EXPECTED_VOLUME)
            remove(PREF_OUTPUT)
        }
    }

    private fun activeDucking(): Ducking? {
        val current = ducking ?: return null
        if (mediaVolume() == current.expectedVolume && mediaOutput() == current.output) return current

        Log.d("MediaController", "The volume or the output changed during a conversation, leaving it alone")
        endDucking()
        return null
    }

    private fun rampVolume(target: Int) {
        Log.d("MediaController", "Changing the volume to $target")
        cancelRamp()

        val ramp = object : Runnable {
            override fun run() {
                synchronized(MediaController) {
                    // cancelled while it was waiting for the lock
                    if (volumeRamp !== this) return
                    val ducking = activeDucking() ?: return

                    if (ducking.expectedVolume != target) {
                        ducking.expectedVolume += if (ducking.expectedVolume < target) 1 else -1
                        saveDucking(ducking)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, ducking.expectedVolume, 0)
                        handler.postDelayed(this, 50)
                    } else {
                        volumeRamp = null
                        if (!isSpeaking) endDucking()
                    }
                }
            }
        }
        volumeRamp = ramp
        handler.post(ramp)
    }
}
