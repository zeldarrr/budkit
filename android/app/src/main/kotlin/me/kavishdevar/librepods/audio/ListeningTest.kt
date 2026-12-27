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

import me.kavishdevar.librepods.core.data.SpatialProfile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Where the listener pointed their nose, and where the sound was made to come from. In degrees, to the right. */
data class Aim(val target: Float, val pointed: Float)

/**
 * Finds out the size of the head from where sounds seem to come from. The brain knows how much later a sound reaches the
 * other ear, so if they all seem closer to the front than they should be, then the head is larger than the simulated one.
 */
fun headSizeFrom(aims: List<Aim>): Float {
    val ratios = aims
        // mistaken for the other side, or for the front
        .filter { it.target * it.pointed > 0 && abs(it.pointed) > MIN_POINTED }
        .map { extraTravel(abs(it.target)) / extraTravel(abs(it.pointed) / TURNED_PART) }
        .sorted()
    if (ratios.size < MIN_AIMS) return 1f

    val middle = (ratios[(ratios.size - 1) / 2] + ratios[ratios.size / 2]) / 2
    // these are only a few measurements, so stay a bit closer to the average
    return (1 + (middle - 1) * CONFIDENCE).coerceIn(HEAD_SIZES)
}

private const val MIN_POINTED = 8f
private const val MIN_AIMS = 3
private const val CONFIDENCE = 0.7f

/** Adults are within this. */
private val HEAD_SIZES = 0.86f..1.16f

/** Nobody turns their head all the way, the eyes do the rest. */
private const val TURNED_PART = 0.93f

/** How much further the other ear is from a sound in this direction, for a head with a radius of 1. */
private fun extraTravel(degrees: Float): Float {
    val angle = degrees.coerceAtMost(90f) * PI.toFloat() / 180
    return angle + sin(angle)
}

/** The directions to guess, in degrees to the right. The same side never comes more than twice in a row. */
fun aimTargets(random: Random = Random.Default): List<Float> {
    val angles = listOf(28f, 42f, 58f)
    val right = angles.shuffled(random)
    val left = angles.shuffled(random).map { -it }
    return right.zip(left).flatMap { (r, l) -> if (random.nextBoolean()) listOf(r, l) else listOf(l, r) }
}

/** Compares [candidates] two by two, the one that is picked faces the next one. */
class Tournament<T>(candidates: List<T>, private val random: Random = Random.Default) {
    private val remaining = ArrayDeque(candidates.shuffled(random))
    private var best = remaining.removeFirst()
    private var isBestFirst = true

    val rounds = candidates.size - 1
    val round get() = rounds - remaining.size

    /** null once there's a [winner]. */
    var pair: Pair<T, T>? = nextPair()
        private set

    val winner: T? get() = best.takeIf { pair == null }

    fun pick(first: Boolean) {
        if (pair == null) return
        val challenger = remaining.removeFirst()
        if (first != isBestFirst) best = challenger
        pair = nextPair()
    }

    private fun nextPair(): Pair<T, T>? {
        val challenger = remaining.firstOrNull() ?: return null
        // those who always pick the first one shouldn't always get the same result
        isBestFirst = random.nextBoolean()
        return if (isBestFirst) best to challenger else challenger to best
    }
}

/** Tells when a [value][add] stops changing. */
class StillnessDetector(private val duration: Float, private val tolerance: Float) {
    private var anchor = Float.NaN
    private var since = 0f

    /**
     * @param time in seconds
     * @return whether it has stayed within the tolerance for long enough
     */
    fun add(value: Float, time: Float): Boolean {
        if (anchor.isNaN() || abs(value - anchor) > tolerance) {
            anchor = value
            since = time
        }
        return time - since >= duration
    }
}

/** What the outer ears of most people remove when a sound comes from the front, or nothing. */
fun earCandidates(profile: SpatialProfile): List<SpatialProfile> =
    listOf(0f, 6_200f, 7_300f, 8_500f, 10_000f).map { profile.copy(earNotch = it) }

fun roomCandidates(profile: SpatialProfile): List<SpatialProfile> =
    listOf(0.55f, 1f, 1.6f).map { profile.copy(room = it) }
