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

import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.database.heartrate.HeartRateBucket
import java.security.MessageDigest
import kotlin.math.roundToInt

// What app functions do that doesn't need Android, so that it can be tested.

/** Why a request of another app can't be done. The message is what that app, and often its user, gets to read. */
internal sealed class RemoteControlException(message: String) : Exception(message) {
    class InvalidValue(message: String) : RemoteControlException(message)
    class NotFound(message: String) : RemoteControlException(message)

    /** Not with these AirPods, or not in their current state. */
    class NotSupported(message: String) : RemoteControlException(message)

    /** The user doesn't want other apps to do that. */
    class TurnedOff(message: String) : RemoteControlException(message)

    /** BudKit itself is missing something that only the user can give. */
    class SetupNeeded(message: String) : RemoteControlException(message)
    class Failed(message: String) : RemoteControlException(message)
}

internal enum class BudSide { LEFT, RIGHT, BOTH }

internal enum class StemPress { DOUBLE, TRIPLE, LONG }

internal enum class StemPressAction(val action: StemAction) {
    PLAY_PAUSE(StemAction.PLAY_PAUSE),
    NEXT_TRACK(StemAction.NEXT_TRACK),
    PREVIOUS_TRACK(StemAction.PREVIOUS_TRACK),
    LISTENING_MODE(StemAction.CYCLE_listening_mode_MODES),
    ASSISTANT(StemAction.DIGITAL_ASSISTANT),
    SPATIAL_AUDIO(StemAction.SPATIAL_AUDIO),
    EQUALIZER(StemAction.EQUALIZER),
    FLASHLIGHT(StemAction.FLASHLIGHT),
    NEXT_SCENE(StemAction.NEXT_SCENE),

    /** Only chosen in the app, which knows which one to open. */
    OPEN_APP(StemAction.OPEN_APP);

    companion object {
        fun of(action: StemAction): StemPressAction = entries.first { it.action == action }
    }
}

internal const val CAMERA_REMOTE_OFF = "OFF"

/** Presses that take a photo, besides [CAMERA_REMOTE_OFF]. */
internal enum class CameraPress(val type: StemPressType) {
    ONE_PRESS(StemPressType.SINGLE_PRESS), LONG_PRESS(StemPressType.LONG_PRESS)
}

/** null to turn it off. */
internal fun parseCameraRemote(press: String): StemPressType? =
    if (press.trim().equals(CAMERA_REMOTE_OFF, ignoreCase = true)) null
    else CameraPress.entries.find { it.name.equals(press.trim().replace(' ', '_'), ignoreCase = true) }?.type
        ?: throw RemoteControlException.InvalidValue("`press` must be one of $CAMERA_REMOTE_OFF, ${CameraPress.entries.joinToString()}.")

/** With the value of the control command. */
internal enum class MicrophoneChoice(val value: Int) {
    AUTOMATIC(0), RIGHT(1), LEFT(2);

    companion object {
        fun of(value: Int): MicrophoneChoice? = entries.find { it.value == value }
    }
}

/** With the value of the control command. */
internal val NoiseControlMode.commandValue: Int
    get() = ordinal + 1

internal fun listeningModeOf(commandValue: Int): NoiseControlMode? = NoiseControlMode.entries.getOrNull(commandValue - 1)

/** Assistants don't always write them exactly like they are listed. */
internal inline fun <reified E : Enum<E>> parseChoice(value: String, parameter: String): E {
    val name = value.trim().replace(' ', '_').replace('-', '_')
    return enumValues<E>().find { it.name.equals(name, ignoreCase = true) }
        ?: throw RemoteControlException.InvalidValue("`$parameter` must be one of ${enumValues<E>().joinToString { it.name }}.")
}

internal fun requireRange(value: Int, range: IntRange, parameter: String): Int {
    if (value !in range) throw RemoteControlException.InvalidValue("`$parameter` must be between ${range.first} and ${range.last}.")
    return value
}

/** Omitted numbers are received as 0. */
internal fun rangeOrDefault(value: Int, range: IntRange, default: Int, parameter: String): Int =
    if (value == 0) default else requireRange(value, range, parameter)

private const val MAX_NAME_LENGTH = 63

internal fun parseName(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) throw RemoteControlException.InvalidValue("`name` can't be empty.")
    if (trimmed.length > MAX_NAME_LENGTH) throw RemoteControlException.InvalidValue("`name` can't have more than $MAX_NAME_LENGTH characters.")
    if (trimmed.any { it.isISOControl() }) throw RemoteControlException.InvalidValue("`name` must be a single line of text.")
    return trimmed
}

/**
 * Tells AirPods apart without giving their Bluetooth address to other apps.
 *
 * @param salt something that is different on each phone
 */
internal fun deviceIdOf(macAddress: String, salt: String): String =
    MessageDigest.getInstance("SHA-256").digest("$salt/$macAddress".toByteArray()).toHexString(endIndex = 4)

/** The device with this id or name. Without any, the connected one, or the only one. */
internal fun <T> chooseDevice(
    devices: List<T>,
    idOrName: String?,
    id: (T) -> String,
    name: (T) -> String,
    isConnected: (T) -> Boolean
): T {
    if (devices.isEmpty()) throw RemoteControlException.NotFound("No AirPods are paired with this phone.")

    val wanted = idOrName?.trim()
    if (!wanted.isNullOrEmpty()) {
        devices.find { id(it).equals(wanted, ignoreCase = true) }?.let { return it }
        val named = devices.filter { name(it).equals(wanted, ignoreCase = true) }
        return when (named.size) {
            0 -> throw RemoteControlException.NotFound("No paired AirPods have the id or the name \"$wanted\".")
            1 -> named.single()
            else -> throw RemoteControlException.InvalidValue("Several AirPods are named \"$wanted\", `deviceId` must be an id.")
        }
    }

    return devices.find(isConnected)
        ?: devices.singleOrNull()
        ?: throw RemoteControlException.NotFound("No AirPods are connected and several are paired, `deviceId` has to tell which ones.")
}

internal fun AppleSettings.withStemAction(side: BudSide, press: StemPress, action: StemPressAction): AppleSettings {
    val left = side != BudSide.RIGHT
    val right = side != BudSide.LEFT
    return when (press) {
        StemPress.DOUBLE -> copy(
            leftDoublePressAction = if (left) action.action else leftDoublePressAction,
            rightDoublePressAction = if (right) action.action else rightDoublePressAction
        )
        StemPress.TRIPLE -> copy(
            leftTriplePressAction = if (left) action.action else leftTriplePressAction,
            rightTriplePressAction = if (right) action.action else rightTriplePressAction
        )
        StemPress.LONG -> copy(
            leftLongPressAction = if (left) action.action else leftLongPressAction,
            rightLongPressAction = if (right) action.action else rightLongPressAction
        )
    }
}

internal data class HeartRateTotals(val min: Int, val max: Int, val average: Int, val sampleCount: Int)

/** null without any sample. */
internal fun totalsOf(buckets: List<HeartRateBucket>): HeartRateTotals? {
    val samples = buckets.sumOf { it.sampleCount }
    if (samples == 0) return null
    return HeartRateTotals(
        min = buckets.minOf { it.minBpm },
        max = buckets.maxOf { it.maxBpm },
        // some buckets have a lot more samples than others
        average = (buckets.sumOf { it.averageBpm * it.sampleCount } / samples).roundToInt(),
        sampleCount = samples
    )
}
