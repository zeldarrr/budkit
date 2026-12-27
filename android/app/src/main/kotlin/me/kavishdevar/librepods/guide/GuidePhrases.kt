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

package me.kavishdevar.librepods.guide

import android.content.Context
import me.kavishdevar.librepods.R
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** Short sentences that can't be misunderstood: what to do comes first. */
class GuidePhrases(private val context: Context) {
    fun textOf(phrase: Phrase): String = when (phrase) {
        is Phrase.Start -> {
            val distance = distance(phrase.distance)
            val minutes = (phrase.distance / WALKING_SPEED / 60).roundToInt().coerceAtLeast(1)
            val start = context.resources.getQuantityString(R.plurals.guide_start, minutes, distance, minutes)
            if (phrase.angle == null) start else "$start ${direction(phrase.angle)}"
        }
        is Phrase.Soon -> context.getString(R.string.guide_soon, distance(phrase.distance), turn(phrase.turn))
        is Phrase.Now -> {
            val now = turn(phrase.turn)
            val text = if (phrase.next == null) now else context.getString(R.string.guide_then, now, turn(phrase.next))
            text.replaceFirstChar { it.uppercase() } + "."
        }
        is Phrase.Straight -> context.getString(R.string.guide_straight, distance(phrase.distance))
        is Phrase.Remaining -> {
            val left = context.getString(R.string.guide_remaining, distance(phrase.distance))
            if (phrase.angle == null) left else "$left ${direction(phrase.angle)}"
        }
        Phrase.WrongWay -> context.getString(R.string.guide_wrong_way)
        Phrase.Inaccurate -> context.getString(R.string.guide_inaccurate)
        Phrase.NewRoute -> context.getString(R.string.guide_new_route)
        Phrase.Arrived -> context.getString(R.string.guide_arrived)
    }

    /** Where it should be heard from: "to the right" comes from the right. */
    fun sideOf(phrase: Phrase): Float = when (phrase) {
        is Phrase.Now -> phrase.turn.angle.coerceIn(-75f, 75f)
        is Phrase.Soon -> phrase.turn.angle.sign * 45
        is Phrase.Start -> phrase.angle?.coerceIn(-90f, 90f) ?: 0f
        is Phrase.Remaining -> phrase.angle?.coerceIn(-90f, 90f) ?: 0f
        else -> 0f
    }

    fun turn(turn: Turn): String {
        val isRight = turn.angle > 0
        val direction = context.getString(
            when {
                abs(turn.angle) > 150 -> R.string.guide_turn_back
                abs(turn.angle) < 50 -> if (isRight) R.string.guide_slightly_right else R.string.guide_slightly_left
                else -> if (isRight) R.string.guide_right else R.string.guide_left_turn
            }
        )
        return if (turn.street == null) direction else context.getString(R.string.guide_street, direction, turn.street)
    }

    private fun direction(angle: Float) = context.getString(
        when {
            abs(angle) < 35 -> R.string.guide_is_ahead
            abs(angle) > 135 -> R.string.guide_is_behind
            angle > 0 -> R.string.guide_is_right
            else -> R.string.guide_is_left
        }
    )

    fun distance(meters: Int): String = if (meters < 1_000) context.getString(R.string.guide_meters, meters)
    else context.getString(R.string.guide_kilometers, NumberFormat.getInstance().format(meters / 100 / 10f))

    private companion object {
        const val WALKING_SPEED = 1.3f // m/s
    }
}
