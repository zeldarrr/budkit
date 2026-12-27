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

package me.kavishdevar.librepods.utils

import me.kavishdevar.librepods.core.data.apple.AppleMotionReport
import me.kavishdevar.librepods.core.utils.HeadFrame
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.shizuku.HeadTrackerHid

/** The poses of the head from the reports of AirPods, compared to where the user faces. */
class HeadPoseTracker {
    private var reference: FloatArray? = null
    private var frame: HeadFrame? = null
    private var headPose: HeadPose? = null

    /** Changes when the reference does: the head itself didn't move. */
    var discontinuityCount = 0
        private set

    /** @return the rotation vector (rad) and the angular velocity (rad/s) of the head, null when there's no reference yet */
    fun update(report: AppleMotionReport): FloatArray? {
        val currentReference = HeadTracking.referenceQuaternion.value ?: return null
        if (currentReference !== reference || report.headFrame != frame) {
            reference = currentReference
            frame = report.headFrame
            faceAgain(currentReference, report.headFrame)
        }

        val attitude = report.quaternion.toFloatArray()
        val rotationRate = report.rotationRate.toFloatArray()
        val pose = headPose?.convert(attitude, rotationRate) ?: return null
        if (HeadPose.angle(pose) <= MAX_ANGLE) return pose

        faceAgain(attitude, report.headFrame)
        return headPose?.convert(attitude, rotationRate)
    }

    private fun faceAgain(neutral: FloatArray, frame: HeadFrame) {
        headPose = HeadPose.fromNeutral(neutral, frame)
        discontinuityCount = (discontinuityCount + 1) % (HeadTrackerHid.MAX_DISCONTINUITY_COUNT + 1)
    }

    private companion object {
        // Rotation vectors jump to the opposite side after half a turn, which breaks the predictions made by Android. So
        // face the other way before that happens
        const val MAX_ANGLE = 2.6f
    }
}
