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

package me.kavishdevar.librepods.sleep

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.PowerManager
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import java.time.LocalTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toKotlinDuration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.presentation.overlays.SleepCardWindow
import me.kavishdevar.librepods.services.LibrePodsAccessibilityService
import me.kavishdevar.librepods.services.isMediaPlaying
import me.kavishdevar.librepods.services.keepRunning
import me.kavishdevar.librepods.services.lastingFor
import me.kavishdevar.librepods.shizuku.IPrivilegedService
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import me.kavishdevar.librepods.utils.MediaController
import me.kavishdevar.librepods.utils.delayEvenAsleep

private const val TAG = "SleepGuard"

private val NIGHT_START = LocalTime.of(22, 0)
private val NIGHT_END = LocalTime.of(10, 0)

/** Zero during the night. */
internal fun timeUntilNight(now: LocalTime): Duration =
    if (now >= NIGHT_START || now < NIGHT_END) Duration.ZERO else java.time.Duration.between(now, NIGHT_START).toKotlinDuration()

/**
 * What plays goes on for the whole night when the user falls asleep, with the screen on for a video. This lowers the sound
 * when nobody touched the phone for a long time, then pauses it and turns the screen off.
 *
 * It costs nothing the rest of the time: a single alarm while something plays, for when that time could be over.
 *
 * @param headphones the addresses of the ones that this app knows
 * @param headTurns emits when the head moves, for as long as it's collected. Never when nothing can tell
 */
