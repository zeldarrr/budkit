package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.HeadInRoom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.atan2

class HeadInRoomTest {
    private val head = HeadInRoom()

    @Test
    fun startsFacingForward() {
        assertEquals(0f, hold(heading = 70f, seconds = 0.5f), 1f)
    }

    @Test
    fun followsTheHead() {
        hold(0f, 0.5f)
        assertEquals(40f, hold(40f, 0.5f), 1f)
        assertEquals(-60f, hold(-60f, 0.5f), 1f)
    }

    @Test
    fun recentersAfterLookingElsewhere() {
        hold(0f, 0.5f)
        assertEquals(90f, hold(90f, 5f), 1f)
        assertEquals(0f, hold(90f, 8f), 3f)
        // and the previous direction is now on the other side
        assertEquals(-90f, hold(0f, 0.5f), 3f)
    }

    @Test
    fun ignoresNewReferences() {
        hold(0f, 0.5f)
        hold(30f, 0.5f)
        assertEquals(30f, hold(-100f, 0.5f, isDiscontinuity = true), 1f)
    }

    @Test
    fun turnsPastTheBack() {
        hold(0f, 0.5f)
        hold(170f, 0.5f)
        assertEquals(-170f, hold(190f - 360f, 0.5f), 1f)
    }

    @Test
    fun facesForwardWithoutReports() {
        hold(0f, 0.5f)
        hold(50f, 0.5f)
        repeat(1000) { head.advance(0.005f) }
        assertEquals(0f, heading(head.advance(0.005f)), 1f)
    }

    /** The sound is heard with a delay, by then the head is somewhere else. */
    @Test
    fun aimsWhereTheHeadIsGoing() {
        fun lead(latency: Float): Float {
            var result = 0f
            turn(HeadInRoom(), latency, duration = 1f) { t -> 50f * t }.forEach { (time, heading) -> result = heading - 50 * time }
            return result
        }
        // 50 degrees per second
        assertEquals(50 * 0.05f, lead(0.05f), 1f)
        assertTrue(lead(0.3f) > 5f)
        assertTrue(lead(0.3f) > lead(0.1f))
        assertTrue(lead(0.3f) < 50 * 0.3f)
    }

    @Test
    fun doesNotGoPastTheEndOfAMovement() {
        listOf(0.8f, 1.2f, 2f).forEach { duration ->
            val furthest = turn(head = HeadInRoom(), latency = 0.3f, duration = duration + 1) { t ->
                val x = (t / duration).coerceIn(0f, 1f)
                60 * x * x * x * (10 - 15 * x + 6 * x * x)
            }.maxOf { it.second }
            println("60 degrees in $duration s: at most $furthest")
            assertEquals(60f, furthest, 1.5f)
        }
    }

    /** @return the time and the heading in the room, for each block */
    private fun turn(head: HeadInRoom, latency: Float, duration: Float, heading: (Float) -> Float) = buildList {
        val radians = PI.toFloat() / 180
        for (n in 0 until (duration * 50).toInt()) {
            val time = n * 0.02f
            val velocity = if (n == 0) 0f else (heading(time + 0.001f) - heading(time - 0.001f)) / 0.002f
            head.onPose(floatArrayOf(0f, 0f, heading(time) * radians), floatArrayOf(0f, 0f, velocity * radians), false)
            repeat(4) { add(time + it * 0.005f to heading(head.advance(0.005f, latency))) }
        }
    }

    /** @return the heading in the room, in degrees */
    private fun hold(heading: Float, seconds: Float, isDiscontinuity: Boolean = false): Float {
        var result = 0f
        repeat((seconds * 50).toInt()) {
            head.onPose(floatArrayOf(0f, 0f, heading * PI.toFloat() / 180), FloatArray(3), isDiscontinuity && it == 0)
            repeat(4) { result = heading(head.advance(0.005f)) }
        }
        return result
    }

    private fun heading(q: FloatArray): Float {
        val angle = 2 * atan2(q[2], q[3]) * 180 / PI.toFloat()
        return if (angle > 180) angle - 360 else if (angle < -180) angle + 360 else angle
    }
}
