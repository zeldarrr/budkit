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

import kotlin.math.abs
import kotlin.math.roundToInt

/** Something to say. The angles are in degrees, positive to the right. */
sealed interface Phrase {
    /** @param angle where to go, compared to where the user faces. null if that isn't known yet */
    data class Start(val distance: Int, val angle: Float?) : Phrase
    data class Soon(val distance: Int, val turn: Turn) : Phrase

    /** @param next right after it, if there's no time to say it later */
    data class Now(val turn: Turn, val next: Turn?) : Phrase

    /** Nothing to do for a while. */
    data class Straight(val distance: Int) : Phrase

    /** For those who don't follow a route. */
    data class Remaining(val distance: Int, val angle: Float?) : Phrase
    data object WrongWay : Phrase
    data object Inaccurate : Phrase
    data object NewRoute : Phrase
    data object Arrived : Phrase
}

/** How often the sound that comes from the right direction is played. */
enum class Beacon { SILENT, RARE, OFTEN }

/**
 * Decides what to say and when, so that following it only takes listening. It has to be right rather than early: what it
 * says is known to be true, or it says nothing.
 *
 * @param route null to go straight to the [destination]
 */
class Guide(val destination: LatLon, val route: Route?) {
    private val tracker = route?.let { RouteTracker(it) }
    private val turns = route?.turns.orEmpty()

    private var position: LatLon? = null
    private var accuracy = Float.MAX_VALUE
    private var lastFix = Float.NEGATIVE_INFINITY

    private var hasStarted = false
    private var nextTurn = 0
    private var wasAnnounced = false
    private var lastPhrase = Float.NEGATIVE_INFINITY
    private var lastInaccurate = Float.NEGATIVE_INFINITY
    private var lastRemaining = 0f
    private var furthest = 0f
    private var wrongSince: Float? = null
    private var turnedAt = Float.NEGATIVE_INFINITY
    private var lostSince: Float? = null

    var isArrived = false
        private set

    val isOffRoute get() = tracker?.isOffRoute == true

    /** In meters. */
    val distanceLeft: Float? get() = if (tracker != null && position != null) tracker.left else position?.distanceTo(destination)

    val turn: Turn? get() = turns.getOrNull(nextTurn)
    val distanceToTurn: Float? get() = turn?.let { it.at - (tracker?.along ?: 0f) }

    /** Clockwise from the north, in degrees. */
    val direction: Float?
        get() {
            val position = position ?: return null
            if (tracker == null) return position.bearingTo(destination)
            // the corner itself is where to go until it's reached
            return tracker.route.bearingAt(tracker.along)
        }

    fun isAccurate(now: Float) = now - lastFix < MAX_FIX_AGE && accuracy <= MAX_ACCURACY

    fun onFix(position: LatLon, accuracy: Float, now: Float) {
        // the network gives its own idea of the location, which is much worse
        if (accuracy > 3 * this.accuracy && now - lastFix < MAX_FIX_AGE / 2) return
        val previous = this.position
        this.accuracy = accuracy
        lastFix = now

        tracker?.onFix(position, accuracy)
        // there's no route to stay on, so only a part of each jump is believed
        this.position = if (previous == null || tracker != null) position
        else previous.moved(previous.bearingTo(position), previous.distanceTo(position) * (8f / (8f + accuracy)).coerceAtLeast(0.25f))
    }

    /** @param heading where the user faces */
    fun onWalked(distance: Float, heading: Float?) {
        val position = position ?: return
        if (tracker == null) {
            if (heading != null) this.position = position.moved(heading, distance)
            return
        }
        val isForward = heading == null || abs(turnBetween(tracker.route.bearingAt(tracker.along), heading)) < 110
        tracker.onWalked(distance, isForward)
    }

    /** What to say now, if anything. To be called a few times per second. */
    fun next(now: Float, heading: Float?): Phrase? {
        if (isArrived || position == null) return null
        val phrase = find(now, heading) ?: return null
        lastPhrase = now
        return phrase
    }

