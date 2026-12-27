package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.data.Scene
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.core.devices.NoiseControlMode.ADAPTIVE
import me.kavishdevar.librepods.core.devices.NoiseControlMode.NOISE_CANCELLATION
import me.kavishdevar.librepods.core.devices.NoiseControlMode.TRANSPARENCY
import me.kavishdevar.librepods.scenes.SceneDecision
import me.kavishdevar.librepods.scenes.SceneDecision.Change
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneTest {
    private val modes = NoiseControlMode.entries

    @Test
    fun `everything comes back`() {
        val before = AppleSettings()
        val during = before.startingScene(SceneKind.CINEMA, null, ADAPTIVE, modes)
        assertTrue(during.mediaSpatializerEnabled)
        assertEquals(NOISE_CANCELLATION, during.activeScene?.set?.listeningMode)
        assertEquals(before to ADAPTIVE, during.stoppingScene(NOISE_CANCELLATION))
    }

    @Test
    fun `what was changed by hand stays`() {
        val during = AppleSettings().startingScene(SceneKind.CINEMA, null, ADAPTIVE, modes)
        val (after, mode) = during.stoppingScene(TRANSPARENCY)
        assertEquals(TRANSPARENCY, mode)
        assertEquals(false, after.mediaSpatializerEnabled)
    }

    @Test
    fun `from one scene to another, the first one isn't what there was`() {
        val second = AppleSettings().startingScene(SceneKind.CINEMA, null, ADAPTIVE, modes)
            .startingScene(SceneKind.OUTSIDE, null, NOISE_CANCELLATION, modes)
        assertEquals(false, second.mediaSpatializerEnabled)
        assertEquals(ADAPTIVE, second.stoppingScene(TRANSPARENCY).second)
    }

    @Test
    fun `a mode that the AirPods don't have isn't used`() {
        val during = AppleSettings().startingScene(SceneKind.CINEMA, null, null, emptyList())
        assertNull(during.activeScene?.set?.listeningMode)
    }

    @Test
    fun `an app only starts one scene`() {
        val settings = AppleSettings().withScene(Scene(SceneKind.CINEMA, apps = setOf("a", "b"))).withScene(Scene(SceneKind.MUSIC, apps = setOf("b")))
        assertEquals(setOf("a"), settings.scene(SceneKind.CINEMA).apps)
        assertEquals(setOf("b"), settings.scene(SceneKind.MUSIC).apps)
    }

    private val scenes = listOf(Scene(SceneKind.CINEMA, apps = setOf("film")), Scene(SceneKind.MUSIC, apps = setOf("song")))

    @Test
    fun `starts and stops with the app`() {
        val decision = SceneDecision()
        assertEquals(Change.Start(SceneKind.CINEMA, "film"), decision.update(setOf("film"), scenes, isByHand = false))
        assertNull(decision.update(setOf("film", "song"), scenes, isByHand = false))
        assertEquals(Change.Start(SceneKind.MUSIC, "song"), decision.update(setOf("song"), scenes, isByHand = false))
        assertEquals(Change.Stop, decision.update(setOf("game"), scenes, isByHand = false))
        assertNull(decision.update(emptySet(), scenes, isByHand = false))
    }

    @Test
    fun `the choice of the user isn't replaced, even after they stop it`() {
        val decision = SceneDecision()
        assertNull(decision.update(setOf("film"), scenes, isByHand = true))
        assertNull(decision.update(setOf("film"), scenes, isByHand = false))
    }

    @Test
    fun `goes on where it was when the service starts again`() {
        assertNull(SceneDecision("film").update(setOf("film"), scenes, isByHand = false))
        assertEquals(Change.Stop, SceneDecision("film").update(emptySet(), scenes, isByHand = false))
    }
}
