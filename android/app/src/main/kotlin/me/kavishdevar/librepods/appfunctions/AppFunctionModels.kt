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

package me.kavishdevar.librepods.appfunctions

import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.AppFunctionStringValueConstraint

// The comments are part of what other apps receive. They describe the values to an assistant.

/** AirPods paired with this phone, and what they are doing. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class AirPodsStatus(
    /** Identifies these AirPods in the `deviceId` parameter of the other functions. */
    val id: String,
    /** Name given by the user. */
    val name: String,
    /** Model, for example "AirPods Pro 3". */
    val model: String,
    /** Whether they are connected to this phone. */
    val isConnected: Boolean,
    /** Whether at least one AirPod is in an ear. Always false while they are disconnected. */
    val isWorn: Boolean,
    /** Left AirPod. Null when nothing is known about it, and for headphones. */
    val left: AirPodsPart?,
    /** Right AirPod. Null when nothing is known about it, and for headphones. */
    val right: AirPodsPart?,
    /** Charging case. Null when nothing is known about it. */
    val case: AirPodsPart?,
    /** Headphones, for AirPods Max. Null for the other models. */
    val headphones: AirPodsPart?,
    /** Listening mode. Null when it is unknown, for example while disconnected. */
    @AppFunctionStringValueConstraint(enumValues = ["OFF", "NOISE_CANCELLATION", "TRANSPARENCY", "ADAPTIVE"])
    val listeningMode: String?,
    /**
     * How much noise the ADAPTIVE listening mode cancels, from 0, which lets the most noise in, to 100, which cancels the
     * most. Null when it is unknown or not supported.
     */
    val adaptiveLevel: Int?
)

/** One of the parts of AirPods that has its own battery. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class AirPodsPart(
    /** Battery level in percent, from 0 to 100. Null when it is unknown. */
    val batteryPercent: Int?,
    /** Whether it is charging. */
    val isCharging: Boolean,
    /** False when the battery level is only the last known one, because this part isn't in contact with the phone. */
    val isBatteryCurrent: Boolean,
    /** Where it is. Null when it is unknown, and for the case. */
    @AppFunctionStringValueConstraint(enumValues = ["IN_EAR", "OUT_OF_EAR", "IN_CASE"])
    val placement: String?
)

/** Settings of AirPods. The ones that these AirPods don't have, or that are unknown while disconnected, are null. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class AirPodsSettings(
    /** Whether the volume is lowered when the user starts talking. */
    val conversationAwareness: Boolean?,
    /** Whether the volume adapts to the surroundings and to the habits of the user. */
    val personalizedVolume: Boolean?,
    /** Whether the spatial audio of LibrePods, which follows the head, is on for everything that is played. */
    val spatialAudio: Boolean?,
    /** Whether nodding answers calls and shaking the head declines them. */
    val headGestures: Boolean?,
    /** Whether the media is paused when the user falls asleep. */
    val sleepDetection: Boolean?,
    /** Whether AirPods notice that they are put in or taken out of the ears. */
    val automaticEarDetection: Boolean,
    /** Whether swiping on the stem changes the volume. */
    val volumeSwipe: Boolean?,
    /** Whether there is a notification when the AirPods are left behind. */
    val leftBehindAlert: Boolean,
    /** What takes a photo while the camera is open. */
    @AppFunctionStringValueConstraint(enumValues = ["OFF", "ONE_PRESS", "LONG_PRESS"])
    val cameraRemote: String?,
    /** Which AirPod is used as the microphone. */
    @AppFunctionStringValueConstraint(enumValues = ["AUTOMATIC", "LEFT", "RIGHT"])
    val microphone: String?,
    /** What the presses on the stem of the left AirPod do. */
    val leftStem: StemActions?,
    /** What the presses on the stem of the right AirPod do. */
    val rightStem: StemActions?
)

/** What the presses on the stem of an AirPod do. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class StemActions(
    /** Action of pressing twice. */
    @AppFunctionStringValueConstraint(enumValues = ["PLAY_PAUSE", "NEXT_TRACK", "PREVIOUS_TRACK", "LISTENING_MODE", "ASSISTANT"])
    val doublePress: String,
    /** Action of pressing three times. */
    @AppFunctionStringValueConstraint(enumValues = ["PLAY_PAUSE", "NEXT_TRACK", "PREVIOUS_TRACK", "LISTENING_MODE", "ASSISTANT"])
    val triplePress: String,
    /** Action of pressing and holding. */
    @AppFunctionStringValueConstraint(enumValues = ["PLAY_PAUSE", "NEXT_TRACK", "PREVIOUS_TRACK", "LISTENING_MODE", "ASSISTANT"])
    val longPress: String
)

/** The heart rate measured by AirPods. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class HeartRate(
    /** Heart rate in beats per minute. Null without any reading since the measurement started. */
    val bpm: Int?,
    /** When it was measured, as an ISO 8601 date and time. Null without any reading. */
    val measuredAt: String?,
    /** Whether AirPods are measuring at the moment. */
    val isMeasuring: Boolean
)

/** The heart rate over a period, from what AirPods measured during it. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class HeartRateSummary(
    /** Start of the period, as an ISO 8601 date and time. */
    val start: String,
    /** End of the period, as an ISO 8601 date and time. */
    val end: String,
    /** How many readings there are, usually one per second of measurement. 0 when nothing was measured. */
    val readingCount: Int,
    /** Lowest heart rate in beats per minute. Null when nothing was measured. */
    val lowestBpm: Int?,
    /** Highest heart rate in beats per minute. Null when nothing was measured. */
    val highestBpm: Int?,
    /** Average heart rate in beats per minute. Null when nothing was measured. */
    val averageBpm: Int?,
    /** The parts of the period during which something was measured, from the oldest to the most recent. */
    val intervals: List<HeartRateInterval>
)

/** The heart rate over a part of a period. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class HeartRateInterval(
    /** Start, as an ISO 8601 date and time. */
    val start: String,
    /** Lowest heart rate in beats per minute. */
    val lowestBpm: Int,
    /** Highest heart rate in beats per minute. */
    val highestBpm: Int,
    /** Average heart rate in beats per minute. */
    val averageBpm: Int
)

/** A recording made with the microphone of AirPods. It doesn't come with the sound. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class RecordingInfo(
    /** Identifies the recording. */
    val id: String,
    /** When it was made, as an ISO 8601 date and time. */
    val recordedAt: String,
    /** Duration in seconds, up to now if it is in progress. */
    val durationSeconds: Int,
    /** Whether it is still being recorded. */
    val isInProgress: Boolean
)
