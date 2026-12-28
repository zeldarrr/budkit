package me.kavishdevar.librepods.simulation

import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE
import me.kavishdevar.librepods.core.data.Scene
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.scenes.SceneDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Scenes that want different things from the same AirPods. */
class ScenesTest {
    @get:Rule
    val phone = SimulatedPhone()

    private fun connected(configure: SimulatedAirPods.() -> Unit = {}) = phone.airPods(configure).also { it.connect() }

    private fun SimulatedAirPods.realMode() = NoiseControlMode.entries[controls.getValue(LISTENING_MODE) - 1]

    @Test
    fun `scenes that contradict each other, faster than the AirPods follow`() {
        val airPods = connected { controls[LISTENING_MODE] = NoiseControlMode.ADAPTIVE.ordinal + 1 }
        SceneKind.entries.forEach {
            airPods.app.startScene(it)
            phone.advance(100.milliseconds)
        }
        airPods.app.startScene(SceneKind.OUTSIDE)
        phone.advance(5.seconds)
        assertEquals(NoiseControlMode.TRANSPARENCY, airPods.app.listeningMode)
        assertEquals(NoiseControlMode.TRANSPARENCY, airPods.realMode())
        airPods.app.stopScene()
        phone.advance(5.seconds)
        assertEquals(NoiseControlMode.ADAPTIVE, airPods.app.listeningMode)
        assertEquals(NoiseControlMode.ADAPTIVE, airPods.realMode())
        assertEquals(false, airPods.app.settings.value.mediaSpatializerEnabled)
    }

    @Test
    fun `any scenes in any order, everything comes back`() {
        val random = Random(3)
        repeat(60) { round ->
            val mode = listOf(NoiseControlMode.NOISE_CANCELLATION, NoiseControlMode.TRANSPARENCY, NoiseControlMode.ADAPTIVE).random(random)
            val airPods = connected { controls[LISTENING_MODE] = mode.ordinal + 1 }
            airPods.app.updateSettings { settings ->
                settings.copy(
                    mediaSpatializerEnabled = random.nextBoolean(),
                    scenes = SceneKind.entries.map { kind ->
                        Scene(kind, listOf(null, NoiseControlMode.NOISE_CANCELLATION, NoiseControlMode.TRANSPARENCY).random(random), listOf(null, true, false).random(random))
                    }
                )
            }
            val before = airPods.app.settings.value
            repeat(random.nextInt(1, 8)) {
                airPods.app.startScene(SceneKind.entries.random(random))
                phone.advance(random.nextInt(0, 3000).milliseconds)
            }
            airPods.app.stopScene()
            phone.advance(5.seconds)
            assertEquals("$round", before, airPods.app.settings.value)
            assertEquals("$round", mode, airPods.app.listeningMode)
            assertEquals("$round", mode, airPods.realMode())
        }
    }

    @Test
    fun `the mode that the user chose during a scene stays`() {
        val airPods = connected { controls[LISTENING_MODE] = NoiseControlMode.TRANSPARENCY.ordinal + 1 }
        airPods.app.startScene(SceneKind.FOCUS)
        phone.advance(2.seconds)
        // on the stem
        airPods.sendControl(LISTENING_MODE, NoiseControlMode.ADAPTIVE.ordinal + 1)
        airPods.app.stopScene()
        phone.advance(2.seconds)
        assertEquals(NoiseControlMode.ADAPTIVE, airPods.realMode())
    }

    @Test
    fun `AirPods that go away during a scene, which is stopped meanwhile`() {
        val airPods = connected()
        airPods.app.startScene(SceneKind.CINEMA)
        phone.advance(2.seconds)
        airPods.disappear()
        assertNull(airPods.app.listeningMode)
        airPods.app.stopScene()
        airPods.app.stopScene()
        assertNull(airPods.app.settings.value.activeScene)
        assertEquals(false, airPods.app.settings.value.mediaSpatializerEnabled)
    }

    @Test
    fun `a scene without AirPods, that they find on when they come back`() {
        val airPods = phone.airPods { controls[LISTENING_MODE] = NoiseControlMode.TRANSPARENCY.ordinal + 1 }
        airPods.app.startScene(SceneKind.CINEMA)
        assertEquals(true, airPods.app.settings.value.mediaSpatializerEnabled)
        airPods.connect()
        airPods.app.stopScene()
        phone.advance(2.seconds)
        // nobody knew what it was before, so it's not touched
        assertEquals(NoiseControlMode.TRANSPARENCY, airPods.realMode())
    }

    @Test
    fun `AirPods without listening modes only get the rest of the scene`() {
        val airPods = connected {
            modelNumber = "A2032"
            controls.clear()
        }
        SceneKind.entries.forEach { airPods.app.startScene(it) }
        phone.advance(2.seconds)
        assertTrue(airPods.sentValues(LISTENING_MODE).isEmpty())
        assertEquals(true, airPods.app.settings.value.mediaSpatializerEnabled)
    }

    @Test
    fun `apps that play in turn and at the same time never leave a scene on`() {
        val random = Random(5)
        val scenes = listOf(Scene(SceneKind.CINEMA, apps = setOf("films", "series")), Scene(SceneKind.MUSIC, apps = setOf("songs")), Scene(SceneKind.FOCUS))
        repeat(300) {
            val decision = SceneDecision()
            var current: String? = null
            repeat(30) {
                val playing = listOf("films", "series", "songs", "game").filterTo(mutableSetOf()) { random.nextInt(3) == 0 }
                val isStopping = decision.isStopping(playing, scenes)
                when (val change = decision.update(playing, scenes, isByHand = false)) {
                    is SceneDecision.Change.Start -> {
                        assertTrue(change.app in playing)
                        assertTrue(change.app in scenes.first { it.kind == change.kind }.apps)
                        // it isn't interrupted
                        assertTrue(current == null || current !in playing)
                        current = change.app
                    }
                    SceneDecision.Change.Stop -> {
                        assertTrue(isStopping)
                        current = null
                    }
                    null -> {}
                }
                assertEquals("$playing", current != null, scenes.any { scene -> scene.apps.any { it in playing } })
            }
        }
    }
}
