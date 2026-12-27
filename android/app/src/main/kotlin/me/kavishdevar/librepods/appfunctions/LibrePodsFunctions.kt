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

/** The app functions of [BaseLibrePodsAppFunctionService]. */
internal object LibrePodsFunctions {
    private const val SERVICE = "me.kavishdevar.librepods.appfunctions.BaseLibrePodsAppFunctionService"

    /** They need the second setting of [ExternalControlSettings]. They are declared as disabled. */
    val sensitive = setOf(
        "getHeartRate",
        "measureHeartRate",
        "setHeartRateMonitoring",
        "getHeartRateSummary",
        "startRecording",
        "stopRecording",
        "listRecordings"
    )

    val regular = setOf(
        "listAirPods",
        "getStatus",
        "getSettings",
        "connect",
        "disconnect",
        "rename",
        "setListeningMode",
        "cycleListeningMode",
        "setAdaptiveLevel",
        "setConversationAwareness",
        "setPersonalizedVolume",
        "setSpatialAudio",
        "recenterHead",
        "setHeadGestures",
        "setSleepDetection",
        "setAutomaticEarDetection",
        "setLeftBehindAlert",
        "setVolumeSwipe",
        "setMicrophone",
        "setCameraRemote",
        "setStemAction",
        "playFindSound",
        "stopFindSound",
        "openPage"
    )

    /** With whether they are sensitive. */
    val ids: Map<String, Boolean> =
        regular.associate { "$SERVICE#$it" to false } + sensitive.associate { "$SERVICE#$it" to true }
}
