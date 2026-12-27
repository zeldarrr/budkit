package me.kavishdevar.librepods.services

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * When to try to connect again. More and more rarely while it doesn't work: an attempt keeps the radio of the phone busy for
 * seconds, which the other Bluetooth devices can hear.
 */
class RetrySchedule(
    private val delays: List<Duration> = listOf(1.seconds, 3.seconds, 8.seconds, 20.seconds, 60.seconds),
    /** How long a connection has to last for it to count as one that works. */
    private val stableAfter: Duration = 20.seconds
) {
    private var failures = 0
    private var connectedAt: Duration? = null

    /** From the same clock as what is given to the functions. */
    var nextAttemptAt: Duration = Duration.ZERO
        private set

    fun onConnected(now: Duration) {
        if (connectedAt == null) connectedAt = now
    }

    /** An attempt failed, or the connection was lost. */
    fun onDisconnected(now: Duration) {
        if (connectedAt?.let { now - it >= stableAfter } == true) failures = 0
        connectedAt = null
        nextAttemptAt = now + delays[failures.coerceAtMost(delays.lastIndex)]
        failures++
    }

    /** Something changed, for example they were put in the ears: there's a new chance that it works. */
    fun reset() {
        failures = 0
        nextAttemptAt = Duration.ZERO
    }
}
