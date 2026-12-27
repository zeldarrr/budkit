package me.kavishdevar.librepods

import me.kavishdevar.librepods.services.RetrySchedule
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class RetryScheduleTest {
    private val schedule = RetrySchedule(delays = listOf(1.seconds, 5.seconds, 60.seconds), stableAfter = 20.seconds)

    @Test
    fun waitsLongerAfterEachFailure() {
        val waits = (0..3).map {
            schedule.onDisconnected(100.seconds)
            schedule.nextAttemptAt - 100.seconds
        }
        assertEquals(listOf(1.seconds, 5.seconds, 60.seconds, 60.seconds), waits)
    }

    @Test
    fun startsOverAfterAConnectionThatLasted() {
        repeat(3) { schedule.onDisconnected(0.seconds) }
        schedule.onConnected(100.seconds)
        schedule.onDisconnected(130.seconds)
        assertEquals(131.seconds, schedule.nextAttemptAt)
    }

    @Test
    fun aConnectionThatEndsAtOnceIsAFailure() {
        repeat(5) {
            schedule.onConnected(10.seconds)
            schedule.onDisconnected(11.seconds)
        }
        assertEquals(71.seconds, schedule.nextAttemptAt)
    }

    @Test
    fun tryingAgainRightAwayAfterAReset() {
        repeat(3) { schedule.onDisconnected(10.seconds) }
        schedule.reset()
        assertEquals(0.seconds, schedule.nextAttemptAt)
        schedule.onDisconnected(20.seconds)
        assertEquals(21.seconds, schedule.nextAttemptAt)
    }
}
