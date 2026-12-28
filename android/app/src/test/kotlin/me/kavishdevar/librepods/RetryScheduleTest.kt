package me.kavishdevar.librepods

import me.kavishdevar.librepods.services.RetrySchedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import kotlin.time.Duration.Companion.hours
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

    @Test
    fun neverGivesUpWhateverHappens() {
        val random = Random(4)
        var now = 0.seconds
        repeat(10_000) {
            // the phone can also sleep for hours
            now += if (random.nextInt(50) == 0) 5.hours else random.nextInt(0, 30).seconds
            when (random.nextInt(4)) {
                0 -> schedule.onConnected(now)
                1 -> schedule.reset()
                else -> {
                    schedule.onDisconnected(now)
                    assertTrue("$now ${schedule.nextAttemptAt}", schedule.nextAttemptAt - now in 1.seconds..60.seconds)
                }
            }
        }
    }
}