    private fun find(now: Float, heading: Float?): Phrase? {
        val left = distanceLeft ?: return null
        val angle = heading?.let { from -> direction?.let { turnBetween(from, it) } }

        if (!hasStarted) {
            // the first locations can be a street away
            if (!isAccurate(now) && now - lastFix < MAX_FIX_AGE && accuracy > START_ACCURACY) return null
            hasStarted = true
            lastRemaining = left
            skipPassedTurns()
            return Phrase.Start(rounded(left), angle)
        }

        if (left <= ARRIVAL + accuracy.coerceAtMost(20f) / 2) {
            isArrived = true
            return Phrase.Arrived
        }

        if (!isAccurate(now)) {
            if (lostSince == null) lostSince = now
            if (now - lostSince!! > LOST_DELAY && now - lastInaccurate > INACCURATE_INTERVAL) {
                lastInaccurate = now
                return Phrase.Inaccurate
            }
        } else lostSince = null

        if (now - lastPhrase < MIN_PAUSE) return null
        return if (tracker != null) onRoute(tracker, now, left, angle) else straight(left, angle)
    }

    private fun onRoute(tracker: RouteTracker, now: Float, left: Float, angle: Float?): Phrase? {
        val turn = turn
        if (turn != null) {
            val distance = turn.at - tracker.along
            // when the location is vague, a bit early is better than too late
            if (distance <= NOW + (tracker.uncertainty / 2).coerceAtMost(8f)) {
                val following = turns.getOrNull(nextTurn + 1)?.takeIf { it.at - turn.at < CLOSE_TURNS }
                nextTurn += if (following != null) 2 else 1
                wasAnnounced = false
                turnedAt = now
                furthest = turn.at
                return Phrase.Now(turn, following)
            }
            if (!wasAnnounced && distance <= SOON) {
                wasAnnounced = true
                if (distance > 2 * NOW) return Phrase.Soon(rounded(distance), turn)
            }
        }

        // the head turns all the time, but not for long and not that far
        val isWrong = angle != null && abs(angle) > 120 && tracker.along < furthest - 12
        furthest = maxOf(furthest, tracker.along)
        if (!isWrong) wrongSince = null
        else if (wrongSince == null) wrongSince = now
        else if (now - wrongSince!! > WRONG_DELAY) {
            wrongSince = null
            furthest = tracker.along
            return Phrase.WrongWay
        }

        // once it's clear that the turn went well
        val next = distanceToTurn ?: left
        if (turnedAt > 0 && now - turnedAt > STRAIGHT_DELAY) {
            turnedAt = Float.NEGATIVE_INFINITY
            if (next > 2 * SOON) return Phrase.Straight(rounded(next))
        }
        return null
    }

    private fun straight(left: Float, angle: Float?): Phrase? {
        if (abs(lastRemaining - left) < REMAINING_INTERVAL) return null
        lastRemaining = left
        return Phrase.Remaining(rounded(left), angle)
    }

    private fun skipPassedTurns() {
        while (turn != null && distanceToTurn!! < 0) nextTurn++
    }

    /** @param angle where to go compared to where the user faces */
    fun beacon(now: Float, angle: Float?): Beacon = when {
        !hasStarted || isArrived || angle == null -> Beacon.SILENT
        // it would point to the wrong place
        !isAccurate(now) && (tracker == null || tracker.uncertainty > MAX_ACCURACY) -> Beacon.SILENT
        now - turnedAt in 0f..STRAIGHT_DELAY || abs(angle) > ALIGNED || (distanceToTurn ?: Float.MAX_VALUE) < 20 -> Beacon.OFTEN
        else -> Beacon.RARE
    }

    companion object {
        /** Those who face this close to the right direction, in degrees, are going the right way. */
        const val ALIGNED = 30f

        const val MAX_ACCURACY = 35f // m
        private const val START_ACCURACY = 50f
        private const val MAX_FIX_AGE = 12f // s
        private const val ARRIVAL = 10f
        private const val NOW = 9f
        private const val SOON = 45f
        private const val CLOSE_TURNS = 18f
        private const val REMAINING_INTERVAL = 100f
        private const val MIN_PAUSE = 3f
        private const val LOST_DELAY = 8f
        private const val INACCURATE_INTERVAL = 120f
        private const val WRONG_DELAY = 5f
        private const val STRAIGHT_DELAY = 8f

        /** Nobody needs to hear "137 meters". */
        fun rounded(distance: Float): Int = when {
            distance < 100 -> (distance / 10).roundToInt().coerceAtLeast(1) * 10
            distance < 1_000 -> (distance / 50).roundToInt() * 50
            else -> (distance / 100).roundToInt() * 100
        }
    }
}
