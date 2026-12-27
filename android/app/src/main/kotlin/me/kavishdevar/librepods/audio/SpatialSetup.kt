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

package me.kavishdevar.librepods.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.data.SpatialProfile
import me.kavishdevar.librepods.core.data.apple.AppleMotionReport
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.utils.HeadPose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

sealed interface SetupStep {
    data object Intro : SetupStep

    /** Pointing the nose at sounds. */
    data class Aiming(val phase: AimPhase, val round: Int, val rounds: Int) : SetupStep

    /** Picking the best one of two sounds. */
    data class Comparing(val question: SetupQuestion, val round: Int, val rounds: Int) : SetupStep

    data class Result(val profile: SpatialProfile) : SetupStep
}

enum class AimPhase { FACE_PHONE, LISTEN, POINT }

enum class SetupQuestion { FRONT, ROOM }

/** The listening test that finds the [SpatialProfile] of the user. */
@Stable
class SpatialSetup(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    var step by mutableStateOf<SetupStep>(SetupStep.Intro)
        private set

    /** Which one of the two sounds is heard: the first (0) or the second (1). */
    var selected by mutableIntStateOf(0)

    /** Where the nose points, in degrees to the right. */
    var pointed by mutableFloatStateOf(0f)
        private set

    var aims by mutableStateOf(emptyList<Aim>())
        private set

    private val answers = Channel<Unit>(Channel.CONFLATED)

    /** Keeps the [selected] sound, or the direction of the nose. */
    fun confirm() {
        answers.trySend(Unit)
    }

    /** Goes through all the steps. The last one goes on until this is cancelled. */
    suspend fun run() {
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setOnAudioFocusChangeListener {}
            .build()
        audioManager.requestAudioFocus(focus)
        try {
            val headSize = measureHead()
            val ears = pick(SetupQuestion.FRONT, earCandidates(SpatialProfile(headSize = headSize)))
            val profile = pick(SetupQuestion.ROOM, roomCandidates(ears))

            selected = 1
            step = SetupStep.Result(profile)
            SpatialPlayer.compare(listOf(SpatialProfile(), profile)) { selected }
        } finally {
            audioManager.abandonAudioFocusRequest(focus)
        }
    }

    fun reset() {
        step = SetupStep.Intro
    }

    private suspend fun measureHead(): Float {
        aims = emptyList()
        val targets = aimTargets()
        // the current one can be from the last time they were worn
        var phone = HeadTracking.motionReport.filterNotNull().drop(1).first()
        targets.forEachIndexed { index, target ->
            step = SetupStep.Aiming(AimPhase.FACE_PHONE, index, targets.size)
            awaitStill(headings(phone), STILL_BEFORE) { abs(it) < FACING_ANGLE }

            step = SetupStep.Aiming(AimPhase.LISTEN, index, targets.size)
            // each time, since the measured direction slowly drifts
            phone = HeadTracking.motionReport.filterNotNull().first()
            SpatialPlayer.playBursts(target)

            step = SetupStep.Aiming(AimPhase.POINT, index, targets.size)
            aims = aims + Aim(target, awaitStill(headings(phone), STILL_AFTER) { abs(it) > MOVED_ANGLE })
            delay(SHOW_RESULT)
        }
        return headSizeFrom(aims)
    }

    /** @return the angle where the head stopped, or was when it was confirmed */
    private suspend fun awaitStill(headings: Flow<Float>, duration: Float, isValid: (Float) -> Boolean): Float {
        while (answers.tryReceive().isSuccess) Unit
        val detector = StillnessDetector(duration, STILL_ANGLE)
        return headings.first { heading ->
            pointed = heading
            val isStill = detector.add(heading, System.nanoTime() / 1e9f)
            (isStill && isValid(heading)) || answers.tryReceive().isSuccess
        }
    }

    /** How far to the right of [neutral] the head is turned, in degrees. */
    private fun headings(neutral: AppleMotionReport): Flow<Float> {
        val head = HeadPose.fromNeutral(neutral.quaternion.toFloatArray(), neutral.headFrame)
        return HeadTracking.motionReport.filterNotNull().map { report ->
            -HeadPose.heading(head.convert(report.quaternion.toFloatArray(), report.rotationRate.toFloatArray())) * 180 / PI.toFloat()
        }
    }

    private suspend fun pick(question: SetupQuestion, candidates: List<SpatialProfile>): SpatialProfile {
        val tournament = Tournament(candidates)
        while (true) {
            val (first, second) = tournament.pair ?: break
            selected = 0
            step = SetupStep.Comparing(question, tournament.round, tournament.rounds)
            while (answers.tryReceive().isSuccess) Unit
            coroutineScope {
                val music = launch { SpatialPlayer.compare(listOf(first, second)) { selected } }
                answers.receive()
                music.cancel()
            }
            tournament.pick(first = selected == 0)
        }
        return checkNotNull(tournament.winner)
    }

    private companion object {
        const val FACING_ANGLE = 9f
        const val MOVED_ANGLE = 6f
        const val STILL_ANGLE = 2.5f
        const val STILL_BEFORE = 0.7f
        const val STILL_AFTER = 1.1f
        val SHOW_RESULT = 900.milliseconds
    }
}