class SleepGuard(
    private val context: Context,
    private val scope: CoroutineScope,
    private val card: SleepCardWindow,
    private val headphones: () -> Set<String>,
    private val headTurns: () -> Flow<Unit>
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val powerManager = context.getSystemService(PowerManager::class.java)

    /** Locked while something is being stopped. */
    private val stopping = Mutex()

    /** @param limit how long without touching the phone, null to never stop */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(limit: Flow<Duration?>) = scope.keepRunning(Dispatchers.Default) {
        limit.distinctUntilChanged().flatMapLatest { limit ->
            // what comes next in a list, or a slow network, isn't a new start
            if (limit == null) flowOf(null) else context.isMediaPlaying().lastingFor(LONGEST_GAP).distinctUntilChanged()
                .map { isPlaying -> limit.takeIf { isPlaying } }
        }.collectLatest { limit -> if (limit != null) watch(limit) }
    }

    /** Shows what [observe] does, without having to sleep first. */
    fun observeTrials() = scope.keepRunning(Dispatchers.Default) {
        trials.collect {
            awake { withService { service -> if (fadeOut(service, TRIAL_FADE, context.movements())) stop(service) } }
        }
    }

    private suspend fun watch(limit: Duration) = coroutineScope {
        val lastSign = MutableStateFlow(SystemClock.elapsedRealtime())
        fun quiet() = (SystemClock.elapsedRealtime() - lastSign.value).milliseconds

        // the only thing to go by without Shizuku
        launch { context.screenUses().collect { lastSign.value = SystemClock.elapsedRealtime() } }

        while (true) {
            val unused = (limit - CHECKS_TIME).coerceAtLeast(UNUSED_PHONE)
            val wait = maxOf(unused - quiet(), timeUntilNight(LocalTime.now()))
            if (wait > Duration.ZERO) {
                context.delayEvenAsleep(wait.coerceAtLeast(1.seconds))
                continue
            }
            val isAsleep = isAsleep { service ->
                val idle = service?.idleTime()
                if (idle != null && idle < quiet()) lastSign.value = SystemClock.elapsedRealtime() - idle.inWholeMilliseconds
                quiet() >= unused
            }
            if (isAsleep) awake { withService { service -> if (fadeOut(service)) stop(service) } }
            else if (quiet() < unused) continue
            lastSign.value = SystemClock.elapsedRealtime()
        }
    }

    /**
     * Looks a few times whether the head or the phone moves, only for a few seconds each. Until then, and in between, the
     * sensors are off. Someone who watches a film without touching anything still moves their head at some point.
     *
     * @param isUnused whether nobody touched the phone
     */
    private suspend fun isAsleep(isUnused: (IPrivilegedService?) -> Boolean): Boolean {
        repeat(CHECKS) { check ->
            if (check > 0) context.delayEvenAsleep(CHECK_INTERVAL)
            var isStill = false
            awake { withService { service -> isStill = isUnused(service) && isAlone() && !isMoving() } }
            if (!isStill) return false
        }
        return true
    }

    private fun isAlone() = audioManager.mode == AudioManager.MODE_NORMAL && MediaController.isHeardByUserOnly(headphones())

    /** Only one at a time. The processor would stop in the middle, while Android plays by itself. */
    private suspend fun awake(block: suspend () -> Unit) {
        if (!stopping.tryLock()) return
        try {
            withWakeLock(block)
        } finally {
            stopping.unlock()
        }
    }

    private suspend fun withWakeLock(block: suspend () -> Unit) {
        val wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:sleep")
        wakeLock.acquire(3.minutes.inWholeMilliseconds)
        try {
            block()
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
        }
    }

    /** Its process only runs for as long as [block], unless something else needs it too. */
    private suspend fun withService(block: suspend (IPrivilegedService?) -> Unit) = coroutineScope {
        val service = MutableStateFlow<IPrivilegedService?>(null)
        launch { ShizukuManager.service.collect { service.value = it } }
        if (ShizukuManager.status.value == ShizukuStatus.READY) withTimeoutOrNull(SERVICE_START) { service.first { it != null } }
        block(service.value)
        coroutineContext.cancelChildren()
    }

    /** The gyroscope of the AirPods, and the phone. */
    private fun movements() = merge(context.movements(), headTurns())

    private suspend fun isMoving(): Boolean {
        val isMoving = withTimeoutOrNull(MOTION_CHECK) { movements().first() } != null
        if (isMoving) Log.i(TAG, "someone is moving")
        return isMoving
    }

    /** @return whether nobody noticed */
    private suspend fun fadeOut(
        service: IPrivilegedService?,
        duration: Duration = FADE,
        movements: Flow<Unit> = movements()
    ): Boolean {
        Log.i(TAG, "lowering the sound for $duration")
        val start = SystemClock.elapsedRealtime()
        val reaction = CompletableDeferred<String>()
        var isIgnored = false
        try {
            if (powerManager.isInteractive) card.show(duration) { reaction.complete("touched the screen") }
            MediaController.startSpeaking(volumePercent = 100, relative = true, pauseMusic = false)
            coroutineScope {
                launch {
                    movements.first()
                    reaction.complete("moved")
                }
                launch {
                    context.screenUses().first()
                    reaction.complete("turned the screen on")
                }
                if (service != null) launch {
                    while (true) {
                        delay(IDLE_CHECK_INTERVAL)
                        val idle = service.idleTime() ?: return@launch
                        if (idle.inWholeMilliseconds < SystemClock.elapsedRealtime() - start) reaction.complete("touched the phone")
                    }
                }
                launch {
                    for (step in 1..FADE_STEPS) {
                        delay(duration / FADE_STEPS)
                        // also at the end of a conversation
                        if (!MediaController.isVolumeLowered()) reaction.complete("changed the volume")
                        MediaController.setSpeakingVolume(100 - 90 * step / FADE_STEPS, relative = true)
                    }
                }
                withTimeoutOrNull(duration) { reaction.await() }
                coroutineContext.cancelChildren()
            }
            isIgnored = !reaction.isCompleted
        } finally {
            card.close()
            // the sound comes back at once for whoever is awake
            if (!isIgnored) MediaController.stopSpeaking(resumeMusic = false)
        }
        if (isIgnored) return true
        Log.i(TAG, "someone ${reaction.await()}")
        return false
    }

    private suspend fun stop(service: IPrivilegedService?, turnsScreenOff: Boolean = true) {
        Log.i(TAG, "pausing")
        try {
            try {
                service?.pauseMedia()
            } catch (e: RemoteException) {
                Log.w(TAG, "the privileged service died", e)
            }
            if (!becomesSilent()) MediaController.pauseForSleep()
            // some apps don't have the buttons that others can press, but all stop for another sound
            if (!becomesSilent()) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).build()
                audioManager.requestAudioFocus(request)
                becomesSilent()
                audioManager.abandonAudioFocusRequest(request)
            }
            if (turnsScreenOff) turnScreenOff(service)
            becomesSilent()
        } finally {
            // for the next time, and only once it's silent
            MediaController.stopSpeaking(resumeMusic = false)
        }
    }

    /**
     * AirPods think that the user fell asleep. They also say it of someone who is awake and busy, so it's only a reason to
     * look at the gyroscope: nothing stops during the day, nor when something moves.
     *
     * @return whether what was playing is paused
     */
    suspend fun onSleepDetected(turnsScreenOff: Boolean): Boolean {
        if (timeUntilNight(LocalTime.now()) > Duration.ZERO) {
            Log.i(TAG, "AirPods detected sleep during the day, ignored")
            return false
        }
        val isAsleep = isAsleep { service -> service?.idleTime()?.let { it >= UNUSED_PHONE } ?: true }
        if (!isAsleep || !MediaController.getMusicActive()) return false
        var isStopped = false
        awake {
            withService { service ->
                if (!fadeOut(service)) return@withService
                stop(service, turnsScreenOff)
                isStopped = true
            }
        }
        return isStopped
    }

    private suspend fun becomesSilent() = withTimeoutOrNull(PAUSE_DELAY) {
        while (MediaController.getMusicActive()) delay(200.milliseconds)
        true
    } ?: false

    private fun turnScreenOff(service: IPrivilegedService?) {
        if (!powerManager.isInteractive) return
        val accessibility = LibrePodsAccessibilityService.instance.value
        if (accessibility?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true) return
        try {
            // otherwise it turns off by itself, as nothing plays anymore
            service?.pressKey(KeyEvent.KEYCODE_SLEEP)
        } catch (e: RemoteException) {
            Log.w(TAG, "the privileged service died", e)
        }
    }

    /** Null when Android doesn't tell. */
    private fun IPrivilegedService.idleTime(): Duration? = try {
        idleTimeMs.takeIf { it >= 0 }?.milliseconds
    } catch (e: RemoteException) {
        Log.w(TAG, "the privileged service died", e)
        null
    }

    companion object {
        private val LONGEST_GAP = 2.minutes
        private val SERVICE_START = 10.seconds
        // AirPods need a moment to start to report it
        private val MOTION_CHECK = 10.seconds
        private const val CHECKS = 3
        private val CHECK_INTERVAL = 5.minutes
        private val CHECKS_TIME = CHECK_INTERVAL * (CHECKS - 1)
        private val FADE = 60.seconds
        private val TRIAL_FADE = 15.seconds
        private const val FADE_STEPS = 30
        private val IDLE_CHECK_INTERVAL = 3.seconds
        private val PAUSE_DELAY = 3.seconds
        private val UNUSED_PHONE = 5.minutes

        private val trials = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        fun tryNow() {
            trials.tryEmit(Unit)
        }
    }
}

/** When someone turns the screen on or unlocks it. */
private fun Context.screenUses(): Flow<Unit> = callbackFlow {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(Unit)
        }
    }
    registerReceiver(receiver, IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON) })
    awaitClose { unregisterReceiver(receiver) }
}
