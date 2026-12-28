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

package me.kavishdevar.librepods.shizuku

import android.util.Log
import java.io.IOException

/** When the user last did something with the phone, which Android uses to turn the screen off. It only tells it this way. */
internal object UserActivity {
    fun idleTime(): Long = try {
        val process = ProcessBuilder("dumpsys", "power").redirectErrorStream(true).start()
        val idleTime = process.inputStream.bufferedReader().useLines { parse(it) }
        process.destroy()
        idleTime ?: -1
    } catch (e: IOException) {
        Log.w("UserActivity", "couldn't ask", e)
        -1
    }

    /** There's one for each group of screens, like the ones of a phone that folds. */
    fun parse(lines: Sequence<String>): Long? =
        lines.mapNotNull { LAST_ACTIVITY.find(it)?.groupValues?.get(1)?.toLongOrNull() }.minOrNull()

    // the other one, NoChangeLights, also changes at the end of a video
    private val LAST_ACTIVITY = Regex("""[lL]astUserActivityTime=\d+ \((\d+) ms ago\)""")
}
