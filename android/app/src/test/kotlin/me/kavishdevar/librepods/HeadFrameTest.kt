package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.utils.HeadFrame
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadFrameTest {
    // recorded with AirPods Pro 3, while looking ahead with each bud
    private val leftAttitude = listOf(-0.8588f, 0.2835f, -0.4211f, 0.069f)
    private val rightAttitude = listOf(-0.554f, 0.6536f, -0.2236f, 0.4646f)

    @Test
    fun axesAreAxes() = HeadFrame.entries.forEach {
        assertArrayEquals(floatArrayOf(1f, 0f, 0f), it.toHead(it.right.asList()), 5e-3f)
        assertArrayEquals(floatArrayOf(0f, 1f, 0f), it.toHead(it.forward.asList()), 5e-3f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f), it.toHead(it.up.asList()), 5e-3f)

        // and not their mirror image
        val (a, b) = it.right to it.forward
        val up = floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        assertArrayEquals(it.up, up, 5e-3f)
    }

    /** These were taken for a "yes" with the left bud, which would have answered the call. */
    @Test
    fun turningIsNotNodding() {
        val (leftNod, leftTilt, leftTurn) = HeadFrame.LEFT.toHead(listOf(4.7285f, -1.9512f, -3.2129f))
        assertArrayEquals(floatArrayOf(0f, 0f, 6f), floatArrayOf(leftNod, leftTilt, leftTurn), 1f)

        val (rightNod, rightTilt, rightTurn) = HeadFrame.RIGHT.toHead(listOf(1.6836f, 0.7598f, 0.9199f))
        assertArrayEquals(floatArrayOf(0f, 0f, -2f), floatArrayOf(rightNod, rightTilt, rightTurn), 0.3f)
    }

    @Test
    fun primaryBudSendsTheReports() {
        // whatever the position is: they can be in the hand or on a desk
        listOf(leftAttitude, rightAttitude).forEach {
            assertEquals(HeadFrame.LEFT, HeadFrame.of(DeviceComponent.LEFT, it))
            assertEquals(HeadFrame.RIGHT, HeadFrame.of(DeviceComponent.RIGHT, it))
        }
        assertEquals(HeadFrame.LEFT, HeadFrame.of(DeviceComponent.HEADSET, leftAttitude))
        assertEquals(HeadFrame.RIGHT, HeadFrame.of(DeviceComponent.HEADSET, rightAttitude))
    }
}
