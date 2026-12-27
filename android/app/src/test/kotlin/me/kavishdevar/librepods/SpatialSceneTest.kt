package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.SceneCamera
import me.kavishdevar.librepods.audio.SceneView
import me.kavishdevar.librepods.audio.SoundLevels
import me.kavishdevar.librepods.audio.SpatialScene
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class SpatialSceneTest {
    private val scene = SpatialScene()
    private val still = FloatArray(3)

    /** @param heading in degrees, to the left. @return whether something still moves at the end */
    private fun hold(heading: Float, seconds: Float): Boolean {
        var isMoving = false
        repeat((seconds * 60).toInt()) {
            scene.onPose(floatArrayOf(0f, 0f, heading * PI.toFloat() / 180), still, false)
            isMoving = scene.advance(1 / 60f)
        }
        return isMoving
    }

    @Test
    fun nothingMovesWithoutHeadAndMusic() {
        assertFalse(hold(0f, 1f))
        assertTrue(hold(30f, 0.05f))
        assertFalse(hold(30f, 2f))
    }

    @Test
    fun soundsStayInPlaceThenFollow() {
        val camera = SceneCamera()
        fun centerOnScreen(): Float {
            camera.turn(scene.cameraHeading)
            camera.project(scene.sounds[0].x, scene.sounds[0].y, 0f)
            return camera.x
        }
        scene.lookFrom(SceneView.HEAD)
        hold(0f, 3f)
        assertEquals(0f, centerOnScreen(), 0.01f)
        // what was in front is on the right after turning to the left
        hold(60f, 2f)
        assertTrue(centerOnScreen() > 0.2f)
        // until the room faces the listener again
        hold(60f, 15f)
        assertEquals(0f, centerOnScreen(), 0.03f)
    }

    @Test
    fun theEarThatFacesTheSoundGetsMore() {
        hold(0f, 0.5f)
        scene.setLoudness(floatArrayOf(0.1f, 0f, 0f))
        hold(0f, 1f)
        assertEquals(scene.ears[0], scene.ears[1], 0.01f)
        // the right ear turns to the front
        hold(60f, 1f)
        assertTrue(scene.ears[1] > scene.ears[0] * 1.5f)
    }

    @Test
    fun wavesGoOnThenStop() {
        scene.setLoudness(floatArrayOf(0.1f, 0f, 0f))
        assertTrue(hold(0f, 1f))
        scene.setLoudness(FloatArray(3))
        assertTrue(hold(0f, 0.3f))
        assertFalse(hold(0f, 6f))
    }

    @Test
    fun theViewTurnsAndComesBack() {
        scene.lookFrom(SceneView.FRONT)
        assertTrue(hold(0f, 0.1f))
        assertFalse(hold(0f, 4f))
        assertEquals(PI.toFloat(), scene.cameraHeading, 0.01f)
        scene.drag(1f)
        scene.release()
        hold(0f, 4f)
        assertEquals(PI.toFloat(), scene.cameraHeading, 0.01f)
    }

    @Test
    fun showsTheSpeakersOfSurroundSound() {
        fun speakers(channels: Int) = scene.apply { setChannels(channels) }.sounds.size
        assertEquals(5, speakers(2))
        assertEquals(5, speakers(6))
        // the left is on the left, and what surrounds is behind
        assertTrue(scene.sounds.all { it.speaker != SpatialScene.Speaker.LEFT || it.x < 0 })
        assertEquals(2, scene.sounds.count { it.y < 0 })
        assertEquals(7, speakers(8))
        assertEquals(5, speakers(0))
    }

    @Test
    fun levelsAreReadWhenTheyAreHeard() {
        val levels = SoundLevels()
        val millisecond = 1_000_000L
        assertFalse(levels.isWanted(0))
        for (i in 0 until 500) levels.add(i * 10 * millisecond, FloatArray(SoundLevels.CHANNELS) { i.toFloat() })
        assertArrayEquals(FloatArray(SoundLevels.CHANNELS) { 469f }, levels.read(4_990 * millisecond, latency = 0.3f), 1f)
        assertTrue(levels.isWanted(5_500 * millisecond))
        assertFalse(levels.isWanted(6_500 * millisecond))
        // it stopped since
        assertArrayEquals(FloatArray(SoundLevels.CHANNELS), levels.read(6_000 * millisecond, latency = 0.3f), 0f)
    }

    @Test
    fun shapesMoveALotWithLoudMusic() {
        // a song that is always loud, with a beat that is 8 dB louder
        var smallest = 1f
        var largest = 0f
        for (frame in 0 until 600) {
            val isBeat = frame % 30 < 5
            scene.setLoudness(FloatArray(SoundLevels.CHANNELS) { if (isBeat) 0.25f else 0.1f })
            scene.advance(1 / 60f)
            if (frame < 120) continue
            smallest = minOf(smallest, scene.levels[0])
            largest = maxOf(largest, scene.levels[0])
        }
        assertTrue("$smallest $largest", largest > 0.85f && smallest < 0.45f)
    }

    @Test
    fun eachSpeakerMovesByItself() {
        scene.setChannels(6)
        // only behind on the left
        repeat(30) {
            scene.setLoudness(FloatArray(SoundLevels.CHANNELS) { if (it == 4) 0.2f else 0f })
            scene.advance(1 / 60f)
        }
        val loud = scene.sounds.filter { scene.levels[it.level] > 0.5f }
        assertEquals(1, loud.size)
        assertTrue(loud[0].x < 0 && loud[0].y < 0)
    }

    @Test
    fun theBassHasNoSide() {
        scene.setChannels(6)
        repeat(30) {
            scene.setLoudness(FloatArray(SoundLevels.CHANNELS) { if (it == 3) 0.2f else 0f })
            scene.advance(1 / 60f)
        }
        assertTrue(scene.bass > 0.5f)
        assertTrue(scene.sounds.all { scene.levels[it.level] == 0f })
        // as many on each side
        assertEquals(scene.sounds.count { it.x < -0.1f }, scene.sounds.count { it.x > 0.1f })
    }

    @Test
    fun oldServicesOnlyHaveThreeLevels() {
        scene.setLoudness(FloatArray(3) { 0.2f })
        assertTrue(scene.advance(1 / 60f))
    }
}
